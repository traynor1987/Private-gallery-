"""Reproduce a failed synthetic upgrade verification without the production key."""

from pathlib import Path
import os
import re
import secrets
import subprocess
import sys

from novaos_build100_baseline import digest_file
from novaos_build100_intake import require
from novaos_build100_whats_up import passing_transcript
from novaos_build105_rehearsal_inputs import trusted_worktree, unsigned_apk, unsigned_gradle
from novaos_build105_rehearsal_receipt import BASELINE_CODE, BASELINE_SHA256, CODE, PHASES
from novaos_build105_rehearsal_runtime import (
    HOME, PACKAGE, RUNNER, adb, check_fixture_manifest, check_original_signature,
    disposable_device, home_activity, installed_identity, shell,
)
from prepare_novaos_build105_rehearsal_fixture import (
    BASELINE, BASELINE_TREE, CANDIDATE, CANDIDATE_TREE, fixture_sources,
)

ROOT = Path(os.environ["RUNNER_TEMP"]).resolve() / "novaos105-restored-home-diagnostic"
TOOLS = Path(os.environ["ANDROID_HOME"]).resolve() / "build-tools/36.0.0"
BASE = ROOT / "baseline.apk"
APP = ROOT / "candidate.apk"
TEST = ROOT / "instrumentation.apk"


def prepare():
    repo = Path.cwd()
    ROOT.mkdir(mode=0o700)
    source = ROOT / "source"
    baseline = ROOT / "baseline-source"
    for directory, commit, tree in ((source, CANDIDATE, CANDIDATE_TREE),
                                     (baseline, BASELINE, BASELINE_TREE)):
        subprocess.run(["git", "worktree", "add", "--detach", directory, commit], check=True)
        trusted_worktree(directory, commit, tree)

    published = ROOT / "published.apk"
    subprocess.run(["curl", "-fsSL", "--proto", "=https", "--proto-redir", "=https", "--output", published,
                    "https://github.com/traynor1987/Private-gallery-/releases/download/v2.3.0/private-gallery-release.apk"],
                   check=True, timeout=240)
    require(digest_file(published) == BASELINE_SHA256, "Wrong public Build 104 APK")
    check_original_signature(TOOLS, published)

    for relative, data in fixture_sources(repo).items():
        target = baseline / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)
    init = ROOT.parent / "novaos100-compose-seed.gradle"
    gradle = source / "app/build.gradle.kts"
    original = gradle.read_bytes()
    gradle.write_bytes(unsigned_gradle(original))
    try:
        for directory, task in ((baseline, "assembleDebugAndroidTest"), (source, "assembleRelease")):
            subprocess.run(["bash", ".github/scripts/retry_gradle_plugin_resolution.sh", "--init-script", init],
                           cwd=directory, check=True, timeout=1200)
            subprocess.run(["./gradlew", "--init-script", init, task, "--no-daemon", "--console=plain"],
                           cwd=directory, check=True, timeout=3600)
    finally:
        gradle.write_bytes(original)

    release = source / "app/build/outputs/apk/release/app-release-unsigned.apk"
    fixture = baseline / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
    unsigned_apk(release, TOOLS)
    check_fixture_manifest(TOOLS, fixture)
    key = ROOT / "disposable.jks"
    env = {**os.environ, "NOVA105_DIAGNOSTIC_PASSWORD": secrets.token_urlsafe(30)}
    try:
        subprocess.run(["keytool", "-genkeypair", "-storetype", "JKS", "-keystore", key, "-alias", "disposable",
                        "-storepass:env", "NOVA105_DIAGNOSTIC_PASSWORD", "-keypass:env", "NOVA105_DIAGNOSTIC_PASSWORD",
                        "-keyalg", "RSA", "-keysize", "2048", "-validity", "1", "-dname", "CN=NovaOS disposable diagnostic"],
                       env=env, check=True, timeout=120)
        for unsigned, signed in ((published, BASE), (release, APP), (fixture, TEST)):
            subprocess.run([TOOLS / "apksigner", "sign", "--ks", key, "--ks-key-alias", "disposable",
                            "--ks-pass", "env:NOVA105_DIAGNOSTIC_PASSWORD", "--key-pass", "env:NOVA105_DIAGNOSTIC_PASSWORD",
                            "--min-sdk-version", "24", "--v1-signing-enabled", "false", "--v2-signing-enabled", "true",
                            "--v3-signing-enabled", "true", "--v4-signing-enabled", "false", "--out", signed, unsigned],
                           env=env, check=True, timeout=240)
    finally:
        key.unlink(missing_ok=True)


def exercise():
    require(not (ROOT / "disposable.jks").exists(), "Disposable signing key retained")
    base, app, fixture = (digest_file(path) for path in (BASE, APP, TEST))

    def phase(label, app_hash):
        method, code = PHASES[label]
        installed_identity(app_hash, fixture, code)
        shell("input", "keyevent", "KEYCODE_WAKEUP")
        shell("wm", "dismiss-keyguard")
        name = f"{PACKAGE}.upgrade.UpgradeFixtureTest#{method}"
        log = shell("am", "instrument", "-w", "-r", "-e", "restartCheck",
                    str(label in ("default_restart", "after_restart")).lower(),
                    "-e", "baselineCode", str(BASELINE_CODE), "-e", "candidateCode", str(CODE),
                    "-e", "class", name, RUNNER)
        try:
            passing_transcript(log, {name})
        except ValueError:
            stack = re.search(r"^INSTRUMENTATION_STATUS: stack=(.*(?:\n(?!INSTRUMENTATION_).*)*)", log, re.M)
            status = re.findall(r"^INSTRUMENTATION_STATUS_CODE: (-?[0-9]+)$", log, re.M)
            print(f"Diagnostic failure in {label}, Android status codes {status}", flush=True)
            if stack:
                print("\n".join(stack.group(1).splitlines()[:40]), flush=True)
            raise
        installed_identity(app_hash, fixture, code)
        print(f"Diagnostic phase passed: {label}", flush=True)

    with disposable_device() as home:
        adb("install", BASE)
        adb("install", TEST)
        shell("svc", "power", "stayon", "true")
        phase("seed", base)
        shell("cmd", "package", "set-home-activity", "--user", "0", HOME)
        phase("default_before", base)
        # The protected run already reached the installed Build 105 phase. This
        # temporary-key diagnostic isolates the later assertion with direct install.
        adb("install", "-r", APP)
        phase("default_upgrade", app)
        shell("am", "force-stop", PACKAGE)
        phase("default_restart", app)
        shell("cmd", "package", "set-home-activity", "--user", "0", home)
        require(home_activity() == home, "Diagnostic could not restore the original Home")
        phase("verify", app)
        shell("am", "force-stop", PACKAGE)
        phase("after_restart", app)
    print("Disposable diagnostic complete. No protected rehearsal receipt was issued.")


if __name__ == "__main__":
    require(os.environ.get("GITHUB_REF") == "refs/heads/review/novaos-build105-restored-home-diagnostic"
            and os.environ.get("RUNNER_ENVIRONMENT") == "github-hosted",
            "Diagnostic must run in its credential-free hosted workflow")
    mode = sys.argv[1]
    require(mode in {"prepare", "exercise"}, "Unrecognized diagnostic mode")
    {"prepare": prepare, "exercise": exercise}[mode]()
