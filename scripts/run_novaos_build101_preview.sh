#!/usr/bin/env bash
# Deliver compositor screenshots only from the focused fictional Android fixtures.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- ]]
[[ "${RUNNER_ENVIRONMENT:-}" == github-hosted && "${GITHUB_REF:-}" == refs/heads/review/novaos-build101-preview ]]
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" ]]
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
out=app/build/build101-preview
mkdir -p "$out"
bash scripts/verify_android17_device.sh "$out"
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put secure immersive_mode_confirmations confirmed
app=uk.co.traynor.privategallery.hiddenprototype
test_class=uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest
./gradlew connectedDebugAndroidTest \
    "-Pandroid.testInstrumentationRunnerArguments.class=$test_class" \
    -Pandroid.testInstrumentationRunnerArguments.novaosBuild101Preview=true \
    "-Pandroid.testInstrumentationRunnerArguments.additionalTestOutputDir=/sdcard/Android/media/$app/additional_test_output" \
    -Pandroid.enableAdditionalTestOutput=true -Pkotlin.incremental=false --no-daemon --console=plain
python3 - "$out" "$test_class" <<'PY'
from hashlib import sha256
import json
from pathlib import Path
import shutil
from struct import unpack
import subprocess
import sys
from xml.etree import ElementTree as ET

out = Path(sys.argv[1])
test_class = sys.argv[2]
reports = list(Path("app/build/outputs/androidTest-results/connected/debug").rglob("TEST-*.xml"))
methods = {"launcherOpensSecureLocalConversationsAndWithholdsHeldText", "rendersFictionalThreadsOnCoverAndInnerDisplays"}
cases = [case for report in reports for case in ET.parse(report).iter("testcase")]
if (len(cases) != len(methods) or {case.attrib["name"] for case in cases} != methods
        or any(case.attrib["classname"] != test_class or any(case.find(tag) is not None
               for tag in ("failure", "error", "skipped")) for case in cases)):
    raise SystemExit("The complete focused Android preview did not pass.")
for index, report in enumerate(reports, start=1):
    shutil.copyfile(report, out / f"android-{index}.xml")
screenshots = {}
additional = Path("app/build/outputs/connected_android_test_additional_output")
for name in ("cover-conversations", "cover-thread", "cover-hidden", "cover-revealed", "inner-dark"):
    filename = f"{name}.png"
    paths = list(additional.rglob(filename))
    if len(paths) != 1:
        raise SystemExit(f"Expected one Android capture for {filename}, found {len(paths)}.")
    raw = paths[0].read_bytes()
    width, height = unpack(">II", raw[16:24])
    if (not raw.startswith(b"\x89PNG\r\n\x1a\n") or height != 880
            or width != (790 if name.startswith("inner") else 398) or len(raw) < 8192):
        raise SystemExit(f"Wrong viewport or incomplete capture for {filename}: {width}x{height}, {len(raw)} bytes.")
    (out / filename).write_bytes(raw)
    screenshots[filename] = sha256(raw).hexdigest()
if len(set(screenshots.values())) != len(screenshots):
    raise SystemExit("The preview repeated an Android capture.")
source, tree = subprocess.check_output(["git", "rev-parse", "HEAD", "HEAD^{tree}"], text=True).splitlines()
receipt = {"schema": 1, "source": source, "tree": tree, "result": "PASS", "screenshots": screenshots}
(out / "receipt.json").write_text(json.dumps(receipt, indent=2) + "\n")
PY
