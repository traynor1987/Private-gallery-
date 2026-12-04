"""Runner-only observer for two controlled HTTP paths. Never issues requests."""
import hashlib
import json
import os
import shutil
from pathlib import Path
import sys
import threading
import time

PACKAGE = "uk.co.traynor.privategallery"
LIFECYCLE = PACKAGE + ".HiddenMainBrowserLifecycle1762Test"
PRIVATE_APPS = PACKAGE + ".core.browser.hidden.HiddenPrivateAppsLive178Test#torCatalogueCrudOnionLaunchAndRevocationUseAuthenticatedSeparateProcess"
PATHS = {
    LIFECYCLE + "#realMainVpnTorVpnSwitchRetiresOldProcessAndDoesNotRestoreCookies": "/script-probe",
    PRIVATE_APPS: "/interactive",
}
REFUSALS = {
    LIFECYCLE + "#readableSocketRefusesUntilTheSameEndpointListens",
    PACKAGE + ".TorConnectorCandidateTest#realNativeConnectorRejectsPersistentRefusalAndRecoversAfterListen",
}
# The response bodies in the reviewed controlled origin are fixed test data.
EXPECTED = {
    "/script-probe": (86, "5494e1b646a7931609dc8eeb4857c76e8bab5d3336709d8e27aac0ea8c944bc0"),
    "/interactive": (1005, "63fbe86f43a3405641fcd8f593d95f74d9232cc8d01740c8c1f2567385336130"),
}


def observe(handler, root):
    ledger = root / "build99-origin.jsonl"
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
        receipt = Path("app/build/full99/tor-publication.json")
        receipt.parent.mkdir(parents=True, exist_ok=True)
        receipt.write_text(json.dumps(dict(first_ack=self.first_ack, ready=ready, failures=self.failures,
              directories=len(self.announced), outstanding_uploads=sum(self.announced.values()),
              elapsed_ms=(time.monotonic_ns()-self.start)//1000000, utc_ns=time.time_ns())))


PRIVATE_APP_RESULT = "private-apps-tor178-result.json"
PRIVATE_APP_CHECKS = {
    "real_child", "catalogue_crud", "public_pwa_discovery", "owner_isolation", "origin_observed_launch",
    "dedicated_controls", "separate_hidden_pin_reauthentication", "wrong_pin_and_cancel_no_origin_request",
    "document_download_encrypted_payload_verified", "document_native_chooser_confirmed",
    "document_upload_origin_hash_verified", "same_uid_unclaimed_caller_denied", "authentication_revoked",
    "dirty_editor_not_committed", "old_authority_denied_after_reauthentication", "catalogue_survived_reauthentication",
}
PRIVATE_APP_DISCOVERY_PROOF = {
    "second_public_pwa_discovery", "second_saved_as_website_fallback",
    "second_discovery_scope_present", "second_discovery_report",
}


def validate_private_apps_result(path):
    data = json.loads(path.read_text())
    if set(data) != PRIVATE_APP_CHECKS | PRIVATE_APP_DISCOVERY_PROOF | {"mode"} or data["mode"] != "TOR_ONLY" or not all(
            data[key] is True for key in PRIVATE_APP_CHECKS):
        raise ValueError("Incomplete Android Private Apps Tor security receipt")
    report = data["second_discovery_report"]
    if (data["second_public_pwa_discovery"] is not True
            or data["second_saved_as_website_fallback"] is not False
            or data["second_discovery_scope_present"] is not True
            or not isinstance(report, str)
            or "Compatible private web app:" not in report
            or "Runs inside Private Gallery" not in report):
        raise ValueError("Incomplete Android Private Apps Tor discovery receipt")


def collect_private_apps(output, batch):
    # Only these files are emitted by the reviewed method. Other additional test output may contain screenshots.
    names = ("private-apps-touch178-failure.json", "private-apps-tor-readiness178-failure.json", PRIVATE_APP_RESULT)
    for name in names:
        matches = list(output.rglob(name))
        if len(matches) > 1:
            raise ValueError("Duplicate Private Apps Tor output: " + name)
        if not matches:
            if name == PRIVATE_APP_RESULT:
                raise ValueError("Missing Android Private Apps Tor security receipt")
            continue
        source, = matches
        if source.is_symlink() or not source.is_file():
            raise ValueError("Unexpected Private Apps Tor output: " + name)
        if name == PRIVATE_APP_RESULT:
            validate_private_apps_result(source)
        shutil.copyfile(source, batch / name)


def capture(phase, label, directory):
    if label not in PATHS:
        return
    root = Path(os.environ["RUNNER_TEMP"]) / "private-gallery-onion-probe"
    directory.mkdir(parents=True, exist_ok=True)
    marker = directory / "origin-begin.json"
    ledgers = [root / n for n in ("interactive-events.jsonl", "build99-origin.jsonl")]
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
    receipt = dict(case=label, path=path, begin_utc_ns=begin["utc_ns"], end_utc_ns=time.time_ns(),
                   fixture_gets=hits, events=events, readiness_gets=sum(e.get("method") == "GET" and e.get("path") == "/" for e in native),
                   readiness_events=[e for e in trace if e["path"] == "/"], observer_installed=True)
    (directory / "origin-receipt.json").write_text(json.dumps(receipt, indent=2))
    if label == PRIVATE_APPS:
        collect_private_apps(Path("app/build/outputs/connected_android_test_additional_output"), directory)
    validate(receipt, label)


def validate(receipt, case):
    path = PATHS[case]
    if receipt["case"] != case or receipt["path"] != path or receipt["observer_installed"] is not True:
        raise ValueError("Incorrect controlled origin or test")
    start, end = receipt["begin_utc_ns"], receipt["end_utc_ns"]
    received, completed = set(), set()
    for event in receipt["events"]:
        if event["path"] != path or not start <= event["utc_ns"] <= end:
            raise ValueError("Origin evidence outside the active test window")
        request = event["pid"], event["request"]
        if event["phase"] == "received":
            if request in received:
                raise ValueError("Duplicate observed GET")
            received.add(request)
        elif event["phase"] == "written":
            if request not in received or request in completed or event["status"] != 200 or (event["size"], event["sha256"]) != EXPECTED[path]:
                raise ValueError("Unexpected or unmatched controlled origin response")
            completed.add(request)
    if not completed or len(received) != receipt["fixture_gets"]:
        raise ValueError("Missing matching controlled HTTP GET and exact completed 200 response")
    return len(completed)


if __name__ == "__main__":
    if len(sys.argv) != 4 or sys.argv[1] not in ("begin", "end"):
        raise SystemExit("Usage: build99_tor_origin.py begin|end SELECTOR BATCH_DIRECTORY")
    capture(sys.argv[1], sys.argv[2], Path(sys.argv[3]))
