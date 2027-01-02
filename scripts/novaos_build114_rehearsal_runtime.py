"""Exercise only an admitted, already-signed Build 114 rehearsal on hosted Android."""

import argparse
from contextlib import contextmanager
from hashlib import sha256
import json
import os
from pathlib import Path, PurePosixPath
import re
import subprocess
import time

from novaos_build99_rehearsal import verify_tor_package
from novaos_build100_baseline import APK, digest_file
from novaos_build100_intake import require
from novaos_build100_whats_up import passing_transcript
from novaos_build101_receipts import parse
from novaos_build114_rehearsal_receipt import (
    BASELINE_CODE, BASELINE_SHA256, CODE, PHASES, verify_rehearsal_authority, verify_rehearsal_receipt,
)
from rehearse_in_app_update114 import CERTIFICATE, PACKAGE, rehearsal
from verify_evidence179_distribution import verify as verify_ocr
from verify_signed_upgrade1711 import verify as verify_payload

TEST = PACKAGE + ".test"
RUNNER = TEST + "/androidx.test.runner.AndroidJUnitRunner"
HOME = PACKAGE + "/.launcher.NovaLauncherActivity"
REPOSITORY = "traynor1987/Private-gallery-"
BRANCH = "release-controls/novaos-build101"
WORKFLOW = ".github/workflows/novaos-release-approval.yml"
REF = f"refs/heads/{BRANCH}"
OWNER = "traynor1987"
REPOSITORY_ID = "1374324372"


def command(*args):
    return subprocess.run(args, check=True, capture_output=True, text=True, timeout=240).stdout.strip()


def adb(*args):
    return command("adb", *args)


def shell(*args):
    return adb("shell", *args)


def observed_offline_device():
    """Require the same effective network isolation as Build 114 qualification."""
    wifi = shell("cmd", "wifi", "status")
    default_networks = re.findall(r"(?m)^[ \t]*Active default network:[ \t]*(.*?)[ \t]*$",
                                  shell("dumpsys", "connectivity"))
    return (shell("settings", "get", "global", "airplane_mode_on") == "1"
            and "Wifi is disabled" in wifi.splitlines()
            and "Wifi is enabled" not in wifi.splitlines()
            and default_networks == ["none"]
            and shell("ip", "-4", "route", "show", "default") == ""
            and shell("ip", "-6", "route", "show", "default") == "")


def require_offline_device():
    require(observed_offline_device(), "Disposable emulator lost offline isolation")


def configure_offline_device():
    # No app or fixture is installed until the effective offline topology is
    # measured. adb reverse still supplies the controlled local updater routes.
    require(shell("getprop", "ro.hardware") in ("ranchu", "goldfish"),
            "Expected disposable emulator hardware")
    shell("cmd", "connectivity", "airplane-mode", "enable")
    shell("svc", "wifi", "disable")
    shell("svc", "data", "disable")
    for observation in range(15):
        if observed_offline_device():
            print("NOVA_REHEARSAL_DEVICE_OFFLINE confirmed", flush=True)
            return
        if observation != 14:
            time.sleep(2)
    raise ValueError("Effective offline state could not be established; refusing rehearsal")


def installed_apk(package):
    path = shell("pm", "path", package)
    require(re.fullmatch(r"package:/data/app/[A-Za-z0-9_./~+=-]+/base\.apk", path) is not None,
            f"Expected exactly one installed APK for {package}")
    resolved = path.removeprefix("package:")
    require(".." not in PurePosixPath(resolved).parts, "Invalid installed APK path")
    match = re.fullmatch(r"([a-f0-9]{64})\s+" + re.escape(resolved), shell("sha256sum", resolved))
    require(match is not None, f"Cannot measure installed bytes for {package}")
    return match[1]


def installed_identity(app, fixture, code):
    require(installed_apk(PACKAGE) == app and installed_apk(TEST) == fixture
            and set(re.findall(r"(?m)^\s+versionCode=(\d+)\b", shell("dumpsys", "package", PACKAGE))) == {str(code)},
            f"Installed APKs differ from the measured Build {code} upgrade inputs")
    return {"app_sha256": app, "instrumentation_sha256": fixture, "version_code": code}


def check_fixture_manifest(tools, fixture):
    badging = command(tools / "aapt", "dump", "badging", fixture)
    manifest = command(tools / "aapt", "dump", "xmltree", fixture, "AndroidManifest.xml")
    require(re.search(r"^package: name='" + re.escape(TEST) + r"'", badging, re.M)
            and len(re.findall(r"(?m)^\s*E: instrumentation\b", manifest)) == 1
            and re.findall(r'A: android:targetPackage\([^)]*\)="([^"]+)"', manifest) == [PACKAGE]
            and len(re.findall(r'A: android:name\([^)]*\)="androidx\.test\.runner\.AndroidJUnitRunner"', manifest)) == 1,
            "Fixture manifest does not target the reviewed application")


def check_original_signature(tools, apk):
    result = command(tools / "apksigner", "verify", "--min-sdk-version", "24", "--verbose", "--print-certs", apk)
    schemes = {
        "Verified using v2 scheme (APK Signature Scheme v2): true",
        "Verified using v3 scheme (APK Signature Scheme v3): true",
    }
    require(re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([a-f0-9]{64})$", result, re.M) == [CERTIFICATE]
            and re.findall(r"^Number of signers: (\d+)$", result, re.M) == ["1"]
            and schemes.issubset(result.splitlines()),
            "Protected APK requires the single original certificate and verified v2 and v3 signatures")


def phase_failure_details(log, name):
    """Bounded diagnostic classifications only; never release raw fixture/device data."""
    statuses, exceptions, frames = [], [], []
    for line in log.splitlines():
        m = re.fullmatch(r"INSTRUMENTATION_STATUS_CODE:\s*(-?\d{1,3})", line)
        if m:
            statuses.append(int(m[1]))
        m = re.match(r"(?:INSTRUMENTATION_STATUS: stack=|Caused by: )((?:java|javax|android|androidx|kotlin|org\.junit|junit)\.[A-Za-z0-9_.$]{1,160}(?:Exception|Error|Failure))(?::|$)", line.strip())
        if m:
            exceptions.append(m[1])
        m = re.fullmatch(r"\s*at (" + re.escape(PACKAGE) + r"\.[A-Za-z0-9_.$]+)\(([A-Za-z0-9_.]+\.(?:kt|java):(\d{1,6}))\)", line)
        if m:
            frames.append({"method": m[1], "source": m[2]})
    return {"test": name, "status_codes": statuses[:20], "exceptions": exceptions[:10],
            "source_frames": frames[:20], "transcript_sha256": sha256(log.encode()).hexdigest(),
            "explicit_failure": any(line.startswith(("INSTRUMENTATION_FAILED", "INSTRUMENTATION_ABORTED", "FAILURES!!!"))
                                    for line in log.splitlines())}

def phase(label, app_hash, fixture_hash):
    require_offline_device()
    method, code = PHASES[label]
    before = installed_identity(app_hash, fixture_hash, code)
    shell("input", "keyevent", "KEYCODE_WAKEUP")
    shell("wm", "dismiss-keyguard")
    name = f"{PACKAGE}.upgrade.UpgradeFixtureTest#{method}"
    log = shell("am", "instrument", "-w", "-r", "-e", "restartCheck", str(label in ("default_restart", "after_restart")).lower(),
                "-e", "baselineCode", str(BASELINE_CODE), "-e", "candidateCode", str(CODE), "-e", "class", name, RUNNER)
    try:
        passing_transcript(log, {name})
    except ValueError:
        print("NOVA_POPULATED_FAILURE " + json.dumps({"phase": label, **phase_failure_details(log, name)},
                                                     sort_keys=True), flush=True)
        # Existing fixture emits fixed synthetic welcome/focus classifications.
        try:
            observed = shell("logcat", "-d", "-s", "Nova106Diag:I", "*:S")
            markers = [m[1] for line in observed.splitlines()
                       if (m := re.search(r"Nova106Diag\s*:\s*((?:WELCOME_|HOME_RESUMED_|ACTIVITY_FOCUS_)[A-Z0-9_]{1,100})$", line))]
            print("NOVA_POPULATED_FOCUS " + json.dumps(markers[-40:]), flush=True)
        except (subprocess.SubprocessError, OSError):
            print("NOVA_POPULATED_FOCUS unavailable", flush=True)
        raise
    after = installed_identity(app_hash, fixture_hash, code)
    require_offline_device()
    digest = sha256(log.encode()).hexdigest()
    print("NOVA_POPULATED_PHASE_PASS " + json.dumps({"phase": label, "version_code": code,
                                                     "transcript_sha256": digest}, sort_keys=True), flush=True)
    return {"test": name, "before": before, "after": after, "transcript_sha256": digest}


def home_activity():
    result = shell("cmd", "package", "resolve-activity", "--brief", "--user", "0", "-a",
                   "android.intent.action.MAIN", "-c", "android.intent.category.HOME").splitlines()
    require(result and re.fullmatch(r"[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+", result[-1]), "Could not resolve current Home")
    return result[-1]


def hosted_context(env, authority):
    verify_rehearsal_authority(authority)
    expected = {
        "GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted", "GITHUB_EVENT_NAME": "push",
        "GITHUB_REPOSITORY": REPOSITORY, "GITHUB_REPOSITORY_ID": REPOSITORY_ID,
        "GITHUB_REF": REF, "GITHUB_RUN_ATTEMPT": "1", "GITHUB_JOB": "protected_upgrade",
        "GITHUB_ACTOR": OWNER, "GITHUB_TRIGGERING_ACTOR": OWNER, "GITHUB_ACTOR_ID": str(authority["owner_id"]),
        "GITHUB_SHA": authority["owner_commit"], "GITHUB_WORKFLOW_SHA": authority["owner_commit"],
        "GITHUB_WORKFLOW_REF": f"{REPOSITORY}/{WORKFLOW}@{REF}",
        "GITHUB_RUN_ID": str(authority["run_id"]),
    }
    require(all(env.get(name) == value for name, value in expected.items()),
            "Expected first-attempt hosted owner authorization for the Build 114 rehearsal lane")


def regular_inputs(paths):
    require(all(path.is_file() and not path.is_symlink() for path in paths),
            "Protected rehearsal input files must be regular files")


def verify_signed_inputs(root, tools, authority):
    from novaos_build114_rehearsal_inputs import verify_collected
    from novaos_build114_release_assets import inspect_candidate, verify_assets

    candidate, instrumentation = root / "candidate.apk", root / "instrumentation.apk"
    compiled = root / "transfer" / "compiled-instrumentation.apk"
    unsigned = root / "transfer" / "app-unsigned.apk"
    signing_receipt = root / "signed-inputs.json"
    regular_inputs((candidate, instrumentation, compiled, unsigned, signing_receipt))
    worktree = root / "source"
    require(not (root / "transfer").is_symlink() and not worktree.is_symlink(), "Rehearsal input directories must be local")
    prepared = verify_collected(root, tools, authority)
    baseline = verify_assets(root / "baseline", tools, BASELINE_SHA256, baseline=True)
    apk = inspect_candidate(candidate, tools)
    fixture, compiled_hash = digest_file(instrumentation), digest_file(compiled)
    signing_inputs = parse(signing_receipt.read_bytes())
    require(signing_inputs == {"unsigned_apk_sha256": prepared["app_sha256"], "compiled_fixture_sha256": compiled_hash,
                              "signed_apk_sha256": apk, "signed_fixture_sha256": fixture},
            "Signed APKs differ from the protected signing-input receipt")
    command(tools / "zipalign", "-c", "-P", "16", "4", candidate)
    check_original_signature(tools, candidate)
    verify_payload(unsigned, candidate)
    check_fixture_manifest(tools, compiled)
    check_fixture_manifest(tools, instrumentation)
    check_original_signature(tools, instrumentation)
    verify_payload(compiled, instrumentation)
    command("python3", Path(__file__).with_name("verify_backup_exclusions.py"), "--project", worktree,
            "--apk", candidate, "--aapt2", tools / "aapt2")
    verify_tor_package(candidate, worktree)
    verify_ocr(candidate, ("arm64-v8a", "x86_64"))
    return baseline, apk, fixture, compiled_hash, signing_inputs


@contextmanager
def disposable_device():
    serial = adb("get-serialno")
    require(re.fullmatch(r"emulator-[0-9]+", serial) is not None, "Selected device is not a disposable emulator")
    os.environ["ANDROID_SERIAL"] = serial
    require(shell("getprop", "ro.kernel.qemu") == "1" and shell("getprop", "ro.build.version.sdk") == "37"
            and shell("getenforce") == "Enforcing", "Expected an enforcing Android 17 emulator")
    product = {f"package:{PACKAGE}", f"package:{TEST}"}
    require(product.isdisjoint(shell("pm", "list", "packages").splitlines()),
            "Disposable emulator already holds product data or instrumentation")
    home = home_activity()
    require(not home.startswith(PACKAGE + "/"), "Expected an independent original Home")
    power = shell("settings", "get", "global", "stay_on_while_plugged_in")
    require(power == "null" or re.fullmatch(r"[0-9]+", power), "Unexpected disposable power setting")
    try:
        yield home
    finally:
        failures = []
        try:
            if home_activity() != home:
                shell("cmd", "package", "set-home-activity", "--user", "0", home)
        except (subprocess.SubprocessError, OSError, ValueError) as exc:
            failures.append(exc)
        for package in (TEST, PACKAGE):
            try:
                if f"package:{package}" in shell("pm", "list", "packages", package).splitlines():
                    adb("uninstall", package)
            except (subprocess.SubprocessError, OSError) as exc:
                failures.append(exc)
        try:
            if power == "null":
                shell("settings", "delete", "global", "stay_on_while_plugged_in")
            else:
                shell("settings", "put", "global", "stay_on_while_plugged_in", power)
            require(home_activity() == home and product.isdisjoint(shell("pm", "list", "packages").splitlines()),
                    "Disposable rehearsal device retained Home or fixture package changes")
        except (subprocess.SubprocessError, OSError, ValueError) as exc:
            failures.append(exc)
        require(not failures, "Rehearsal cleanup could not restore the disposable Android device")


def original_home_focus_evidence(home, windows, power):
    """Classify a bounded snapshot without printing raw window titles or dumps."""
    component_pattern = r"[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+"
    def normalize(component):
        package, activity = component.split("/", 1)
        return package + "/" + (package + activity if activity.startswith(".") else activity)

    # PowerManagerService prints the global wakefulness in the top-level state
    # section; later notifier/group telemetry is not the authoritative field.
    lines = power.splitlines()
    starts = [i for i, line in enumerate(lines) if line == "Power Manager State:"]
    ends = [i for i, line in enumerate(lines) if line == "Settings and Configuration:"]
    scoped = len(starts) == len(ends) == 1 and starts[0] < ends[0]
    def fields(values):
        return [line.strip().removeprefix("mWakefulness=") for line in values
                if line.strip().startswith("mWakefulness=")]
    awake = fields(lines[starts[0] + 1:ends[0]]) if scoped else []
    evidence = {"power": awake[0] if len(awake) == 1 and awake[0] in
                ("Awake", "Asleep", "Dreaming", "Dozing") else "UNKNOWN_OR_AMBIGUOUS",
                "power_state_section": "UNIQUE" if scoped else "MISSING_OR_AMBIGUOUS",
                "wakefulness_field_count": len(fields(lines)),
                "global_wakefulness_field_count": len(awake)}
    def result(reason):
        return {"reason": reason, **evidence}

    if not re.fullmatch(component_pattern, home):
        return result("HOME_COMPONENT_INVALID")
    evidence["expected_home"] = home
    if "Application Not Responding" in windows:
        return result("ANR_MARKER")
    # DisplayContent.dump emits one mCurrentFocus per display, not per device.
    displays = {}
    current = None
    for raw in windows.splitlines():
        line = raw.strip()
        if line.startswith("Display: mDisplayId="):
            match = re.fullmatch(r"Display: mDisplayId=([0-9]+)(?: \(organized\))?", line)
            if not match or int(match[1]) in displays:
                return result("DISPLAY_HEADER_INVALID_OR_DUPLICATE")
            current = int(match[1])
            displays[current] = []
        elif line.startswith("mCurrentFocus="):
            if current is None:
                return result("UNSCOPED_FOCUS")
            displays[current].append(line.removeprefix("mCurrentFocus="))
    evidence["display_count"] = len(displays)
    evidence["focus_field_counts"] = [len(displays[key]) for key in sorted(displays)]
    if 0 not in displays:
        return result("DEFAULT_DISPLAY_MISSING")
    if any(len(values) != 1 for values in displays.values()):
        return result("FOCUS_FIELD_MISSING_OR_DUPLICATE")
    if any(values != ["null"] for key, values in displays.items() if key != 0):
        return result("SECONDARY_DISPLAY_FOCUSED")
    focus = displays[0][0]
    if focus == "null":
        return result("DEFAULT_FOCUS_NULL")
    match = re.fullmatch(r"Window\{[a-fA-F0-9]+ u([0-9]+) (.+)\}", focus)
    if not match:
        return result("FOCUS_WINDOW_FORMAT_UNKNOWN")
    if match[1] != "0":
        return result("FOCUS_WRONG_USER")
    if not re.fullmatch(component_pattern, match[2]):
        return result("FOCUS_TITLE_NOT_COMPONENT")
    evidence["focused_component"] = match[2]
    if normalize(match[2]) != normalize(home):
        return result("FOCUS_OTHER_COMPONENT")
    if awake != ["Awake"]:
        return result("POWER_NOT_UNIQUELY_AWAKE")
    return result("CONFIRMED")


def focused_original_home(home, windows, power):
    """Require exact user-0 Home on display 0, no other focus, and awake power."""
    return original_home_focus_evidence(home, windows, power)["reason"] == "CONFIRMED"


def prepare_original_home_focus(home):
    """Only the isolated protected rehearsal: start the exact fixture from a settled original Home."""
    require(home_activity() == home, "Original Home role differs before focus preflight")
    shell("input", "keyevent", "KEYCODE_WAKEUP")
    shell("wm", "dismiss-keyguard")
    shell("input", "keyevent", "KEYCODE_HOME")
    consecutive = 0
    for observation in range(30):
        require(home_activity() == home, "Original Home role changed during focus preflight")
        windows = shell("dumpsys", "window", "displays")
        power = shell("dumpsys", "power")
        evidence = original_home_focus_evidence(home, windows, power)
        print("DIAGNOSTIC: ORIGINAL_HOME_FOCUS_OBSERVATION " +
              json.dumps({"poll": observation + 1, **evidence}, sort_keys=True), flush=True)
        consecutive = consecutive + 1 if evidence["reason"] == "CONFIRMED" else 0
        if consecutive == 2:
            require(home_activity() == home, "Original Home role changed at focus admission")
            print("DIAGNOSTIC: ORIGINAL_HOME_FOCUS_CONFIRMED", flush=True)
            return
        if observation != 29:
            time.sleep(1)
    raise ValueError("Original Home never acquired stable window focus")


def run(root, tools):
    intake = root / "intake.json"
    regular_inputs((intake,))
    authority = parse(intake.read_bytes())
    hosted_context(os.environ, authority)
    require(os.environ.get("PRODUCTION_UPGRADE") == "1", "Expected the protected disposable Android exercise")
    require(root == Path(os.environ["RUNNER_TEMP"]).resolve() / "novaos114-intake" and not root.is_symlink()
            and tools == Path(os.environ["ANDROID_HOME"]).resolve() / "build-tools" / "36.0.0",
            "Rehearsal paths must stay within the reviewed hosted inputs")
    require(not (root / "receipt.json").exists(), "Rehearsal output already exists")
    baseline, apk, fixture, compiled, signed = verify_signed_inputs(root, tools, authority)
    source = authority["build_source"]
    baseline_file = root / "baseline" / APK
    with disposable_device() as home:
        configure_offline_device()
        adb("install", baseline_file)
        adb("install", root / "instrumentation.apk")
        shell("svc", "power", "stayon", "true")
        phases = {"seed": phase("seed", baseline, fixture)}
        shell("cmd", "package", "set-home-activity", "--user", "0", HOME)
        phases["default_before"] = phase("default_before", baseline, fixture)
        scratch = root / "upgrade-scratch"
        require_offline_device()
        rehearsal(root / "candidate.apk", scratch, source, CODE)
        require_offline_device()
        updater = parse((scratch / "in-app-update.json").read_bytes())
        phases["default_upgrade"] = phase("default_upgrade", apk, fixture)
        shell("am", "force-stop", PACKAGE)
        phases["default_restart"] = phase("default_restart", apk, fixture)
        shell("cmd", "package", "set-home-activity", "--user", "0", home)
        require(home_activity() == home, "Previous Home activity was not restored")
        prepare_original_home_focus(home)
        phases["verify"] = phase("verify", apk, fixture)
        shell("am", "force-stop", PACKAGE)
        prepare_original_home_focus(home)
        phases["after_restart"] = phase("after_restart", apk, fixture)
        require(home_activity() == home, "Restored Home changed after candidate restart")
        require_offline_device()
        attempt = subprocess.run(["adb", "install", "--no-streaming", "-r", baseline_file],
                                 capture_output=True, text=True, timeout=240)
        refused = "INSTALL_FAILED_VERSION_DOWNGRADE"
        require(attempt.returncode != 0 and refused in attempt.stdout + attempt.stderr,
                "Android did not reject the authentic Build 113 downgrade")
        after_downgrade = installed_identity(apk, fixture, CODE)
        require_offline_device()
    fields = ("stage", "tree", "controls", "controls_tree", "run_id", "owner_id", "intent_sha256", "audit",
              "security_evidence_sha256", "technical_audit_sha256", "owner_commit", "owner_tree", "rehearsal")
    receipt = {**{field: authority[field] for field in fields}, "schema": 1, "result": "PASS", "source": source,
               "certificate_sha256": CERTIFICATE, "baseline_sha256": baseline, "candidate_sha256": apk,
               "instrumentation_sha256": fixture, "compiled_fixture_sha256": compiled,
               "packaging": {"tor": True, "ocr": True, "backup_exclusions": True}, "phases": phases, "updater": updater,
               "downgrade": refused, "after_downgrade": after_downgrade, "signing_inputs": signed}
    verify_rehearsal_receipt(receipt, authority)
    with (root / "receipt.json").open("x") as stream:
        json.dump(receipt, stream, sort_keys=True)
        stream.write("\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path)
    parser.add_argument("tools", type=Path)
    args = parser.parse_args()
    run(args.root.absolute(), args.tools.resolve())
