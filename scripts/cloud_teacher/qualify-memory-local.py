#!/usr/bin/env python3
"""Disposable actual server/process restart qualification; never contacts a VPS.

Creates a private temporary token and database. The child receives an exact
minimal environment (no paid credential, funded cycle, owner configuration or
inherited proxy). No approval to deploy or use real memory is obtained here.
"""
import base64
from contextlib import contextmanager
import hashlib
from http.client import HTTPConnection
import json
import os
from pathlib import Path
import secrets
import select
import stat
import subprocess
import sys
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parent
CAPABILITY = {"status": "authenticated", "service": "nova-memory-sync",
              "protocol": 1, "enabled": True, "sealed_only": True, "paid_ai": False}
CHILD = """
import sys
sys.path.insert(0, sys.argv[1])
from server import Handler, TeacherServer, configure
with TeacherServer(("127.0.0.1", 0), Handler) as server:
    configure(server, staging=sys.argv[2] == "staging")
    print(server.server_port, flush=True)
    server.serve_forever()
"""


def ensure(condition, message):
    if not condition:
        raise RuntimeError(message)


@contextmanager
def running(token_file, database, mode):
    """Modes use the real configure function; no staging/admission bypass."""
    environment = {
        "NOVA_CLOUD_TEACHER_TOKEN_FILE": str(token_file),
        "NOVA_CLOUD_TEACHER_MODEL": "staging" if mode == "staging-model" else "memory-qualification-only",
        "NOVA_CLOUD_MEMORY_SYNC_DB": str(database),
        "PYTHONDONTWRITEBYTECODE": "1",
    }
    if mode != "default":
        environment["NOVA_CLOUD_MEMORY_SYNC_APPROVED"] = "true"
    process = subprocess.Popen([sys.executable, "-I", "-B", "-c", CHILD, str(ROOT), mode],
                               env=environment, cwd=ROOT, stdout=subprocess.PIPE,
                               stderr=subprocess.DEVNULL, text=True)
    try:
        ensure(bool(select.select([process.stdout], [], [], 10)[0]), "Server startup timeout")
        port_text = process.stdout.readline().strip()
        ensure(port_text.isascii() and port_text.isdigit(), "Server failed to start")
        port = int(port_text)
        ensure(1 <= port <= 65535, "Invalid local listener")
        yield port
    finally:
        process.terminate()
        try:
            process.wait(timeout=5)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(timeout=5)
        process.stdout.close()


def request(port, method, path, token=None, payload=None):
    """Direct loopback, no redirects or retries."""
    ensure(path in ("/memory/status", "/memory/sync", "/guardian/status"), "Unexpected route")
    headers = {"Accept": "application/json", "Cache-Control": "no-store"}
    if token:
        headers["Authorization"] = "Bearer " + token
    body = None
    if payload is not None:
        body = json.dumps(payload, separators=(",", ":")).encode()
        headers["Content-Type"] = "application/json"
    connection = HTTPConnection("127.0.0.1", port, timeout=5)
    try:
        connection.request(method, path, body=body, headers=headers)
        response = connection.getresponse()
        raw = response.read(300 * 1024 + 1)
        ensure(len(raw) <= 300 * 1024, "Oversized receipt")
        return response.status, json.loads(raw)
    finally:
        connection.close()


def qualify():
    with TemporaryDirectory(prefix="nova-memory-qualification-") as name:
        root = Path(name)
        ensure(stat.S_IMODE(root.stat().st_mode) == 0o700, "Temporary directory not private")
        token = secrets.token_hex(32)
        token_file = root / "synthetic-token"
        with os.fdopen(os.open(token_file, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), "w") as stream:
            stream.write(token)
        database = root / "synthetic-memory.db"
        fixture = json.loads((ROOT / "java-memory-sync-fixture.json").read_text())
        stream_id = fixture["stream"]
        digest = hashlib.sha256(base64.b64decode(fixture["sealed"], validate=True)).hexdigest()
        receipt = {"stream": stream_id, "generation": 1, "revision": 1,
                   "state": "active", "digest": digest}
        read = {"op": "read", "stream": stream_id, "generation": 1}
        revoke = {"op": "revoke", "stream": stream_id}
        # Production defaults and both ordinary staging modes remain denied.
        for mode in ("default", "staging", "staging-model"):
            with running(token_file, database, mode) as port:
                ensure(request(port, "GET", "/memory/status", token)[0] == 404, "Inactive capability exposed")
                ensure(request(port, "POST", "/memory/sync", token, fixture)[0] == 404, "Inactive sync exposed")
            ensure(not database.exists(), "Inactive sync created storage")

        # Actual no-funded/no-key server config with explicit isolated approval.
        with running(token_file, database, "approved") as port:
            ensure(request(port, "GET", "/memory/status")[0] == 401, "Unauthenticated status allowed")
            ensure(request(port, "POST", "/memory/sync", "invalid", fixture)[0] == 401, "Wrong token allowed")
            ensure(request(port, "GET", "/memory/status", token) == (200, CAPABILITY), "Capability mismatch")
            code, guardian = request(port, "GET", "/guardian/status", token)
            ensure(code == 200 and guardian["analysis_enabled"] is False and guardian["budget"] is None,
                   "Paid analysis or budget unexpectedly configured")
            ensure(request(port, "POST", "/memory/sync", token, fixture) == (200, receipt), "Put not acknowledged")
            ensure(request(port, "POST", "/memory/sync", token, fixture) == (200, receipt), "Exact repeat mismatch")
        ensure(stat.S_IMODE(database.stat().st_mode) == 0o600, "Memory store permissions not private")

        # Fresh process with the same database, then a second restart after revoke.
        with running(token_file, database, "approved") as port:
            ensure(request(port, "POST", "/memory/sync", token, read) ==
                   (200, {**receipt, "sealed": fixture["sealed"]}), "Restart lost exact sealed receipt")
            terminal = {**receipt, "state": "revoked", "digest": None}
            ensure(request(port, "POST", "/memory/sync", token, revoke) == (200, terminal), "Revocation mismatch")
        with running(token_file, database, "approved") as port:
            ensure(request(port, "POST", "/memory/sync", token, revoke) == (200, terminal), "Terminal receipt not durable")
            ensure(request(port, "POST", "/memory/sync", token, read)[0] == 409, "Revoked read allowed")
            ensure(request(port, "POST", "/memory/sync", token, fixture)[0] == 409, "Revoked upload allowed")
        return {"local_process_restart": True, "default_and_staging_denied": True,
                "authenticated_sealed_receipt": True, "terminal_revocation": True,
                "no_paid_ai_configured": True, "vps_deployed": False}


if __name__ == "__main__":
    try:
        print(json.dumps(qualify(), sort_keys=True))
    except Exception:
        # No response bodies, temporary token or filesystem paths leave the verifier.
        print("Synthetic local memory qualification failed; details withheld.", file=sys.stderr)
        sys.exit(1)
