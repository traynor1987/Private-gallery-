"""Exercise the actual Build 100 SDK setup entry point with a disposable SDK tree."""
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SETUP = Path(__file__).resolve().parents[2] / ".github/scripts/prepare_build100_api37_sdk.sh"
BOOTSTRAP = ["cmdline-tools;22.0"]
TOOLCHAIN = ["platforms;android-37.1", "build-tools;36.0.0", "emulator"]
MANAGER = """#!/usr/bin/env python3
import json, os, sys
from pathlib import Path

sdk = Path(os.environ["ANDROID_HOME"])
mode = os.environ["FIXTURE"]
calls = Path(os.environ["CALLS"])
if mode == "legacy_toolchain_retry":
    args = sys.argv[2:] if sys.argv[1] == "--install" else sys.argv[1:]
else:
    assert sys.argv[1:3] == ["--install", "--channel=0"]
    args = sys.argv[3:]
stage = "bootstrap" if args == ["cmdline-tools;22.0"] else "toolchain"
assert args == (["cmdline-tools;22.0"] if stage == "bootstrap" else
                ["platforms;android-37.1", "build-tools;36.0.0", "emulator"])
previous = [json.loads(line) for line in calls.read_text().splitlines()] if calls.exists() else []
with calls.open("a") as log:
    log.write(json.dumps([stage, args]) + "\\n")
count = sum(row[0] == stage for row in previous) + 1
for name in (".temp", "temp"):
    assert not (sdk / name / "partial.zip").exists()
if ((mode in (stage + "_retry", "legacy_" + stage + "_retry") and count == 1) or
    (mode in ("toolchain_abort", "toolchain_timeout") and stage == "toolchain")):
    for name in (".temp", "temp"):
        (sdk / name).mkdir(exist_ok=True)
        (sdk / name / "partial.zip").write_text("synthetic damaged download")
    print("Error reading Zip content from a SeekableByteChannel.", file=sys.stderr)
    sys.exit(124 if mode == "toolchain_timeout" else 17)

def write(name, mode=0o644, value="synthetic"):
    out = sdk / name
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(value)
    out.chmod(mode)
if stage == "bootstrap":
    script = Path(sys.argv[0]).read_text()
    write("cmdline-tools/22.0/bin/sdkmanager", 0o755, script)
    write("cmdline-tools/22.0/package.xml")
else:
    assert Path(sys.argv[0]).resolve() == sdk / "cmdline-tools/22.0/bin/sdkmanager"
    for item in ("platforms/android-37.1", "build-tools/36.0.0", "emulator"):
        write(item+"/package.xml")
    write("platforms/android-37.1/android.jar")
    write("build-tools/36.0.0/aapt2", 0o755)
    if mode != "toolchain_missing":
        write("emulator/emulator", 0o755)
"""


class PrepareBuild100Api37Sdk(unittest.TestCase):
    def run_setup(self, mode, *, hosted=True, latest_symlink=False):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            sdk = root / "sdk"
            runner = root / "runner"
            runner.mkdir()
            latest = sdk / "cmdline-tools/latest"
            pinned = sdk / "cmdline-tools/22.0"
            manager = (pinned if latest_symlink else latest) / "bin/sdkmanager"
            manager.parent.mkdir(parents=True)
            manager.write_text(MANAGER)
            manager.chmod(0o755)
            if latest_symlink:
                latest.symlink_to(pinned)
            sentinel = sdk / "installed-sentinel"
            sentinel.write_text("retain")
            bin_dir = root / "bin"
            bin_dir.mkdir()
            sleep = bin_dir / "sleep"
            sleep.write_text("#!/bin/sh\nprintf '%s\\n' \"$1\" >> \"$DELAYS\"\n")
            sleep.chmod(0o755)
            env = dict(os.environ, ANDROID_HOME=str(sdk), RUNNER_TEMP=str(runner),
                       GITHUB_ACTIONS="true", RUNNER_ENVIRONMENT="github-hosted" if hosted else "self-hosted",
                       PATH=f"{bin_dir}:{os.environ['PATH']}", FIXTURE=mode,
                       CALLS=str(root/"calls"), DELAYS=str(root/"delays"))
            result = subprocess.run(["bash", str(SETUP)], env=env, capture_output=True, text=True, timeout=12)
            calls = [json.loads(line)[1] for line in (root/"calls").read_text().splitlines()] if (root/"calls").exists() else []
            delays = (root/"delays").read_text().splitlines() if (root/"delays").exists() else []
            self.assertEqual(sentinel.read_text(), "retain")
            if hosted and mode not in ("toolchain_abort", "toolchain_timeout"):
                self.assertTrue(latest.is_symlink())
                self.assertEqual(latest.resolve(), pinned)
            if latest_symlink:
                self.assertFalse(any(runner.iterdir()))
            return result, calls, delays

    def test_toolchain_zip_failure_retries_without_reinstalling_bootstrap(self):
        result, calls, delays = self.run_setup("toolchain_retry")
        self.assertEqual((result.returncode, calls, delays), (0, [BOOTSTRAP, TOOLCHAIN, TOOLCHAIN], ["15"]))
        self.assertIn("SeekableByteChannel", result.stderr)

    def test_bootstrap_failure_retries_once_and_retains_pinned_toolchain(self):
        result, calls, delays = self.run_setup("bootstrap_retry")
        self.assertEqual((result.returncode, calls, delays), (0, [BOOTSTRAP, BOOTSTRAP, TOOLCHAIN], ["15"]))

    def test_final_failure_and_timeout_exit_status_are_preserved(self):
        for mode, code in (("toolchain_abort", 17), ("toolchain_timeout", 124)):
            with self.subTest(mode=mode):
                result, calls, delays = self.run_setup(mode)
                self.assertEqual((result.returncode, calls, delays), (code, [BOOTSTRAP]+[TOOLCHAIN]*3, ["15", "30"]))

    def test_missing_executable_blocks_successful_installer(self):
        result, calls, delays = self.run_setup("toolchain_missing")
        self.assertEqual((result.returncode, calls, delays), (1, [BOOTSTRAP, TOOLCHAIN], []))

    def test_already_pinned_latest_does_not_relocate(self):
        result, calls, delays = self.run_setup("normal", latest_symlink=True)
        self.assertEqual((result.returncode, calls, delays), (0, [BOOTSTRAP, TOOLCHAIN], []))

    def test_non_hosted_context_refuses_before_install(self):
        result, calls, delays = self.run_setup("normal", hosted=False)
        self.assertEqual((result.returncode, calls, delays), (1, [], []))


if __name__ == "__main__":
    unittest.main()
