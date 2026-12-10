"""Prepare an exact Build 100 ABI fixture and witness a signed Build 101 upgrade."""

import argparse
from hashlib import sha256
import json
import os
from pathlib import Path, PurePosixPath
import re
import subprocess

from novaos_build97_gate import FIXTURE, FIXTURE_DIGEST
from novaos_build99_rehearsal import fixture_replacements, verify_tor_package
from novaos_build100_baseline import APK, digest_file
from novaos_build100_intake import commit_tree, git, require
from novaos_build100_whats_up import passing_transcript
from novaos_build101_receipts import PHASES, parse, verify_upgrade
from novaos_build101_release_assets import BASELINE_CODE, BASELINE_SHA256, BASELINE_SOURCE, CODE, VERSION, verify_assets
from novaos_release_dispatch import BRANCH, OWNER_ID, REPOSITORY, WORKFLOW
from rehearse_in_app_update85 import CERTIFICATE, PACKAGE, rehearsal
from verify_code80_apk_identity import inspect
from verify_compiled_upgrade1711 import transform
from verify_evidence179_distribution import verify as verify_ocr
from verify_signed_upgrade1711 import verify as verify_fixture_payload

TEST = PACKAGE + ".test"
RUNNER = TEST + "/androidx.test.runner.AndroidJUnitRunner"
HOME = PACKAGE + "/.launcher.NovaLauncherActivity"
BUILD_PATH = "app/build.gradle.kts"
FIXTURE_PATH = f"app/src/androidTest/java/{PACKAGE.replace('.', '/')}/upgrade/UpgradeFixtureTest.kt"
REPLACEMENTS = (
    (b"Build 97 to versionCode 99", b"Build 100 to versionCode 101", 1),
    (b"baselineCode == 97 && candidateCode == 99", b"baselineCode == 100 && candidateCode == 101", 1),
    (b"Build97", b"Build100", 3),
    (b"v2.0.0/", b"v2.1.1/", 1),
    (b"assertEquals(99L,available", b"assertEquals(101L,available", 1),
    (b'assertEquals("2.0.0",available', b'assertEquals("2.1.1",available', 1),
    (b"original=97 candidate=99", b"original=100 candidate=101", 1),
)


def fixture_sources(repo):
    fixture = git(repo, "show", f"{BASELINE_SOURCE}:{FIXTURE}")
    require(sha256(fixture).hexdigest() == FIXTURE_DIGEST, "Archived original-key instrumentation source differs")
    build = git(repo, "show", f"{BASELINE_SOURCE}:{BUILD_PATH}")
    for old, new, count in (*fixture_replacements(), *REPLACEMENTS):
        require(fixture.count(old) == count, f"Reviewed fixture anchor differs: {old!r}")
        fixture = fixture.replace(old, new)
    return dict(zip((FIXTURE_PATH, BUILD_PATH), transform(fixture, build), strict=True))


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


def check_fixture_signature(tools, compiled, signed):
    result = command(tools / "apksigner", "verify", "--min-sdk-version", "24", "--verbose", "--print-certs", signed)
    require(re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([a-f0-9]{64})$", result, re.M) == [CERTIFICATE]
            and re.findall(r"^Number of signers: (\d+)$", result, re.M) == ["1"]
            and "Verified using v2 scheme (APK Signature Scheme v2): true" in result.splitlines(),
            "Fixture was not signed with the single original production certificate")
    verify_fixture_payload(compiled, signed)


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
    require(env.get("GITHUB_ACTIONS") == "true" and env.get("RUNNER_ENVIRONMENT") == "github-hosted"
            and env.get("GITHUB_REPOSITORY") == REPOSITORY and env.get("GITHUB_EVENT_NAME") == "push"
            and env.get("GITHUB_REF") == f"refs/heads/{BRANCH}" and env.get("GITHUB_RUN_ATTEMPT") == "1"
            and env.get("PRODUCTION_UPGRADE") == "1" and env.get("GITHUB_ACTOR_ID") == str(OWNER_ID)
            and env.get("GITHUB_RUN_ID") == str(authority["run_id"]) and env.get("GITHUB_SHA") == authority["owner_commit"]
            and env.get("GITHUB_WORKFLOW_REF") == f"{REPOSITORY}/{WORKFLOW}@refs/heads/{BRANCH}",
            "Expected the authenticated hosted Build 101 release job")


def run(root, tools):
    authority = parse((root / "intake.json").read_bytes())
    hosted_context(os.environ, authority)
    candidate, instrumentation = root / "candidate.apk", root / "instrumentation.apk"
    compiled = root / "transfer" / "compiled-instrumentation.apk"
    source = authority["build_source"]
    require(git(root / "source", "rev-parse", "HEAD").decode().strip() == source
            and commit_tree(root / "source", source) == authority["tree"]
            and not git(root / "source", "status", "--porcelain", "--untracked-files=no"), "Signed source checkout differs")
    baseline = verify_assets(root / "baseline", tools, BASELINE_SHA256, baseline=True)
    apk_hash = inspect(candidate, tools, CODE, VERSION)
    fixture_hash, compiled_hash = digest_file(instrumentation), digest_file(compiled)
    signing_inputs = parse((root / "signed-inputs.json").read_bytes())
    require(signing_inputs == {"unsigned_apk_sha256": digest_file(root / "transfer" / "app-unsigned.apk"),
                              "compiled_fixture_sha256": compiled_hash, "signed_apk_sha256": apk_hash,
                              "signed_fixture_sha256": fixture_hash}, "Signed APKs changed before populated upgrade")
    command(tools / "zipalign", "-c", "-P", "16", "4", candidate)
    check_fixture_manifest(tools, instrumentation)
    check_fixture_signature(tools, compiled, instrumentation)
    command("python3", Path(__file__).with_name("verify_backup_exclusions.py"), "--project", root / "source",
            "--apk", candidate, "--aapt2", tools / "aapt2")
    verify_tor_package(candidate, root / "source")
    verify_ocr(candidate, ("arm64-v8a", "x86_64"))
    serial = adb("get-serialno")
    require(re.fullmatch(r"emulator-[0-9]+", serial) is not None, "Selected device is not a disposable emulator")
    os.environ["ANDROID_SERIAL"] = serial
    require(shell("getprop", "ro.kernel.qemu") == "1" and shell("getprop", "ro.build.version.sdk") == "37"
            and shell("getenforce") == "Enforcing", "Expected an enforcing API 37 emulator")
    require({f"package:{PACKAGE}", f"package:{TEST}"}.isdisjoint(shell("pm", "list", "packages").splitlines()),
            "Disposable emulator already holds product data or instrumentation")
    adb("install", root / "baseline" / APK)
    adb("install", instrumentation)
    shell("svc", "power", "stayon", "true")
    phases = {"seed": phase("seed", baseline, fixture_hash)}
    home = home_activity()
    require(not home.startswith(PACKAGE + "/"), "Expected independent original Home activity")
    shell("cmd", "package", "set-home-activity", "--user", "0", HOME)
    phases["default_before"] = phase("default_before", baseline, fixture_hash)
    rehearsal(candidate, root / "upgrade-scratch", source, CODE)
    update = parse((root / "upgrade-scratch" / "in-app-update.json").read_bytes())
    phases["default_upgrade"] = phase("default_upgrade", apk_hash, fixture_hash)
    shell("am", "force-stop", PACKAGE)
    phases["default_restart"] = phase("default_restart", apk_hash, fixture_hash)
    shell("cmd", "package", "set-home-activity", "--user", "0", home)
    require(home_activity() == home, "Previous Home activity was not restored")
    phases["verify"] = phase("verify", apk_hash, fixture_hash)
    shell("am", "force-stop", PACKAGE)
    phases["after_restart"] = phase("after_restart", apk_hash, fixture_hash)
    require(home_activity() == home, "Restored Home changed after candidate restart")
    attempt = subprocess.run(["adb", "install", "--no-streaming", "-r", root / "baseline" / APK],
                             capture_output=True, text=True, timeout=240)
    refused = "INSTALL_FAILED_VERSION_DOWNGRADE"
    require(attempt.returncode != 0 and refused in attempt.stdout + attempt.stderr,
            "Android did not reject the authentic Build 100 downgrade")
    fields = ("stage", "tree", "controls", "controls_tree", "run_id", "owner_id", "intent_sha256", "audit",
              "security_evidence_sha256", "technical_audit_sha256", "owner_commit", "owner_tree", "rehearsal")
    receipt = {**{key: authority[key] for key in fields}, "schema": 1, "result": "PASS", "source": source,
               "certificate_sha256": CERTIFICATE, "baseline_sha256": baseline, "candidate_sha256": apk_hash,
               "instrumentation_sha256": fixture_hash, "compiled_fixture_sha256": compiled_hash,
               "packaging": {"tor": True, "ocr": True, "backup_exclusions": True}, "phases": phases, "updater": update,
               "downgrade": refused, "after_downgrade": installed_identity(apk_hash, fixture_hash, CODE),
               "signing_inputs": signing_inputs}
    verify_upgrade(receipt, authority, run_id=authority["run_id"], source=source, stage=authority["stage"])
    with (root / "receipt.json").open("x") as stream:
        json.dump(receipt, stream, sort_keys=True)
        stream.write("\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="mode", required=True)
    fixture = sub.add_parser("fixture")
    fixture.add_argument("repository", type=Path)
    fixture.add_argument("output", type=Path)
    for mode in ("baseline", "manifest", "run"):
        command_parser = sub.add_parser(mode)
        command_parser.add_argument("path", type=Path)
        command_parser.add_argument("tools", type=Path)
    args = parser.parse_args()
    if args.mode == "fixture":
        for name, content in fixture_sources(args.repository).items():
            path = args.output / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(content)
    elif args.mode == "baseline":
        verify_assets(args.path, args.tools, BASELINE_SHA256, baseline=True)
    elif args.mode == "manifest":
        check_fixture_manifest(args.tools, args.path)
    else:
        run(args.path, args.tools)


if __name__ == "__main__":
    main()
