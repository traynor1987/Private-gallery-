"""Actual backend handler integration; isolated loopback HTTPS, no paid calls."""
import json
import os
from pathlib import Path
import ssl
import subprocess
from tempfile import TemporaryDirectory
from threading import Thread
import unittest
from unittest.mock import patch
from urllib.error import HTTPError
from urllib.request import Request, urlopen
from http.server import ThreadingHTTPServer
from server import Handler, configure


class MemorySyncRouteTest(unittest.TestCase):
    def test_default_and_staging_are_off_and_never_load_memory_store(self):
        with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
            with patch.dict(os.environ, {"NOVA_CLOUD_TEACHER_MODEL":"staging",
                                         "NOVA_CLOUD_MEMORY_SYNC_APPROVED":"true",
                                         "NOVA_CLOUD_MEMORY_SYNC_DB":"/unused"}, clear=True), \
                    patch("server.secret", return_value="synthetic-owner-"*3), \
                    patch("server.MemorySyncStore") as store:
                configure(server, staging=True)
                self.assertIsNone(server.memory_store); store.assert_not_called()
                os.environ.pop("NOVA_CLOUD_MEMORY_SYNC_APPROVED")
                configure(server, staging=False)
                self.assertIsNone(server.memory_store); store.assert_not_called()

    def test_explicit_enabled_route_authenticated_replayed_receipt_and_revocation_no_paid(self):
        with TemporaryDirectory(prefix="memory-sync-route-") as tmp, \
                ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
            root=Path(tmp); cert=root/"cert.pem"; key=root/"key.pem"
            subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-nodes","-days","1",
                            "-keyout",str(key),"-out",str(cert),"-subj","/CN=localhost",
                            "-addext","subjectAltName=DNS:localhost"],check=True,capture_output=True)
            tls=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); tls.load_cert_chain(cert,key)
            trust=ssl.create_default_context(cafile=str(cert))
            token="synthetic-owner-route-"*3
            with patch.dict(os.environ, {"NOVA_CLOUD_TEACHER_MODEL":"synthetic-no-paid",
                                         "NOVA_CLOUD_MEMORY_SYNC_APPROVED":"true",
                                         "NOVA_CLOUD_MEMORY_SYNC_DB":str(root/"memory.db")},clear=True), \
                    patch("server.secret",return_value=token),patch("server.analyze") as paid, \
                    patch("server.answer_question") as assistant,patch("server.Budget") as budget:
                configure(server,staging=False)
                self.assertFalse(server.analysis_enabled)
                self.assertIsNotNone(server.memory_store)
                server.socket=tls.wrap_socket(server.socket,server_side=True)
                worker=Thread(target=server.serve_forever,daemon=True); worker.start()
                origin=f"https://localhost:{server.server_port}"
                wire=json.loads(Path(__file__).with_name("java-memory-sync-fixture.json").read_text())
                def send(path, payload=None, auth=token):
                    data=None if payload is None else payload if isinstance(payload,bytes) else json.dumps(payload).encode()
                    request=Request(origin+path,data=data,headers={"Authorization":"Bearer "+auth,"Content-Type":"application/json"})
                    try:
                        with urlopen(request,context=trust,timeout=4) as response:
                            self.assertEqual("no-store",response.headers["Cache-Control"])
                            return response.status,json.load(response)
                    except HTTPError as error:
                        with error: return error.code,json.load(error)
                try:
                    self.assertEqual(401,send("/memory/status",auth="wrong")[0])
                    self.assertEqual(401,send("/memory/sync",wire,auth="wrong")[0])
                    self.assertEqual((200,{"status":"authenticated","service":"nova-memory-sync","protocol":1,
                                          "enabled":True,"sealed_only":True,"paid_ai":False}),send("/memory/status"))
                    self.assertEqual(400,send("/memory/sync",b'{"op":"put","op":"revoke"}')[0])
                    first=send("/memory/sync",wire)
                    self.assertEqual(200,first[0]); self.assertEqual("active",first[1]["state"])
                    self.assertEqual(first,send("/memory/sync",wire))
                    read=send("/memory/sync",{"op":"read","stream":wire["stream"],"generation":1})
                    self.assertEqual(wire["sealed"],read[1]["sealed"])
                    terminal=send("/memory/sync",{"op":"revoke","stream":wire["stream"]})
                    self.assertEqual("revoked",terminal[1]["state"])
                    self.assertEqual(409,send("/memory/sync",wire)[0])
                    self.assertEqual(409,send("/memory/sync",{"op":"read","stream":wire["stream"],"generation":1})[0])
                    paid.assert_not_called(); assistant.assert_not_called(); budget.assert_not_called()
                finally:
                    server.shutdown(); worker.join()


if __name__ == "__main__":
    unittest.main()
