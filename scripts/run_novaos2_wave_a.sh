#!/usr/bin/env bash
set -euo pipefail

[[ "${GITHUB_ACTIONS:-}" == true ]]
if [[ "${GITHUB_REF:-}" == refs/heads/feature/novaos2-backup-panic-probe ]]; then
    [[ "${GITHUB_EVENT_NAME:-}" == push && "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- ]]
    [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" ]]
    [[ "$(git rev-list --parents -1 HEAD)" == "$GITHUB_SHA ff4a6febf2546565d3d1cdd06a2947f8a011fdae" ]]
    [[ "$(git diff --name-only HEAD^ HEAD)" == $'app/src/androidTest/java/uk/co/traynor/privategallery/HomeOwnedWindowPanicTest.kt\nscripts/run_novaos2_wave_a.sh' ]]
    [[ "$(adb get-serialno | tr -d '\r')" =~ ^emulator-[0-9]+$ ]]
    [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
    out=app/build/novaos2/backup-panic-probe
    mkdir -p "$out"
    git rev-parse HEAD HEAD^{tree} HEAD^ > "$out/source.txt"
    bash scripts/verify_android17_device.sh "$out"
    app=app/build/outputs/apk/debug/app-debug.apk
    test=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
    sha256sum "$app" "$test" > "$out/debug-inputs.sha256"
    # This runner must start from a disposable emulator with no existing app data.
    packages="$(adb shell pm list packages | tr -d '\r')"
    if grep -Eq '^package:uk\.co\.traynor\.privategallery(\.|$)' <<< "$packages"; then
        echo "Refusing a probe on an emulator with existing Private Gallery packages" >&2
        exit 1
    fi
    capture_probe() {
        local status=$?
        trap - EXIT
        adb logcat -d -t 8000 -v threadtime InputDispatcher:V PGBackupPanicProbe:I PGPrivacyWindow:D TestRunner:I '*:S' > "$out/input-logcat.txt" || status=1
        adb shell dumpsys input > "$out/input-after.txt" || status=1
        adb shell dumpsys window displays > "$out/window-after.txt" || status=1
        exit "$status"
    }
    trap capture_probe EXIT
    adb shell wm dismiss-keyguard
    adb install --no-streaming "$app" | tee "$out/install-app.txt"
    adb install --no-streaming "$test" | tee "$out/install-test.txt"
    grep -Fxq Success "$out/install-app.txt"
    grep -Fxq Success "$out/install-test.txt"
    adb shell dumpsys input > "$out/input-before.txt"
    adb shell dumpsys window displays > "$out/window-before.txt"
    selected='uk.co.traynor.privategallery.HomeOwnedWindowPanicTest#backupOwnedWindowThreeFingerPanicRevokesBothSpaces'
    printf '%s\n' "$selected" > "$out/test-selection.txt"
    adb shell am instrument -w -r -e class "$selected" uk.co.traynor.privategallery.hiddenprototype.test/androidx.test.runner.AndroidJUnitRunner | tr -d '\r' | tee "$out/instrumentation.txt"
    grep -Eq '^OK \(1 test\)[[:space:]]*$' "$out/instrumentation.txt"
    grep -Fxq 'INSTRUMENTATION_STATUS: class=uk.co.traynor.privategallery.HomeOwnedWindowPanicTest' "$out/instrumentation.txt"
    grep -Fxq 'INSTRUMENTATION_STATUS: test=backupOwnedWindowThreeFingerPanicRevokesBothSpaces' "$out/instrumentation.txt"
    if grep -Eq '^INSTRUMENTATION_STATUS_CODE: -[1-4][[:space:]]*$' "$out/instrumentation.txt"; then exit 1; fi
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
