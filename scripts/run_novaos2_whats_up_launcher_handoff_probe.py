"""Bind a single unsigned launcher diagnostic to the reviewed test source."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys

SOURCE = "503ddc125fc9af2eba7cdd9701d0d79f71359eee"
TREE = "a9c94eb87bdaa26641b96650c95724679377d7ce"
BASE = "5b25b8e2099381987a243e927b2acdc3d17b8920"
REF = "refs/heads/feature/novaos2-whats-up-launcher-handoff-probe"
REPO = "traynor1987/Private-gallery-"
WORKFLOW = ".github/workflows/novaos2-api37.yml"
RUNNER = "scripts/run_novaos2_whats_up_launcher_handoff_probe.py"
CASE = "uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest"
METHOD = "launcherOpensSecureLocalConversationsAndWithholdsHeldText"
TEST_FILE = f'app/src/androidTest/java/{CASE.replace(".", "/")}.kt'
APP = "uk.co.traynor.privategallery.hiddenprototype"
AVD = "novaos-whats-up-handoff-probe"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def read(command, *, cwd=None, timeout=30):
    return subprocess.check_output(command, cwd=cwd, timeout=timeout, stderr=subprocess.DEVNULL)


def git(*args, cwd=None):
    return read(["git", *args], cwd=cwd).decode().strip()


def verify_source():
    head = git("rev-parse", "HEAD")
    expected = {
        "GITHUB_ACTIONS": "true", "GITHUB_EVENT_NAME": "push", "GITHUB_REF": REF,
        "GITHUB_REPOSITORY": REPO, "GITHUB_RUN_ATTEMPT": "1", "GITHUB_JOB": "verify",
        "GITHUB_WORKFLOW_REF": f"{REPO}/{WORKFLOW}@{REF}", "GITHUB_SHA": head, "GITHUB_WORKFLOW_SHA": head,
    }
    require(all(os.environ.get(key) == value for key, value in expected.items())
            and re.fullmatch(r"[1-9][0-9]*", os.environ.get("GITHUB_RUN_ID", "")),
            "Unexpected workflow, source, ref or attempt")
    require(git("rev-list", "--parents", "-1", head).split() == [head, SOURCE]
            and git("rev-list", "--parents", "-1", SOURCE).split() == [SOURCE, BASE]
            and git("rev-parse", f"{SOURCE}^{{tree}}") == TREE
            and git("diff", "--name-only", BASE, SOURCE).splitlines() == [TEST_FILE]
            and set(git("diff", "--name-only", SOURCE, head).splitlines()) == {WORKFLOW, RUNNER}
            and not git("status", "--porcelain"), "Unexpected diagnostic or test source delta")
    return {"workflow_source": head, "source": SOURCE, "tree": TREE,
            "run": int(os.environ["GITHUB_RUN_ID"]), "attempt": 1}


def parse_instrumentation(output):
    """Accept just one exact start and terminal result and never emit raw output."""
    identity = {"class": CASE, "test": METHOD, "numtests": "1"}
    fields, events, final = {}, [], []
    for line in output.splitlines():
        match = re.fullmatch(r"INSTRUMENTATION_STATUS: (class|test|numtests)=(.*)", line)
        if match:
            key, value = match.groups()
            require(key not in fields, "Duplicate instrumentation identity")
            fields[key] = value
        match = re.fullmatch(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", line)
        if match:
            require(fields == identity, "Instrumentation did not identify the exact selected case")
            events.append(int(match[1]))
            fields.clear()
        match = re.fullmatch(r"INSTRUMENTATION_CODE: (-?\d+)", line)
        if match:
            final.append(int(match[1]))
    require(not fields and events in ([1, 0], [1, -1], [1, -2]) and final == [-1],
            "Missing, extra, skipped or malformed instrumentation result")
    outcome = "passed" if events[1] == 0 else "assertion_or_instrumentation_failed"
    result = {"class": CASE, "method": METHOD, "started": 1, "terminal": 1,
              "status": events[1], "outcome": outcome}
    if events[1] != 0:
        # Keep only the fixed lifecycle witness emitted by the test's handoff timeout.
        states = set(re.findall(
            r"Last activity state: resumed=\[([A-Za-z(),= ]{0,256})\], resumedInboxes=([0-9]{1,2}), "
            r"inboxFocused=(true|false)(?:\s|$)", output
        ))
        require(len(states) <= 1, "Conflicting handoff diagnostic records")
        if states:
            activities, count, focused = states.pop()
            require(not activities or re.fullmatch(
                r"[A-Za-z]+\(\bfocused=(?:true|false)\)(?:, [A-Za-z]+\(focused=(?:true|false)\))*", activities
            ), "Malformed handoff lifecycle record")
            focused_activities = dict(re.findall(r"([A-Za-z]+)\(focused=(true|false)\)", activities))
            result.update(outcome="inbox_handoff_timeout", resumed_inboxes=int(count),
                          inbox_focused=focused == "true",
                          launcher_focus=focused_activities.get("NovaLauncherActivity", "unobserved"))
    return result


def adb(*args, timeout=30):
    return read(["adb", *args], timeout=timeout).decode().strip()


def digest(data):
    return hashlib.sha256(data).hexdigest()


def installed_hash(package):
    path = adb("shell", "pm", "path", package)
    require(re.fullmatch(r"package:/data/app/[A-Za-z0-9_./~+=-]+/base\.apk", path)
            and ".." not in path, "Expected one installed base APK")
    data = read(["adb", "exec-out", "cat", path.removeprefix("package:")], timeout=60)
    require(bool(data), "Installed APK is empty")
    return digest(data)


def exercise(source, checkout, artifact):
    require(git("rev-parse", "HEAD", cwd=checkout) == SOURCE
            and git("rev-parse", "HEAD^{tree}", cwd=checkout) == TREE
            and not git("status", "--porcelain", cwd=checkout), "The build checkout differs from the patched source")
    require(re.fullmatch(r"emulator-[0-9]+", adb("get-serialno"))
            and adb("emu", "avd", "name").splitlines()[:1] == [AVD]
            and adb("shell", "getprop", "ro.kernel.qemu") == "1"
            and adb("shell", "getenforce") == "Enforcing"
            and adb("shell", "getprop", "ro.build.version.sdk") == "37"
            and adb("shell", "getprop", "ro.build.version.release").split(".")[0] == "17",
            "Expected the disposable enforcing Android 17 API 37 emulator")
    fingerprint = adb("shell", "getprop", "ro.build.fingerprint")
    require(re.fullmatch(r"[A-Za-z0-9_.:/-]{1,160}", fingerprint), "Missing Android image fingerprint")
    apks = {
        APP: checkout / "app/build/outputs/apk/debug/app-debug.apk",
        APP + ".test": checkout / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk",
    }
    packages = adb("shell", "pm", "list", "packages")
    require(not re.search(r"^package:uk\.co\.traynor\.privategallery(?:\.|$)", packages, re.M),
            "Expected a fresh disposable app sandbox")
    built = {package: digest(apk.read_bytes()) for package, apk in apks.items()}
    for apk in apks.values():
        require(adb("install", "--no-streaming", str(apk), timeout=90).endswith("Success"), "Debug install failed")
    before = {package: installed_hash(package) for package in apks}
    require(before == built, "Installed APK differs from the exact build")
    adb("shell", "wm", "dismiss-keyguard")
    run = subprocess.run(
        ["adb", "shell", "am", "instrument", "-w", "-r", "-e", "class", f"{CASE}#{METHOD}",
         f"{APP}.test/androidx.test.runner.AndroidJUnitRunner"],
        capture_output=True, text=True, timeout=120,
    )
    result = parse_instrumentation(run.stdout)
    require(run.returncode == 0 or result["status"] < 0, "Instrumentation transport failed")
    after = {package: installed_hash(package) for package in apks}
    require(after == before and verify_source() == source and git("rev-parse", "HEAD", cwd=checkout) == SOURCE
            and not git("status", "--porcelain", cwd=checkout), "Source or installed APK changed during the test")
    artifact.mkdir(parents=True, exist_ok=False)
    (artifact / "result.json").write_text(json.dumps(
        {**source, **result, "fingerprint": fingerprint, "installed_before": before, "installed_after": after},
        sort_keys=True,
    ) + "\n")
    return result["status"] == 0


if __name__ == "__main__":
    try:
        require(sys.argv[1:] in (["--prepare"], []), "Unexpected probe argument")
        source = verify_source()
        workspace = Path(os.environ["RUNNER_TEMP"])
        checkout = workspace / "novaos-whats-up-handoff-source"
        if sys.argv[1:] == ["--prepare"]:
            require(not checkout.exists(), "Expected an unused diagnostic build checkout")
            git("worktree", "add", "--detach", str(checkout), SOURCE)
            require(git("rev-parse", "HEAD", cwd=checkout) == SOURCE, "Could not pin the build checkout")
        else:
            raise SystemExit(0 if exercise(source, checkout, workspace / "novaos-whats-up-handoff-evidence") else 1)
    except (ValueError, OSError, subprocess.SubprocessError, KeyError) as error:
        print(str(error) if type(error) is ValueError else f"Diagnostic unavailable: {type(error).__name__}", file=sys.stderr)
        raise SystemExit(2)
