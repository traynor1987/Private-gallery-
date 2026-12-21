"""Independent C02 sealed memory backend; disabled by default in server.py.

Only accept opaque client-sealed snapshots. No AI, credentials, plaintext
record parser, automatic merge, user data migration or deployment command.
The caller must provide a private store and separate authenticated admission boundary.
"""
import base64
import binascii
import hashlib
import sqlite3
from pathlib import Path
from uuid import UUID

MAX_ENVELOPE = 32 + 256 * (28 + 768) + 28  # Java codec + GCM nonce/tag
MAX_REVISION = 1_000_000_000
MAX_STREAMS = 32


class Rejected(Exception):
    def __init__(self, reason, code=409):
        super().__init__("memory sync refused")
        self.reason, self.code = reason, code


def stream_id(value):
    try:
        if type(value) is str and str(UUID(value)) == value and UUID(value).int:
            return value
    except ValueError:
        pass
    raise Rejected("invalid_stream", 400)


def counter(value):
    if type(value) is int and 1 <= value <= MAX_REVISION:
        return value
    raise Rejected("invalid_counter", 400)


def sealed_bytes(value):
    if type(value) is not str or len(value) > 4 * ((MAX_ENVELOPE + 2) // 3):
        raise Rejected("invalid_envelope", 400)
    try:
        raw = base64.b64decode(value, validate=True)
    except (ValueError, binascii.Error):
        raise Rejected("invalid_envelope", 400) from None
    if not 60 <= len(raw) <= MAX_ENVELOPE or base64.b64encode(raw).decode("ascii") != value:
        raise Rejected("invalid_envelope", 400)
    return raw


class MemorySyncStore:
    """Transactional exact revision receipt and terminal revocation.

    SQLite durability protects ordinary restarts; restoration of older VPS
    storage or filesystem compromise is explicitly NOT rollback-proof. The
    local client must never accept remote receipts as local consent authority.
    """
    def __init__(self, path):
        self.path = Path(path)
        if not self.path.is_absolute() or not self.path.parent.is_dir():
            raise ValueError("Use an existing private memory directory")
        # New files are owner-only. Existing private regular files may reopen.
        import os
        import stat
        if self.path.parent.stat().st_mode & 0o077:
            raise ValueError("Use an owner-only memory directory")
        flags = os.O_RDWR | os.O_CREAT | os.O_NOFOLLOW
        fd = os.open(self.path, flags, 0o600)
        try:
            st = os.fstat(fd)
            if not stat.S_ISREG(st.st_mode) or st.st_mode & 0o077:
                raise ValueError("Use a private regular memory file")
        finally:
            os.close(fd)
        conn = self._connect()
        try:
            conn.execute("""CREATE TABLE IF NOT EXISTS memory_stream (
                    stream TEXT PRIMARY KEY, generation INTEGER NOT NULL, revision INTEGER NOT NULL,
                    state TEXT NOT NULL, digest TEXT, sealed BLOB,
                    CHECK(state IN ('active','reset','revoked')),
                    CHECK((state='active' AND digest IS NOT NULL AND sealed IS NOT NULL)
                       OR (state!='active' AND digest IS NULL AND sealed IS NULL)))""")
            conn.commit()
        finally:
            conn.close()

    def _connect(self):
        # No plaintext exists in these rows by contract. secure_delete is not a
        # promise of erasure from old snapshots, journals, backups or replicas.
        conn = sqlite3.connect(self.path, timeout=5)
        conn.execute("PRAGMA secure_delete=ON")
        conn.execute("PRAGMA synchronous=FULL")
        return conn

    def apply(self, request):
        if type(request) is not dict:
            raise Rejected("invalid_request", 400)
        op = request.get("op")
        fields = {
            "put": {"op", "stream", "generation", "revision", "sealed"},
            "reset": {"op", "stream", "generation", "revision"},
            "read": {"op", "stream", "generation"},
            "revoke": {"op", "stream"},
        }
        if type(op) is not str or op not in fields or set(request) != fields[op]:
            raise Rejected("invalid_request", 400)
        stream = stream_id(request["stream"])
        generation = counter(request["generation"]) if op != "revoke" else None
        revision = counter(request["revision"]) if op in ("put", "reset") else None
        sealed = sealed_bytes(request["sealed"]) if op == "put" else None
        digest = hashlib.sha256(sealed).hexdigest() if sealed is not None else None
        conn = self._connect()
        try:
            conn.execute("BEGIN IMMEDIATE")
            row = conn.execute("SELECT generation,revision,state,digest,sealed FROM memory_stream WHERE stream=?",
                               (stream,)).fetchone()
            result = self._apply(conn, row, op, stream, generation, revision, digest, sealed)
            conn.commit()
            return result
        finally:
            conn.close()

    @staticmethod
    def _receipt(stream, generation, revision, state, digest=None):
        return {"stream": stream, "generation": generation, "revision": revision,
                "state": state, "digest": digest}

    def _apply(self, conn, row, op, stream, generation, revision, digest, sealed):
        if row is None:
            if op == "revoke":
                # Retire even an unacknowledged first upload, racing or delayed.
                generation, revision, state = 0, 0, "revoked"
            elif op == "put" and (generation, revision) == (1, 1):
                state = "active"
            elif op == "read":
                raise Rejected("unknown_stream", 404)
            else:
                raise Rejected("sequence_gap")
            if conn.execute("SELECT COUNT(*) FROM memory_stream").fetchone()[0] >= MAX_STREAMS:
                raise Rejected("stream_capacity")
            conn.execute("INSERT INTO memory_stream VALUES (?,?,?,?,?,?)",
                         (stream, generation, revision, state, digest, sealed))
            return self._receipt(stream, generation, revision, state, digest)

        previous_gen, previous_rev, state, previous_hash, previous_sealed = row
        if op == "revoke":
            if state != "revoked":
                conn.execute("UPDATE memory_stream SET state='revoked',digest=NULL,sealed=NULL WHERE stream=?",
                             (stream,))
            return self._receipt(stream, previous_gen, previous_rev, "revoked")
        if state == "revoked":
            raise Rejected("stream_revoked")
        if op == "read":
            if generation != previous_gen:
                raise Rejected("generation_conflict")
            receipt = self._receipt(stream, previous_gen, previous_rev, state, previous_hash)
            if state == "active":
                receipt["sealed"] = base64.b64encode(previous_sealed).decode("ascii")
            return receipt

        if (generation, revision) == (previous_gen, previous_rev):
            if (op == "put" and state == "active" and digest == previous_hash
                    and sealed == previous_sealed) or (op == "reset" and state == "reset"):
                return self._receipt(stream, previous_gen, previous_rev, state, previous_hash)
            raise Rejected("identity_conflict")
        if op == "put" and (generation, revision) == (previous_gen, previous_rev + 1):
            state = "active"
        elif op == "reset" and (generation, revision) == (previous_gen + 1, 1):
            state = "reset"
        else:
            raise Rejected("sequence_conflict")
        conn.execute("UPDATE memory_stream SET generation=?,revision=?,state=?,digest=?,sealed=? WHERE stream=?",
                     (generation, revision, state, digest, sealed, stream))
        return self._receipt(stream, generation, revision, state, digest)

