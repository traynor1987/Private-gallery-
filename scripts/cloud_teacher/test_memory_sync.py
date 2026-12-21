"""Synthetic-only actual loopback/TLS and SQLite memory lifecycle tests."""
import base64
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import ssl
import sqlite3
import subprocess
from tempfile import TemporaryDirectory
from threading import Thread
import unittest
from unittest.mock import patch
from urllib.error import HTTPError
from urllib.request import Request, urlopen
from uuid import uuid4
from http.server import ThreadingHTTPServer
from memory_sync import MemorySyncStore, Rejected, MAX_STREAMS, MAX_ENVELOPE
from memory_sync_fixture import MemorySyncFixtureHandler


class MemorySyncTest(unittest.TestCase):
    def setUp(self):
        self.temp = TemporaryDirectory(prefix="memory-sync-synthetic-")
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.path = self.root / "memory.db"
        self.store = MemorySyncStore(self.path)
        self.stream = str(uuid4())
        self.wire = base64.b64encode(bytes(range(60))).decode("ascii")

    def put(self, generation=1, revision=1, wire=None, stream=None):
        return {"op": "put", "stream": stream or self.stream, "generation": generation,
                "revision": revision, "sealed": self.wire if wire is None else wire}

    def read(self, generation=1, stream=None):
        return {"op": "read", "stream": stream or self.stream, "generation": generation}

    def reset(self):
        return {"op": "reset", "stream": self.stream, "generation": 2, "revision": 1}

    def revoke(self, stream=None):
        return {"op": "revoke", "stream": stream or self.stream}

    def denied(self, value, reason):
        with self.assertRaises(Rejected) as refused:
            self.store.apply(value)
        self.assertEqual(reason, refused.exception.reason)

    def test_exact_receipts_and_conflict_survive_reopen(self):
        self.denied(self.put(revision=2), "sequence_gap")
        self.denied(self.read(), "unknown_stream")
        expected = {"stream": self.stream, "generation": 1, "revision": 1, "state": "active",
                    "digest": hashlib.sha256(base64.b64decode(self.wire)).hexdigest()}
        self.assertEqual(expected, self.store.apply(self.put()))
        self.store = MemorySyncStore(self.path)
        self.assertEqual(expected, self.store.apply(self.put()))
        different = base64.b64encode(b"z" * 60).decode()
        self.denied(self.put(wire=different), "identity_conflict")
        self.denied(self.put(revision=3), "sequence_conflict")
        self.assertEqual({**expected, "sealed": self.wire}, self.store.apply(self.read()))
        self.assertEqual(2, self.store.apply(self.put(revision=2, wire=different))["revision"])
        self.denied(self.put(), "sequence_conflict")

    def test_reset_and_terminal_revoke_clear_payload_and_reject_late_writes(self):
        self.store.apply(self.put())
        first = self.store.apply(self.reset())
        self.assertEqual({"stream":self.stream,"generation":2,"revision":1,"state":"reset","digest":None}, first)
        self.assertEqual(first, self.store.apply(self.reset()))
        self.assertEqual(first, self.store.apply(self.read(2)))
        self.denied(self.read(), "generation_conflict")
        self.denied(self.put(revision=2), "sequence_conflict")
        self.store.apply(self.put(generation=2, revision=2))
        revoke = self.store.apply(self.revoke())
        self.assertEqual({"stream":self.stream,"generation":2,"revision":2,"state":"revoked","digest":None}, revoke)
        self.store = MemorySyncStore(self.path)
        self.assertEqual(revoke, self.store.apply(self.revoke()))
        self.denied(self.read(2), "stream_revoked")
        self.denied(self.put(generation=2, revision=3), "stream_revoked")
        self.denied(self.reset(), "stream_revoked")
        with sqlite3.connect(self.path) as conn:
            self.assertEqual(("revoked",None,None), conn.execute(
                "SELECT state,digest,sealed FROM memory_stream WHERE stream=?", (self.stream,)).fetchone())

    def test_revocation_first_and_racing_initial_put_are_terminal(self):
        self.assertEqual("revoked", self.store.apply(self.revoke())["state"])
        self.denied(self.put(), "stream_revoked")
        self.stream = str(uuid4())
        def attempt():
            try:
                return self.store.apply(self.put())["state"]
            except Rejected as refusal:
                return refusal.reason
        with ThreadPoolExecutor(2) as pool:
            a, b = pool.submit(attempt), pool.submit(self.store.apply, self.revoke())
            self.assertIn(a.result(), ("active", "stream_revoked"))
            self.assertEqual("revoked", b.result()["state"])
        self.denied(self.put(), "stream_revoked")
        self.denied(self.read(), "stream_revoked")

    def test_malformed_fields_noncanonical_encoding_and_bounded_tombstones(self):
        for item in [None, [], {}, {**self.put(),"owner":"x"}, self.put(generation=True),
                     self.put(revision=0), self.put(stream="bad"), self.put(wire=""),
                     self.put(wire=self.wire+"="), self.put(wire="!"*80),
                     self.put(wire=base64.b64encode(b"x"*(MAX_ENVELOPE+1)).decode())]:
            with self.assertRaises(Rejected) as refused:
                self.store.apply(item)
            self.assertEqual(400, refused.exception.code)
        for _ in range(MAX_STREAMS):
            self.store.apply(self.revoke(str(uuid4())))
        self.denied(self.put(), "stream_capacity")

    def test_loopback_tls_auth_and_actual_opaque_java_fixture_no_paid_calls(self):
        cert, private_key = self.root / "cert.pem", self.root / "key.pem"
        subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-nodes","-days","1",
                        "-keyout",str(private_key),"-out",str(cert),"-subj","/CN=localhost",
                        "-addext","subjectAltName=DNS:localhost"],check=True,capture_output=True)
        tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        tls.load_cert_chain(cert, private_key)
        trust = ssl.create_default_context(cafile=str(cert))
        # Actual Java sealed-envelope bytes supplied by the isolated host run.
        # The default committed fixture was generated from the exact Java main,
        # uses a synthetic key/marker and is not an owner memory.
        wire = json.loads(Path(__file__).with_name("java-memory-sync-fixture.json").read_text())
        digest = hashlib.sha256(base64.b64decode(wire["sealed"])).hexdigest()
        with ThreadingHTTPServer(("127.0.0.1",0), MemorySyncFixtureHandler) as server, \
             patch("server.analyze") as paid, patch("server.answer_question") as assistant:
            server.owner_token = "synthetic-owner-isolated-" * 3
            server.memory_store = self.store
            server.socket = tls.wrap_socket(server.socket, server_side=True)
            worker = Thread(target=server.serve_forever,daemon=True); worker.start()
            base = f"https://localhost:{server.server_port}"
            def send(payload, token=server.owner_token, path="/memory/synthetic"):
                req=Request(base+path, data=payload if isinstance(payload,bytes) else json.dumps(payload).encode(),
                            headers={"Authorization":"Bearer "+token,"Content-Type":"application/json"})
                try:
                    with urlopen(req,context=trust,timeout=4) as response:
                        self.assertEqual("no-store",response.headers["Cache-Control"])
                        return response.status,json.load(response)
                except HTTPError as error:
                    with error: return error.code,json.load(error)
            try:
                self.assertEqual(401,send(wire,"wrong")[0])
                self.assertEqual(404,send(wire,path="/assistant/ask")[0])
                self.assertEqual(400,send(b'{"op":"put","op":"revoke"}')[0])
                response=send(wire)
                self.assertEqual((200,{"stream":wire["stream"],"generation":1,"revision":1,
                                      "state":"active","digest":digest}),response)
                self.assertEqual(response,send(wire))
                read=send({"op":"read","stream":wire["stream"],"generation":1})
                self.assertEqual(wire["sealed"],read[1]["sealed"])
                self.assertEqual("revoked",send({"op":"revoke","stream":wire["stream"]})[1]["state"])
                self.assertEqual(409,send(wire)[0])
                paid.assert_not_called(); assistant.assert_not_called()
            finally:
                server.shutdown(); worker.join()


if __name__ == "__main__":
    unittest.main()
