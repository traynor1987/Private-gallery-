"""Verify and exercise already-signed Build 100 rehearsal inputs on a disposable emulator."""

import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import re
import subprocess
from zipfile import BadZipFile

from novaos_build100_baseline import APK, BASELINE_SHA256, REPOSITORY, verify_baseline_assets
from novaos_build100_hosted_intake import REF, STAGE, write_receipt
from novaos_build100_intake import commit_tree, git, is_sha, require
from novaos_build100_protected_evidence import SOURCE, TREE
from novaos_build100_whats_up import passing_transcript
from novaos_build99_rehearsal import CERTIFICATE, verify_tor_package
from rehearse_in_app_update85 import PACKAGE, rehearsal
from verify_code80_apk_identity import inspect
from verify_evidence179_distribution import verify as verify_ocr
from verify_signed_upgrade1711 import verify as verify_fixture_payload


TEST = PACKAGE + ".test"
RUNNER = TEST + "/androidx.test.runner.AndroidJUnitRunner"
TEST_CLASS = PACKAGE + ".upgrade.UpgradeFixtureTest"
HOME = PACKAGE + "/.launcher.NovaLauncherActivity"


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def adb(*args, check=True):
    return subprocess.run(["adb", *args], capture_output=True, text=True, check=check, timeout=240)


def shell(*args):
    return adb("shell", *args).stdout.strip()


def installed_apk(package):
    path = shell("pm", "path", package)
    require(re.fullmatch(r"package:/data/app/[A-Za-z0-9_./~+=-]+/base\.apk", path) is not None,
            f"Expected exactly one installed base APK for {package}")
    resolved = path.removeprefix("package:")
    require(".." not in PurePosixPath(resolved).parts, "Invalid installed base APK path")
    match = re.fullmatch(r"([a-f0-9]{64})\s+" + re.escape(resolved), shell("sha256sum", resolved))
    require(match is not None, f"Cannot measure actual installed bytes for {package}")
    return match[1]


def installed_identity(package_hash, test_hash, code):
    app, fixture = installed_apk(PACKAGE), installed_apk(TEST)
    require(app == package_hash and fixture == test_hash, "Installed app or test APK differs from the protected input")
    codes = set(re.findall(r"(?m)^\s+versionCode=(\d+)\b", shell("dumpsys", "package", PACKAGE)))
    require(codes == {str(code)}, "Unexpected installed application version")
    return {"app_sha256": app, "instrumentation_sha256": fixture, "version_code": code}


def verify_fixture_signature(tools, instrumentation):
    # Match fixture signing and the Build 99 gate. API 37 alone does not exercise APK v2.
    result = subprocess.run(
        [str(tools / "apksigner"), "verify", "--min-sdk-version", "24", "--verbose", "--print-certs",
         str(instrumentation)], capture_output=True, text=True)
    fingerprints = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([a-f0-9]{64})$", result.stdout, re.M)
    counts = re.findall(r"^Number of signers: (\d+)$", result.stdout, re.M)
    v2 = re.findall(r"^Verified using v2 scheme \(APK Signature Scheme v2\): (true|false)$", result.stdout, re.M)
    checks = {
        "apksigner exit status": (result.returncode == 0, str(result.returncode)),
        "signer count": (counts == ["1"], ", ".join(counts) or "missing"),
        "original certificate SHA-256": (fingerprints == [CERTIFICATE], ", ".join(fingerprints) or "missing"),
        "APK v2 signature": (v2 == ["true"], ", ".join(v2) or "missing"),
    }
    for name, (passed, observed) in checks.items():
        print(f"Fixture signature {name} = {'PASS' if passed else 'FAIL'} (observed {observed})", flush=True)
    failed = [name for name, (passed, _) in checks.items() if not passed]
    require(not failed, "Signed fixture verification failed for " + ", ".join(failed))


def validate_fixture(tools, compiled, instrumentation):
    badging = subprocess.check_output([str(tools / "aapt"), "dump", "badging", str(instrumentation)], text=True)
    manifest = subprocess.check_output(
        [str(tools / "aapt"), "dump", "xmltree", str(instrumentation), "AndroidManifest.xml"], text=True)
    require(re.search(r"^package: name='" + re.escape(TEST) + r"'", badging, re.M)
            and len(re.findall(r"(?m)^\s*E: instrumentation\b", manifest)) == 1
            and len(re.findall(r'A: android:targetPackage\([^)]*\)="' + re.escape(PACKAGE) + '"', manifest)) == 1
            and len(re.findall(r'A: android:name\([^)]*\)="androidx\.test\.runner\.AndroidJUnitRunner"', manifest)) == 1,
            "Signed fixture manifest does not target the reviewed production application")
    verify_fixture_signature(tools, instrumentation)
    verify_fixture_payload(compiled, instrumentation)


def verify_inputs(args, authority, source=SOURCE):
    require(is_sha(source) and commit_tree(args.source, source) == TREE
            and git(args.source, "rev-parse", "HEAD").decode().strip() == source
            and not git(args.source, "status", "--porcelain", "--untracked-files=no"),
            "Candidate source checkout differs from PR #117")
    candidate = args.candidate_apk
    baseline = verify_baseline_assets(args.baseline, args.tools)
    candidate_hash = inspect(candidate, args.tools, 100, "2.1.0")
    instrumentation_hash = digest(args.instrumentation_apk)
    compiled_hash = digest(args.compiled_fixture)
    require(is_sha(args.expected_candidate, 64) and args.expected_candidate == candidate_hash
            and is_sha(args.expected_instrumentation, 64) and args.expected_instrumentation == instrumentation_hash
            and is_sha(args.expected_compiled, 64) and args.expected_compiled == compiled_hash,
            "Rehearsal inputs differ from the digests bound to the authorized signer invocation")
    validate_fixture(args.tools, args.compiled_fixture, args.instrumentation_apk)
    subprocess.run([str(args.tools / "zipalign"), "-c", "-P", "16", "4", str(candidate)], check=True)
    subprocess.run(["python3", str(Path(__file__).with_name("verify_backup_exclusions.py")),
                    "--project", str(args.source), "--apk", str(candidate), "--aapt2", str(args.tools / "aapt2")],
                   check=True)
    authority["packaging"] = {"tor": verify_tor_package(candidate, args.source),
                              "ocr": verify_ocr(candidate, ("arm64-v8a", "x86_64"))}
    return baseline, candidate_hash, instrumentation_hash, compiled_hash


def run_phase(method, code, app_hash, fixture_hash, restarted=False):
    before = installed_identity(app_hash, fixture_hash, code)
    shell("input", "keyevent", "KEYCODE_WAKEUP")
    shell("wm", "dismiss-keyguard")
    name = f"{TEST_CLASS}#{method}"
    transcript = shell("am", "instrument", "-w", "-r", "-e", "restartCheck", str(restarted).lower(),
                       "-e", "baselineCode", "99", "-e", "candidateCode", "100", "-e", "class", name, RUNNER)
    passing_transcript(transcript, {name})
    return {"test": name, "before": before, "after": installed_identity(app_hash, fixture_hash, code),
            "transcript_sha256": hashlib.sha256(transcript.encode()).hexdigest()}


def check_context(env, receipt, *, production=False):
    stage, decision = ("production_signing", "production_inputs_verified") if production else (STAGE, "rehearsal_inputs_verified")
    require(env.get("GITHUB_ACTIONS") == "true" and env.get("RUNNER_ENVIRONMENT") == "github-hosted"
            and env.get("GITHUB_EVENT_NAME") == "push" and env.get("GITHUB_REPOSITORY") == REPOSITORY
            and env.get("GITHUB_REF") == REF and env.get("GITHUB_ACTOR_ID") == "16270479"
            and env.get("GITHUB_RUN_ATTEMPT") == "1" and env.get("PRODUCTION_UPGRADE") == "1"
            and env.get("GITHUB_RUN_ID") == str(receipt.get("run_id"))
            and env.get("GITHUB_SHA") == receipt.get("marker_commit") and receipt.get("stage") == stage
            and receipt.get("decision") == decision
            and receipt.get("signer_custody") == "existing_repository_signer"
            and receipt.get("evidence", {}).get("source") == SOURCE and receipt["evidence"].get("tree") == TREE,
            "Requires the protected Build 100 invocation and its same-run intake evidence")
    if production:
        require(env.get("GITHUB_WORKFLOW_REF") == f"{REPOSITORY}/.github/workflows/novaos-build100-publication.yml@{REF}"
                and is_sha(receipt.get("build_source")), "Expected the authorized Build 100 production workflow and merge")


def home_activity():
    output = shell("cmd", "package", "resolve-activity", "--brief", "--user", "0", "-a",
                   "android.intent.action.MAIN", "-c", "android.intent.category.HOME")
    home = output.splitlines()[-1]
    require(re.fullmatch(r"[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+", home), "Could not resolve current Home activity")
    return home


def run(args, intake):
    check_context(os.environ, intake, production=args.production)
    source = intake["build_source"] if args.production else SOURCE
    facts = {}
    baseline_hash, candidate_hash, fixture_hash, compiled_hash = verify_inputs(args, facts, source)
    require(baseline_hash == BASELINE_SHA256, "Unexpected Build 99 baseline")
    serial = adb("get-serialno").stdout.strip()
    require(re.fullmatch(r"emulator-[0-9]+", serial) is not None, "The selected device is not an emulator")
    os.environ["ANDROID_SERIAL"] = serial
    require(shell("getprop", "ro.kernel.qemu") == "1" and shell("getprop", "ro.build.version.sdk") == "37"
            and shell("getenforce") == "Enforcing", "Expected a disposable API 37 emulator with SELinux enforcing")
    packages = shell("pm", "list", "packages").splitlines()
    require({f"package:{PACKAGE}", f"package:{TEST}"}.isdisjoint(packages),
            "The disposable emulator already contains product or fixture data")
    adb("install", str(args.baseline / APK))
    adb("install", str(args.instrumentation_apk))
    shell("svc", "power", "stayon", "true")
    phases = {"seed": run_phase("seed", 99, baseline_hash, fixture_hash)}
    home = home_activity()
    require(not home.startswith(PACKAGE + "/"), "Expected an independent baseline Home activity")
    shell("cmd", "package", "set-home-activity", "--user", "0", HOME)
    phases["default_before"] = run_phase("verifySelectedDefaultHome", 99, baseline_hash, fixture_hash)
    rehearsal(args.candidate_apk, args.scratch, source, 100)
    update = json.loads((args.scratch / "in-app-update.json").read_bytes())
    expected = {"baseline_code": 99, "candidate_code": 100, "installed_code": 100, "result": "PASS",
                "source": source, "apk_sha256": candidate_hash, "transport": "controlled-loopback",
                "baseline_application": "authentic-unmodified", "discovery": "PASS",
                "download_and_verification": "PASS", "android_installer": "confirmed"}
    require(all(update.get(key) == value for key, value in expected.items()),
            "In-app updater receipt does not bind the actual signed upgrade")
    phases["default_upgrade"] = run_phase("verifySelectedDefaultHome", 100, candidate_hash, fixture_hash)
    shell("am", "force-stop", PACKAGE)
    phases["default_restart"] = run_phase("verifySelectedDefaultHome", 100, candidate_hash, fixture_hash, True)
    shell("cmd", "package", "set-home-activity", "--user", "0", home)
    require(home_activity() == home, "Failed to restore baseline Home")
    phases["verify"] = run_phase("verify", 100, candidate_hash, fixture_hash)
    shell("am", "force-stop", PACKAGE)
    phases["after_restart"] = run_phase("verify", 100, candidate_hash, fixture_hash, True)
    require(home_activity() == home, "Restored Home changed after candidate restart")
    refused = adb("install", "--no-streaming", "-r", str(args.baseline / APK), check=False)
    require(refused.returncode != 0 and "INSTALL_FAILED_VERSION_DOWNGRADE" in refused.stdout + refused.stderr,
            "Android did not reject downgrade to the authenticated Build 99 APK")
    facts.update(stage=intake["stage"], result="PASS", source=source, tree=TREE, certificate_sha256=CERTIFICATE,
                 run_id=intake["run_id"], marker_commit=intake["marker_commit"],
                 marker_sha256=intake["marker_sha256"], controls_commit=intake["controls_commit"],
                 controls_tree=intake["controls_tree"], audit=intake["audit"],
                 verification_artifacts=intake["evidence"]["artifacts"],
                 baseline_sha256=baseline_hash, candidate_sha256=candidate_hash,
                 instrumentation_sha256=fixture_hash, compiled_fixture_sha256=compiled_hash,
                 phases=phases, updater=update,
                 after_downgrade=installed_identity(candidate_hash, fixture_hash, 100))
    if args.production:
        facts["rehearsal"] = intake["rehearsal"]
    return facts


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for field in ("source", "tools", "baseline", "candidate-apk", "compiled-fixture", "instrumentation-apk",
                  "intake", "scratch", "receipt"):
        parser.add_argument("--" + field, type=Path, required=True)
    parser.add_argument("--expected-candidate", required=True)
    parser.add_argument("--expected-instrumentation", required=True)
    parser.add_argument("--expected-compiled", required=True)
    parser.add_argument("--production", action="store_true")
    args = parser.parse_args()
    try:
        require(not args.scratch.exists() and not args.receipt.exists(),
                "Use fresh rehearsal paths to avoid reusing stale evidence")
        receipt = run(args, json.loads(args.intake.read_bytes()))
        write_receipt(args.receipt, receipt)
    except (BadZipFile, IndexError, KeyError, OSError, subprocess.SubprocessError, ValueError) as error:
        parser.exit(1, f"Build 100 populated rehearsal failed: {error}\n")


if __name__ == "__main__":
    main()
