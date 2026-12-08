#!/usr/bin/env bash
set -euo pipefail
out=app/build/fold-probe
app=app/build/outputs/apk/debug/app-debug.apk
test=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
package=$(python3 scripts/debug_apk_identity1762.py "$app")
[[ "$package" == uk.co.traynor.privategallery.hiddenprototype ]]
export ANDROID_SERIAL=emulator-5560
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
[[ "$(adb shell getenforce | tr -d '\r')" == Enforcing ]]
[[ "$(adb emu avd name | tr -d '\r' | head -n1)" == novaos-whats-up-intelligence ]]
bash scripts/verify_android17_device.sh "$out"
apps=$(adb shell pm list packages | tr -d '\r')
if grep -Eq '^package:uk\.co\.traynor\.privategallery(\.|$)' <<< "$apps"; then
    echo "Expected a fresh disposable app sandbox"
    exit 1
fi
sha256sum "$app" "$test" > "$out/debug-inputs.sha256"
adb shell wm dismiss-keyguard
for apk in "$app" "$test"; do
    result=$(adb install --no-streaming "$apk" | tr -d '\r')
    [[ "$result" == Success ]]
done
for item in "$package" "$package.test"; do
    path=$(adb shell pm path "$item" | tr -d '\r')
    [[ "$path" =~ ^package:/data/app/[A-Za-z0-9_=~./-]+/base\.apk$ ]]
    installed=$(adb shell sha256sum "${path#package:}" | tr -d '\r')
    apk="$app"
    if [[ "$item" == "$package.test" ]]; then apk="$test"; fi
    expected=$(sha256sum "$apk")
    [[ "${installed%% *}" == "${expected%% *}" ]]
    printf '%s  %s\n' "${installed%% *}" "$item" >> "$out/installed-apks.sha256"
done
class=uk.co.traynor.privategallery.intelligence.IntelligenceLauncherUiTest
method=innerShowsBriefingAndChatAndUsesLocalNavigation
set +e
timeout 8m adb shell am instrument -w -r -e class "$class#$method" \
  "$package.test/androidx.test.runner.AndroidJUnitRunner" |
  tr -d '\r' > "$out/instrumentation.txt"
transport=("${PIPESTATUS[@]}")
set -e
printf '%s\n' "${transport[@]}" > "$out/instrumentation-transport.txt"
[[ "${transport[*]}" == "0 0" ]]
export FOLD_CASE_CLASS="$class" FOLD_CASE_METHOD="$method"
python3 - "$out/instrumentation.txt" "$out/result.txt" <<'PY'
import os
import re
import sys
from pathlib import Path

report = Path(sys.argv[1]).read_text()
lines = report.splitlines()
classes = [line.removeprefix("INSTRUMENTATION_STATUS: class=") for line in lines
           if line.startswith("INSTRUMENTATION_STATUS: class=")]
methods = [line.removeprefix("INSTRUMENTATION_STATUS: test=") for line in lines
           if line.startswith("INSTRUMENTATION_STATUS: test=")]
statuses = re.findall(r"^INSTRUMENTATION_STATUS_CODE: (-?\d+)$", report, re.M)
counts = re.findall(r"^INSTRUMENTATION_STATUS: numtests=(\d+)$", report, re.M)
terminal = re.findall(r"^INSTRUMENTATION_CODE: (-?\d+)$", report, re.M)
if (classes != [os.environ["FOLD_CASE_CLASS"]] * 2 or
    methods != [os.environ["FOLD_CASE_METHOD"]] * 2 or
    counts != ["1", "1"] or terminal != ["-1"] or
    statuses not in (["1", "0"], ["1", "-1"], ["1", "-2"])):
    raise SystemExit("Missing or ambiguous exact one-case instrumentation result")
outcome = "pass" if statuses[1] == "0" else "fail"
expected_summary = r"^OK \(1 test\)$" if outcome == "pass" else r"^Tests run: 1,\s+Failures: 1\s*$"
if len(re.findall(expected_summary, report, re.M)) != 1:
    raise SystemExit("Instrumentation summary disagrees with the exact method result")
Path(sys.argv[2]).write_text(outcome + "\n")
print("Exact Fold confirmation method: " + outcome)
raise SystemExit(outcome != "pass")
PY
