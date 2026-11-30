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
            if self.path not in PATHS.values():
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
            if self.path not in PATHS.values() or self.command != "GET":
                return super().send_bytes(status, body, *args, **kwargs)
            try:
                result = super().send_bytes(status, body, *args, **kwargs)
            except OSError as failure:
                self.record("write_failed", errno=failure.errno)
                raise
            self.record("written", status=status, size=len(body), sha256=hashlib.sha256(body).hexdigest())
            return result

    return ObservedHandler


def stage():
    # Decorate only the two disposable HTTP servers. Preserve their bind address,
    # TLS, response handler, descriptor publication, and independent client checks.
    target = Path("scripts/ci_onion_probe.py")
    source = target.read_text()
    anchor = "    Handler = handler_class(http.server.BaseHTTPRequestHandler, root, payload)"
    if source.count(anchor) != 1:
        raise ValueError("Unexpected fixture handler")
    target.write_text(source.replace(anchor, anchor + "\n    from candidate_origin import observe\n    Handler = observe(Handler, root)"))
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
                   fixture_gets=hits, events=events, observer_installed=True)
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
