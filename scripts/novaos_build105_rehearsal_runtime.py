"""Exercise only an admitted, already-signed Build 105 rehearsal on hosted Android."""

import argparse
from contextlib import contextmanager
from hashlib import sha256
import json
import os
from pathlib import Path, PurePosixPath
import re
import subprocess

from novaos_build99_rehearsal import verify_tor_package
from novaos_build100_baseline import APK, digest_file
from novaos_build100_intake import commit_tree, git, require
from novaos_build100_whats_up import passing_transcript
from novaos_build101_receipts import parse
from novaos_build105_rehearsal_receipt import (
    BASELINE_CODE, BASELINE_SHA256, CODE, PHASES, verify_rehearsal_authority, verify_rehearsal_receipt,
)
from rehearse_in_app_update85 import CERTIFICATE, PACKAGE, rehearsal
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


def phase(label, app_hash, fixture_hash):
    method, code = PHASES[label]
    before = installed_identity(app_hash, fixture_hash, code)
    shell("input", "keyevent", "KEYCODE_WAKEUP")
    shell("wm", "dismiss-keyguard")
    name = f"{PACKAGE}.upgrade.UpgradeFixtureTest#{method}"
    log = shell("am", "instrument", "-w", "-r", "-e", "restartCheck", str(label in ("default_restart", "after_restart")).lower(),
                "-e", "baselineCode", str(BASELINE_CODE), "-e", "candidateCode", str(CODE), "-e", "class", name, RUNNER)
    passing_transcript(log, {name})
    return {"test": name, "before": before, "after": installed_identity(app_hash, fixture_hash, code),
            "transcript_sha256": sha256(log.encode()).hexdigest()}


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
        "GITHUB_RUN_ID": str(authority["run_id"]), "PRODUCTION_UPGRADE": "1",
    }
    require(all(env.get(name) == value for name, value in expected.items()),
            "Expected first-attempt hosted owner authorization for the Build 105 rehearsal lane")


def regular_inputs(paths):
    require(all(path.is_file() and not path.is_symlink() for path in paths),
            "Protected rehearsal input files must be regular files")


def verify_signed_inputs(root, tools, authority):
    from novaos_build105_release_assets import inspect_candidate, verify_assets

    candidate, instrumentation = root / "candidate.apk", root / "instrumentation.apk"
    compiled = root / "transfer" / "compiled-instrumentation.apk"
    unsigned = root / "transfer" / "app-unsigned.apk"
    signing_receipt = root / "signed-inputs.json"
    regular_inputs((candidate, instrumentation, compiled, unsigned, signing_receipt))
    worktree = root / "source"
    require(not (root / "transfer").is_symlink() and not worktree.is_symlink(), "Rehearsal input directories must be local")
    require(git(worktree, "rev-parse", "HEAD").decode().strip() == authority["build_source"]
            and commit_tree(worktree, authority["build_source"]) == authority["tree"]
            and not git(worktree, "status", "--porcelain", "--untracked-files=no"),
            "Signed candidate checkout differs from the admitted product source")
    baseline = verify_assets(root / "baseline", tools, BASELINE_SHA256, baseline=True)
    apk = inspect_candidate(candidate, tools)
    fixture, compiled_hash = digest_file(instrumentation), digest_file(compiled)
    signing_inputs = parse(signing_receipt.read_bytes())
    require(signing_inputs == {"unsigned_apk_sha256": digest_file(unsigned), "compiled_fixture_sha256": compiled_hash,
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


def run(root, tools):
    intake = root / "intake.json"
    regular_inputs((intake,))
    authority = parse(intake.read_bytes())
    hosted_context(os.environ, authority)
    require(root == Path(os.environ["RUNNER_TEMP"]).resolve() / "novaos105-intake" and not root.is_symlink()
            and tools == Path(os.environ["ANDROID_HOME"]).resolve() / "build-tools" / "36.0.0",
            "Rehearsal paths must stay within the reviewed hosted inputs")
    require(not (root / "receipt.json").exists(), "Rehearsal output already exists")
    baseline, apk, fixture, compiled, signed = verify_signed_inputs(root, tools, authority)
    source = authority["build_source"]
    baseline_file = root / "baseline" / APK
    with disposable_device() as home:
        adb("install", baseline_file)
        adb("install", root / "instrumentation.apk")
        shell("svc", "power", "stayon", "true")
        phases = {"seed": phase("seed", baseline, fixture)}
        shell("cmd", "package", "set-home-activity", "--user", "0", HOME)
        phases["default_before"] = phase("default_before", baseline, fixture)
        scratch = root / "upgrade-scratch"
        rehearsal(root / "candidate.apk", scratch, source, CODE)
        updater = parse((scratch / "in-app-update.json").read_bytes())
        phases["default_upgrade"] = phase("default_upgrade", apk, fixture)
        shell("am", "force-stop", PACKAGE)
        phases["default_restart"] = phase("default_restart", apk, fixture)
        shell("cmd", "package", "set-home-activity", "--user", "0", home)
        require(home_activity() == home, "Previous Home activity was not restored")
        phases["verify"] = phase("verify", apk, fixture)
        shell("am", "force-stop", PACKAGE)
        phases["after_restart"] = phase("after_restart", apk, fixture)
        require(home_activity() == home, "Restored Home changed after candidate restart")
        attempt = subprocess.run(["adb", "install", "--no-streaming", "-r", baseline_file],
                                 capture_output=True, text=True, timeout=240)
        refused = "INSTALL_FAILED_VERSION_DOWNGRADE"
        require(attempt.returncode != 0 and refused in attempt.stdout + attempt.stderr,
                "Android did not reject the authentic Build 104 downgrade")
        after_downgrade = installed_identity(apk, fixture, CODE)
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
