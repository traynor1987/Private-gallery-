#!/usr/bin/env bash
set -euo pipefail

[[ "${GITHUB_ACTIONS:-}" == true ]]
if [[ "${GITHUB_REF:-}" == refs/heads/feature/novaos2-whats-up-handoff-* ]]; then
    [[ "$GITHUB_REF" == refs/heads/feature/novaos2-whats-up-handoff-two-case && "${GITHUB_RUN_ATTEMPT:-}" == 1 ]]
    [[ "${GITHUB_EVENT_NAME:-}" == push && "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- ]]
    [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" ]]
    [[ "$(git rev-list --parents -1 HEAD)" == "$GITHUB_SHA 65b0e5652b26aabdd4492eb2aefc518c21249d49" ]]
    [[ "$(git diff --name-only HEAD^ HEAD)" == "$(printf '%s\n' app/src/androidTest/java/uk/co/traynor/privategallery/launcher/WhatsUpLauncherTest.kt scripts/run_novaos2_wave_a.sh)" ]]
    [[ "$(adb get-serialno | tr -d '\r')" =~ ^emulator-[0-9]+$ ]]
    [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
    out=app/build/novaos2/whats-up-handoff-two-case
    mkdir -p "$out"
    git rev-parse HEAD HEAD^{tree} HEAD^ > "$out/source.txt"
    bash scripts/verify_android17_device.sh "$out"
    app=app/build/outputs/apk/debug/app-debug.apk
    test=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
    sha256sum "$app" "$test" > "$out/debug-inputs.sha256"
    packages="$(adb shell pm list packages | tr -d '\r')"
    if grep -Eq '^package:uk\.co\.traynor\.privategallery(\.|$)' <<< "$packages"; then
        echo "Refusing to run against existing Private Gallery packages" >&2
        exit 1
    fi
    save_diagnostic_log() {
        local status=$?
        trap - EXIT
        adb logcat -d -v threadtime TestRunner:I ActivityTaskManager:I WindowManager:I AndroidRuntime:E '*:S' > "$out/device-logcat.txt" || status=1
        exit "$status"
    }
    trap save_diagnostic_log EXIT
    adb shell wm dismiss-keyguard
    adb install --no-streaming "$app" | tee "$out/install-app.txt"
    adb install --no-streaming "$test" | tee "$out/install-test.txt"
    grep -Fxq Success "$out/install-app.txt"
    grep -Fxq Success "$out/install-test.txt"

    test_root=uk.co.traynor.privategallery
    selected=(
        "$test_root.launcher.WhatsUpLauncherTest#launcherOpensSecureLocalConversationsAndWithholdsHeldText"
        "$test_root.launcher.GuardianInbox77UiTest#inboxNotificationOpensFullScreenConversationAfterDeviceAuthentication"
    )
    ((${#selected[@]} == 2))
    printf '%s\n' "${selected[@]}" > "$out/test-selection.txt"
    selection=$(IFS=,; printf '%s' "${selected[*]}")
    adb shell am instrument -w -r -e class "$selection" "$test_root.hiddenprototype.test/androidx.test.runner.AndroidJUnitRunner" |
        tr -d '\r' | tee "$out/instrumentation.txt"
    python3 - "$out/test-selection.txt" "$out/instrumentation.txt" <<'PYRESULTS'
import collections
import pathlib
import re
import sys

selectors, report = (pathlib.Path(p).read_text() for p in sys.argv[1:])
expected = collections.Counter(selectors.splitlines())
if len(expected) != 2 or any(count != 1 for count in expected.values()):
    sys.exit("Expected 2 distinct selected cases")
start, passed = collections.Counter(), collections.Counter()
fields = {}
for line in report.splitlines():
    if line.startswith("INSTRUMENTATION_STATUS: "):
        key, sep, value = line.removeprefix("INSTRUMENTATION_STATUS: ").partition("=")
        if sep and key in ("class", "test"):
            fields[key] = value
    elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
        code = line.removeprefix("INSTRUMENTATION_STATUS_CODE: ").strip()
        if code.startswith("-"):
            sys.exit(f"Instrumentation did not pass: {code}")
        if code in ("0", "1"):
            if "class" not in fields or "test" not in fields:
                sys.exit("Missing case identity for instrumentation outcome")
            (start if code == "1" else passed)[fields["class"] + "#" + fields["test"]] += 1
        fields.clear()
if start != expected or passed != expected:
    sys.exit(f"Unexpected case inventory: started={start!r}, passed={passed!r}")
if not re.search(r"^OK \(2 tests\)\s*$", report, re.M) or "INSTRUMENTATION_FAILED:" in report:
    sys.exit("Expected a clean instrumentation summary for two passed tests")
PYRESULTS
    sha256sum --check "$out/debug-inputs.sha256"
    exit 0
fi
bash scripts/run_novaos2_api37.sh --wave-a

out=app/build/novaos2
app_id=uk.co.traynor.privategallery.hiddenprototype
adb exec-out run-as "$app_id" cat cache/novaos2-wave-a-timings.txt > "$out/wave-a-emulator-samples.txt"
for key in cover_swipe_to_control_ms cover_control_debug_proportional_kib inner_tap_to_control_ms inner_apply_theme_ms; do
    grep -Eq "^${key}=[1-9][0-9]*$" "$out/wave-a-emulator-samples.txt"
done

bash scripts/run_launcher70_restart.sh
bash scripts/run_guardian_notification_pipeline93.sh
adb shell wm size 1200x1800
adb shell wm density 160
bash scripts/run_guardian_notification_pipeline93.sh GuardianFoldNotificationTest guardian-fold-notification
