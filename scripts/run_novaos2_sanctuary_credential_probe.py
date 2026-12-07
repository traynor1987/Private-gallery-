"""One arm of the matched Sanctuary credential comparison on the disposable CI emulator."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import threading
import time

BASE = "120a726334b51bf7cdf8f657960cf5aadc7515a5"
APP_TREE = "51c445372ea7d41e30a1a05d46834608e9f21f8e"
REF = "refs/heads/feature/novaos2-sanctuary-credential-v2-control"
REPO = "traynor1987/Private-gallery-"
WORKFLOW = ".github/workflows/novaos2-api37.yml"
RUNNER = "scripts/run_novaos2_sanctuary_credential_probe.py"
ARTIFACT = Path("app/build/novaos2/sanctuary-credential-probe")
APP_ID = "uk.co.traynor.privategallery.hiddenprototype"
TEST_ID = APP_ID + ".test"
CASE = "uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy70Test"
METHOD = "deviceCredentialAuthorisesOnlyTheWorkspacePause"
CONTROL = "uk.co.traynor.privategallery.core.sanctuary.SanctuaryDeviceCredentialControlTest"
CASES = {"sanctuary": (CASE, METHOD), "control": (CONTROL, "normalPlatformPromptReturnsDeviceCredential")}
CONTROL_FILE = f'app/src/androidTest/java/{CONTROL.replace(".", "/")}.kt'


def require(condition, message):
    if not condition:
        raise ValueError(message)


def read(command, timeout=12):
    return subprocess.check_output(command, stderr=subprocess.DEVNULL, timeout=timeout).decode().strip()


def git(*args):
    return read(["git", *args])


def verify_source():
    source = git("rev-parse", "HEAD")
    probe = os.environ.get("SANCTUARY_PROBE")
    require(probe in CASES, "Unexpected comparison arm")
    required = {"GITHUB_ACTIONS": "true", "GITHUB_EVENT_NAME": "push", "GITHUB_REF": REF,
                "GITHUB_REPOSITORY": REPO, "GITHUB_RUN_ATTEMPT": "1", "GITHUB_JOB": "verify",
                "GITHUB_WORKFLOW_REF": f"{REPO}/{WORKFLOW}@{REF}",
                "GITHUB_SHA": source, "GITHUB_WORKFLOW_SHA": source}
    require(all(os.environ.get(k) == v for k, v in required.items())
            and bool(re.fullmatch(r"[1-9][0-9]*", os.environ.get("GITHUB_RUN_ID", ""))),
            "Unexpected workflow, source, ref or attempt")
    require(git("rev-list", "--parents", "-n", "1", "HEAD").split() == [source, BASE]
            and git("rev-parse", "HEAD:app") == APP_TREE
            and set(git("diff", "--name-only", BASE, "HEAD").splitlines()) == {WORKFLOW, RUNNER, CONTROL_FILE}
            and not git("status", "--porcelain", "--untracked-files=no"), "Unexpected diagnostic source delta")
    return {"base": BASE, "source": source, "tree": git("rev-parse", "HEAD^{tree}"),
            "app_tree": APP_TREE, "probe": probe, "run": int(os.environ["GITHUB_RUN_ID"]), "attempt": 1}


def digest(data):
    return hashlib.sha256(data).hexdigest()


def installed_hash(package):
    line = read(["adb", "shell", "pm", "path", package])
    require(bool(re.fullmatch(r"package:/data/app/[A-Za-z0-9_./~+=-]+/base\.apk", line))
            and ".." not in line, "Expected one installed base APK")
    data = subprocess.check_output(["adb", "exec-out", "cat", line.removeprefix("package:")],
                                   stderr=subprocess.DEVNULL, timeout=60)
    require(bool(data), "Empty installed APK")
    return digest(data)


def parse_instrumentation(output, case, method):
    """Accept one exact start and terminal event, never serialize raw instrumentation."""
    fields, events, final = {}, [], []
    for line in output.splitlines():
        match = re.fullmatch(r"INSTRUMENTATION_STATUS: (class|test|numtests)=(.*)", line)
        if match:
            key, value = match.groups()
            require(key not in fields, "Duplicate instrumentation identity field")
            fields[key] = value
        match = re.fullmatch(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", line)
        if match:
            require(fields == {"class": case, "test": method, "numtests": "1"},
                    "Instrumentation did not identify exactly one selected method")
            events.append(int(match[1]))
            fields.clear()
        match = re.fullmatch(r"INSTRUMENTATION_CODE: (-?\d+)", line)
        if match:
            final.append(int(match[1]))
    require(not fields and events in ([1, 0], [1, -1], [1, -2]) and final == [-1],
            "Missing, extra, skipped or malformed instrumentation result")
    timed_out = "IllegalStateException: device credential paused Android app protection" in output
    require(events[1] != 0 or not timed_out, "Contradictory instrumentation result")
    return {"class": case, "method": method, "started": 1, "terminal": 1,
            "status": events[1], "protection_wait_timed_out": timed_out}


def focus_kind(dump):
    focus = [line for line in dump.splitlines() if "mCurrentFocus=" in line]
    for marker, label in (("BiometricPrompt}", "biometric_prompt"), ("ConfirmDeviceCredential", "credential_ui"),
                          (APP_ID, "debug_app"), ("com.google.android.apps.nexuslauncher", "launcher")):
        if any(marker in line for line in focus):
            return label
    return "other" if focus else "unobserved"


def focus_trace(stop, observations, start):
    while len(observations) < 100 and not stop.is_set():
        try:
            window = focus_kind(read(["adb", "shell", "dumpsys", "window", "displays"], timeout=3))
        except (subprocess.SubprocessError, UnicodeError):
            window = "unobserved"
        observations.append({"milliseconds": round((time.monotonic() - start) * 1000), "focus": window})
        stop.wait(0.35)


def platform_events():
    """Return only a timestamp, known system tag and event category."""
    tags = ("BiometricService", "AuthController", "BiometricPrompt")
    raw = read(["adb", "logcat", "-d", "-t", "250", "-v", "epoch", "-s", *tags], timeout=10)
    events = []
    for line in raw.splitlines():
        match = re.match(r"^(\d+\.\d+)\s+\d+\s+\d+\s+[VDIWEF]\s+([A-Za-z]+)\s*:\s*(.*)$", line)
        if not match or match[2] not in tags:
            continue
        event = re.search(r"\bonAuthentication(Succeeded|Error|Failed)\b", match[3])
        if event:
            events.append({"system_epoch": match[1], "tag": match[2], "category": event[1].lower()})
    return events


def control_events():
    """Collect only exact callback/phase categories and monotonic times, never messages."""
    raw = read(["adb", "logcat", "-d", "-v", "brief", "-s", "SanctuaryControlTrace:I"], timeout=10)
    pattern = (r"I/SanctuaryControlTrace\s*\(\s*\d+\): elapsed_ms=(\d{1,6}) "
               r"category=(prompt_requested|input_requested|input_returned|failed|error|succeeded) "
               r"type=(unavailable|device_credential|biometric|unknown)")
    events = []
    for line in raw.splitlines():
        match = re.fullmatch(pattern, line)
        if match:
            elapsed, category, auth_type = match.groups()
            if (category == "succeeded") == (auth_type != "unavailable"):
                events.append({"milliseconds": int(elapsed), "category": category, "authentication_type": auth_type})
    terminal = [event for event in events if event["category"] in ("error", "succeeded")]
    if len(terminal) > 1:
        return {"collection": "ambiguous", "events": events}
    return {"collection": "observed" if terminal else "terminal_unobserved", "events": events,
            "terminal": terminal[0] if terminal else None}


def control_success(callback):
    terminal = callback.get("terminal") or {}
    inputs = [event["milliseconds"] for event in callback.get("events", [])
              if event["category"] == "input_requested"]
    return (callback.get("collection") == "observed"
            and terminal.get("category") == "succeeded"
            and terminal.get("authentication_type") == "device_credential"
            and len(inputs) == 1 and inputs[0] <= terminal["milliseconds"])


def exercise(source):
    case, method = CASES[source["probe"]]
    require(read(["adb", "get-serialno"]).startswith("emulator-")
            and read(["adb", "shell", "getprop", "ro.kernel.qemu"]) == "1"
            and read(["adb", "emu", "avd", "name"]).splitlines()[:1] == ["novaos-sanctuary-credential-v2-probe"]
            and read(["adb", "shell", "getenforce"]) == "Enforcing", "Expected the fresh diagnostic emulator")
    ARTIFACT.mkdir(parents=True, exist_ok=False)
    subprocess.run(["bash", "scripts/verify_android17_device.sh", str(ARTIFACT)], check=True, capture_output=True)
    apks = {APP_ID: Path("app/build/outputs/apk/debug/app-debug.apk"),
            TEST_ID: Path("app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")}
    built = {pkg: digest(file.read_bytes()) for pkg, file in apks.items()}
    installed = set(read(["adb", "shell", "pm", "list", "packages"]).splitlines())
    require(not any(f"package:{pkg}" in installed for pkg in apks), "Expected an unused test device")
    stable, previous = 0, ""
    for _ in range(30):
        compositor = read(["adb", "shell", "pidof", "surfaceflinger"])
        ready = read(["adb", "shell", "service", "check", "package"]) == "Service package: found"
        stable = stable + 1 if ready and compositor and compositor == previous else 0
        previous = compositor
        if stable >= 5:
            break
        time.sleep(3)
    require(stable >= 5, "Disposable Android services did not stabilize")
    read(["adb", "shell", "wm", "dismiss-keyguard"])
    for file in apks.values():
        require(read(["adb", "install", "--no-streaming", str(file)], timeout=90).endswith("Success"),
                "Debug APK install failed")
    before = {pkg: installed_hash(pkg) for pkg in apks}
    require(before == built, "Installed APK differs before instrumentation")
    read(["adb", "shell", "input", "keyevent", "KEYCODE_WAKEUP"])
    read(["adb", "shell", "wm", "dismiss-keyguard"])
    for attempt in range(30):
        window = focus_kind(read(["adb", "shell", "dumpsys", "window", "displays"]))
        awake = re.search(r"^\s*mWakefulness=Awake$", read(["adb", "shell", "dumpsys", "power"]), re.M)
        if window == "launcher" and awake:
            break
        if attempt == 0:
            read(["adb", "shell", "input", "keyevent", "KEYCODE_HOME"])
        time.sleep(1)
    else:
        raise ValueError("Stock launcher not ready before probe")
    read(["adb", "logcat", "-c"])  # Clear the synthetic emulator log before this one test.
    start, stop, windows = time.monotonic(), threading.Event(), []
    monitor = threading.Thread(target=focus_trace, args=(stop, windows, start))
    monitor.start()
    try:
        run = subprocess.run(["adb", "shell", "am", "instrument", "-w", "-r", "-e", "class", f"{case}#{method}",
                              f"{TEST_ID}/androidx.test.runner.AndroidJUnitRunner"],
                             capture_output=True, text=True, timeout=120)
        result = parse_instrumentation(run.stdout, case, method)
        require(run.returncode == 0 or result["status"] < 0, "Instrumentation transport failed")
    finally:
        stop.set()
        monitor.join()
        (ARTIFACT / "focus.json").write_text(json.dumps(windows) + "\n")
        try:
            (ARTIFACT / "platform-events.json").write_text(json.dumps(platform_events()) + "\n")
        except (subprocess.SubprocessError, UnicodeError):
            (ARTIFACT / "platform-events.json").write_text('{"collection":"unavailable"}\n')
        if source["probe"] == "control":
            try:
                callback = control_events()
            except (subprocess.SubprocessError, UnicodeError):
                callback = {"collection": "unavailable"}
            (ARTIFACT / "control-events.json").write_text(json.dumps(callback, sort_keys=True) + "\n")
    after = {pkg: installed_hash(pkg) for pkg in apks}
    require(after == before and verify_source() == source, "Source or installed APK changed during the probe")
    (ARTIFACT / "result.json").write_text(json.dumps({**source, **result, "adb_status": run.returncode,
        "installed_before": before, "installed_after": after}, sort_keys=True) + "\n")
    if source["probe"] == "control" and result["status"] == 0:
        require(control_success(callback), "Control passed without a unique device credential success after submission")
    return result["status"] == 0


if __name__ == "__main__":
    try:
        require(sys.argv[1:] in (["--source"], []), "Unexpected probe argument")
        source = verify_source()
        if sys.argv[1:] == ["--source"]:
            print(json.dumps(source, sort_keys=True))
        else:
            raise SystemExit(0 if exercise(source) else 1)
    except (ValueError, OSError, subprocess.SubprocessError, UnicodeError) as error:
        # Never stringify a subprocess exception or print raw instrumentation/windows/logs.
        print(str(error) if type(error) is ValueError else f"Probe unavailable: {type(error).__name__}", file=sys.stderr)
        raise SystemExit(2)
