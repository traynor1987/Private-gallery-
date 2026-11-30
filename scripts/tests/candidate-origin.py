"""Runner-only observer for two controlled HTTP paths. Never issues requests."""
import hashlib
import json
import os
from pathlib import Path
import sys
import threading
import time

PATHS = {"lifecycle-switch": "/script-probe", "private-tor": "/interactive"}


def observe(handler, root):
    ledger = root / "candidate-origin.jsonl"
    lock = threading.Lock()

    class ObservedHandler(handler):
        def do_GET(self):
            if self.path not in (*PATHS.values(), "/"):
                return super().do_GET()
            self.request_number = time.monotonic_ns()
            self.record("received")
            return super().do_GET()

        def record(self, phase, **extra):
            event = dict(phase=phase, path=self.path, request=self.request_number,
                         pid=os.getpid(), utc_ns=time.time_ns(), **extra)
            with lock, ledger.open("a", encoding="utf8") as out:
                out.write(json.dumps(event, sort_keys=True) + "\n")

        def send_bytes(self, status, body, *args, **kwargs):
            if self.path not in (*PATHS.values(), "/") or self.command != "GET":
                return super().send_bytes(status, body, *args, **kwargs)
            try:
                result = super().send_bytes(status, body, *args, **kwargs)
            except OSError as failure:
                self.record("write_failed", errno=failure.errno)
                raise
            self.record("written", status=status, size=len(body), sha256=hashlib.sha256(body).hexdigest())
            return result

    return ObservedHandler


class PublicationBatch:
    """Track actual Tor HS_DESC uploads from this ephemeral onion service only."""
    def __init__(self):
        self.announced = {}
        self.first_ack = None
        self.start = time.monotonic_ns()
        self.failures = 0

    def observe(self, line, address):
        fields = line.split()
        if len(fields) < 6 or fields[:2] != ["650", "HS_DESC"] or fields[3] != address:
            return False
        action, directory = fields[2], fields[5].split("~")[0].split("=")[0]
        if directory == "UNKNOWN":
            return False
        if action == "UPLOAD":
            self.announced[directory] = self.announced.get(directory, 0) + 1
        elif action == "UPLOADED" and self.announced.get(directory, 0) > 0:
            self.announced[directory] -= 1
            if self.first_ack is None:
                self.first_ack = {"elapsed_ms": (time.monotonic_ns()-self.start)//1000000,
                                  "directories": len(self.announced), "outstanding": sum(self.announced.values())}
        elif action == "FAILED" and directory in self.announced:
            self.failures += 1
            # The control protocol has no descriptor ID on UPLOADED. A failed
            # upload cannot safely be matched to a later acknowledgement.
            self.save(False)
            raise RuntimeError("Controlled onion directory rejected a fixture upload")
        else:
            return False
        ready = self.first_ack is not None and len(self.announced) >= 2 and not any(self.announced.values())
        self.save(ready)
        return ready

    def save(self, ready):
        receipt = Path("app/build/build99-reproduction/publication.json")
        receipt.parent.mkdir(parents=True, exist_ok=True)
        receipt.write_text(json.dumps(dict(first_ack=self.first_ack, ready=ready, failures=self.failures,
              directories=len(self.announced), outstanding_uploads=sum(self.announced.values()),
              elapsed_ms=(time.monotonic_ns()-self.start)//1000000, utc_ns=time.time_ns())))


def stage():
    # Decorate only the two disposable HTTP servers. Preserve their bind address,
    # TLS, response handler, descriptor publication, and independent client checks.
    target = Path("scripts/ci_onion_probe.py")
    source = target.read_text()
    anchor = "    Handler = handler_class(http.server.BaseHTTPRequestHandler, root, payload)"
    if source.count(anchor) != 1:
        raise ValueError("Unexpected fixture handler")
    source = source.replace(anchor, anchor + "\n    from candidate_origin import observe\n    Handler = observe(Handler, root)")
    first_upload = 'if line.startswith("650 HS_DESC UPLOADED ") and hostname.removesuffix(".onion") in line:'
    setup = "        published = False"
    if source.count(first_upload) != 1 or source.count(setup) != 1:
        raise ValueError("Unexpected onion publication loop")
    target.write_text(source.replace(setup, setup + "\n        from candidate_origin import PublicationBatch\n        batch = PublicationBatch()")
                      .replace(first_upload, 'if batch.observe(line, hostname.removesuffix(".onion")):'))
    Path("scripts/candidate_origin.py").write_bytes(Path(__file__).read_bytes())


def capture(phase, label, directory):
    if label not in PATHS:
        return
    root = Path(os.environ["RUNNER_TEMP"]) / "private-gallery-onion-probe"
    directory.mkdir(parents=True, exist_ok=True)
    marker = directory / "origin-begin.json"
    ledgers = [root / n for n in ("interactive-events.jsonl", "candidate-origin.jsonl")]
    if phase == "begin":
        marker.write_text(json.dumps({"utc_ns": time.time_ns(), "offsets": [p.stat().st_size if p.exists() else 0 for p in ledgers]}))
        return
    begin = json.loads(marker.read_text())
    def read_new(path, offset):
        if not path.exists() and offset == 0:
            return []
        with path.open('rb') as stream:
            stream.seek(offset)
            return [json.loads(line) for line in stream if line.endswith(b'\n')]
    native, trace = [read_new(p, o) for p, o in zip(ledgers, begin["offsets"])]
    path = PATHS[label]
    hits = sum(e.get("method") == "GET" and e.get("path") == path for e in native)
    events = [e for e in trace if e["path"] == path]
    received = {(e['pid'], e['request']) for e in events if e['phase'] == 'received'}
    completed = {(e['pid'], e['request']) for e in events if e['phase'] == 'written' and e['status'] == 200 and e['size'] > 0}
    receipt = dict(path=path, begin_utc_ns=begin["utc_ns"], end_utc_ns=time.time_ns(),
                   fixture_gets=hits, events=events, readiness_gets=sum(e.get("method") == "GET" and e.get("path") == "/" for e in native),
                   readiness_events=[e for e in trace if e["path"] == "/"], observer_installed=True)
    (directory / "origin-receipt.json").write_text(json.dumps(receipt, indent=2))
    if hits == 0 or len(received) != hits or not completed or not completed <= received:
        raise SystemExit("Missing matching controlled HTTP GET and completed 200 response")


if __name__ == "__main__":
    if sys.argv[1:] == ["stage"]:
        stage()
    elif len(sys.argv) == 4 and sys.argv[1] in ("begin", "end"):
        capture(sys.argv[1], sys.argv[2], Path(sys.argv[3]))
    else:
        raise SystemExit("Invalid observer operation")
