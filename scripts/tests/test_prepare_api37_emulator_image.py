"""Exercise the actual API 37 setup command with a synthetic SDK Manager."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parents[2] / ".github/scripts/prepare_api37_emulator_image.sh"
PACKAGE = "system-images;android-37.0;google_apis;x86_64"
R08_PROPERTIES = """Pkg.Desc=System Image x86_64 with Google APIs.
Pkg.Revision=7
Pkg.Dependencies=emulator#37.2.11
AndroidVersion.ApiLevel=37.0
AndroidVersion.ExtensionLevel=22
AndroidVersion.IsBaseSdk=true
SystemImage.Abi=x86_64
SystemImage.TagId=google_apis
SystemImage.TagDisplay=Google APIs
SystemImage.GpuSupport=true
Addon.VendorId=google
Addon.VendorDisplay=Google Inc.

"""
SDKMANAGER = """#!/usr/bin/env bash
set -eu
[[ "$#" == 2 && "$1" == --install && "$2" == "$MOCK_PACKAGE" ]]
printf '%s\\n' "$2" >> "$MOCK_CALLS"
image="$ANDROID_HOME/system-images/android-37.0/google_apis/x86_64"
mkdir -p "$image"
printf '%s' "$MOCK_PROPERTIES" > "$image/source.properties"
if [[ "$MOCK_XML" != absent ]]; then
    printf '%s' "$MOCK_XML" > "$image/package.xml"
fi
if [[ "$MOCK_IMAGE" != absent ]]; then
    printf '%s' "$MOCK_IMAGE" > "$image/system.img"
fi
exit "$MOCK_STATUS"
"""


def metadata(revision="<major>8</major>", package=PACKAGE):
    return (
        '<repo:repository xmlns:repo="http://schemas.android.com/repository/android/generic/01">'
        f'<localPackage path="{package}"><revision>{revision}</revision></localPackage>'
        "</repo:repository>"
    )


class PrepareApi37EmulatorImage(unittest.TestCase):
    def run_setup(self, *args, xml=None, image="synthetic", status=0):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            sdk = root / "sdk"
            manager = sdk / "cmdline-tools/latest/bin/sdkmanager"
            manager.parent.mkdir(parents=True)
            manager.write_text(SDKMANAGER)
            manager.chmod(0o755)
            wrappers = root / "bin"
            wrappers.mkdir()
            sleep = wrappers / "sleep"
            sleep.write_text("#!/bin/sh\nprintf '%s\\n' \"$1\" >> \"$MOCK_DELAYS\"\n")
            sleep.chmod(0o755)
            calls = root / "calls"
            delays = root / "delays"
            env = dict(
                os.environ, PATH=f"{wrappers}:{os.environ['PATH']}", ANDROID_HOME=str(sdk),
                MOCK_PACKAGE=PACKAGE, MOCK_XML=metadata() if xml is None else xml,
                MOCK_PROPERTIES=R08_PROPERTIES, MOCK_IMAGE=image, MOCK_STATUS=str(status),
                MOCK_CALLS=str(calls), MOCK_DELAYS=str(delays),
            )
            result = subprocess.run(
                ["bash", str(SCRIPT), *args], env=env, text=True, capture_output=True, timeout=12,
            )
            installed = (sdk / "system-images/android-37.0/google_apis/x86_64").exists()
            return result, calls.read_text().splitlines(), delays.read_text().splitlines() if delays.exists() else [], installed

    def test_r08_package_with_the_official_stale_zip_property_passes(self):
        for xml in (metadata(), metadata("<major>8</major><minor>0</minor><micro>0</micro>")):
            with self.subTest(xml=xml):
                result, calls, delays, installed = self.run_setup("--bounded", xml=xml)
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual((calls, delays, installed), ([PACKAGE], [], True))

    def test_wrong_revision_or_package_is_rejected_and_cleaned(self):
        for xml in (
            metadata("<major>7</major>"), metadata("<major>9</major>"),
            metadata("<major>8</major><minor>1</minor>"),
            metadata("<major>8</major><major>8</major>"),
            metadata("<major>8</major><preview>1</preview>"),
            metadata(package=PACKAGE.replace("google_apis", "default")),
            "<invalid>", "absent",
        ):
            with self.subTest(xml=xml):
                result, calls, delays, installed = self.run_setup("--bounded", xml=xml)
                self.assertEqual(result.returncode, 1)
                self.assertEqual((calls, delays, installed), ([PACKAGE] * 3, ["15", "30"], False))
                self.assertIn("readiness validation failed", result.stderr)

    def test_empty_or_missing_image_is_rejected(self):
        for image in ("", "absent"):
            with self.subTest(image=image):
                result, calls, delays, installed = self.run_setup("--bounded", image=image)
                self.assertEqual((result.returncode, calls, delays, installed),
                                 (1, [PACKAGE] * 3, ["15", "30"], False))
                self.assertIn("nonempty API 37 system image", result.stderr)

    def test_sdkmanager_failure_is_preserved_even_with_complete_metadata(self):
        for status in (17, 124):
            with self.subTest(status=status):
                result, calls, delays, installed = self.run_setup("--bounded", status=status)
                self.assertEqual((result.returncode, calls, delays, installed),
                                 (status, [PACKAGE] * 3, ["15", "30"], False))
                self.assertIn(f"sdkmanager install failed (attempt 3, exit {status})", result.stderr)

    def test_legacy_unbounded_caller_retains_its_previous_behavior(self):
        result, calls, delays, installed = self.run_setup(xml=metadata("<major>7</major>"), image="absent")
        self.assertEqual((result.returncode, calls, delays, installed), (0, [PACKAGE], [], True))


if __name__ == "__main__":
    unittest.main()
