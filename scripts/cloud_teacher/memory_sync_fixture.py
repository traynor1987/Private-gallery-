"""Loopback-only synthetic test HTTP handler. Not imported by server.py or Docker."""
import json
import sqlite3
from server import Handler, authorize
from memory_sync import MAX_ENVELOPE, Rejected

MAX_BODY = 4 * ((MAX_ENVELOPE + 2) // 3) + 1024


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError("duplicate field")
        result[key] = value
    return result


class MemorySyncFixtureHandler(Handler):
    def do_POST(self):
        # Refuse anything beside the synthetic transport. In particular no paid
        # analysis even if supplied fixture server attributes would permit it.
        if self.path != "/memory/synthetic":
            self.send_failure(404, "not_found")
            return
        if not authorize(self.headers.get("Authorization", ""), self.server.owner_token):
            self.send_failure(401, "authentication_required")
            return
        if self.server.server_address[0] != "127.0.0.1":
            self.send_failure(404, "not_found")
            return
        if getattr(self.server, "memory_store", None) is None:
            self.send_failure(404, "not_found")
            return
        try:
            lengths = self.headers.get_all("Content-Length", [])
            if len(lengths) != 1 or self.headers.get("Transfer-Encoding") is not None:
                raise ValueError()
            size = int(lengths[0])
            if not 0 < size <= MAX_BODY:
                raise ValueError()
            raw = self.rfile.read(size)
            if len(raw) != size:
                raise ValueError()
            request = json.loads(raw.decode("utf-8"), object_pairs_hook=unique_object)
            response = self.server.memory_store.apply(request)
        except Rejected as refusal:
            self.send_failure(refusal.code, refusal.reason)
            return
        except (UnicodeError, ValueError, TypeError):
            self.send_failure(400, "invalid_request")
            return
        except (OSError, sqlite3.Error):
            self.send_failure(503, "memory_store_unavailable")
            return
        self.send_json(response)
