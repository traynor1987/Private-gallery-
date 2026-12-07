#!/usr/bin/env bash
set -euo pipefail

[[ "${GITHUB_ACTIONS:-}" == true ]]
if [[ "${GITHUB_REF:-}" == refs/heads/feature/novaos2-whats-up-unlock-trace-47788145852 ]]; then
    [[ "${GITHUB_REF:-}" == refs/heads/feature/novaos2-whats-up-unlock-trace-47788145852 && "${GITHUB_RUN_ATTEMPT:-}" == 1 ]]
    [[ "${GITHUB_EVENT_NAME:-}" == push && "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- ]]
    [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" ]]
    [[ "$(git rev-list --parents -1 HEAD)" == "$GITHUB_SHA 939008eaf541982ffbfaad87983c4f4cb3424be4" ]]
    test_root=uk.co.traynor.privategallery
    launcher_tests=app/src/androidTest/java/uk/co/traynor/privategallery/launcher
    [[ "$(git diff --name-only HEAD^ HEAD)" == "$(printf '%s\n' "$launcher_tests/GuardianInbox77UiTest.kt" "$launcher_tests/WhatsUpLauncherTest.kt" scripts/run_novaos2_wave_a.sh)" ]]

    out=app/build/novaos2/whats-up-unlock-trace
    mkdir -p "$out"/{launcher,guardian}
    git rev-parse HEAD HEAD^{tree} HEAD^ > "$out/source.txt"
    app=app/build/outputs/apk/debug/app-debug.apk
    test=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
    sha256sum "$app" "$test" > "$out/debug-inputs.sha256"

    run_case() {
        local case_out=$1 selected=$2
        [[ "$(adb get-serialno | tr -d '\r')" == "$ANDROID_SERIAL" && "$ANDROID_SERIAL" =~ ^emulator-[0-9]+$ ]]
        [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
        printf '%s\n' "$ANDROID_SERIAL" > "$case_out/serial.txt"
        adb emu avd name > "$case_out/avd.txt"
        printf '%s\n' "$selected" > "$case_out/test-selection.txt"
        bash scripts/verify_android17_device.sh "$case_out"
        adb shell pm list packages | tr -d '\r' > "$case_out/packages-before.txt"
        if grep -Eq '^package:uk\.co\.traynor\.privategallery(\.|$)' "$case_out/packages-before.txt"; then
            echo "Refusing an emulator with an existing Private Gallery package" >&2
            return 1
        fi
        adb shell wm dismiss-keyguard
        adb install --no-streaming "$app" | tee "$case_out/install-app.txt"
        adb install --no-streaming "$test" | tee "$case_out/install-test.txt"
        grep -Fxq Success "$case_out/install-app.txt"
        grep -Fxq Success "$case_out/install-test.txt"
        timeout 8m adb shell am instrument -w -r -e class "$selected" "$test_root.hiddenprototype.test/androidx.test.runner.AndroidJUnitRunner" |
            tr -d '\r' | tee "$case_out/instrumentation.txt"
        python3 - "$selected" "$case_out/instrumentation.txt" <<'PYRESULTS'
import pathlib
import re
import sys

selected, filename = sys.argv[1:]
report = pathlib.Path(filename).read_text()
outcomes, fields = [], {}
for line in report.splitlines():
    if line.startswith("INSTRUMENTATION_STATUS: "):
        key, _, value = line.removeprefix("INSTRUMENTATION_STATUS: ").partition("=")
        if key in ("class", "test"):
            fields[key] = value
    elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
        code = line.split(": ", 1)[1].strip()
        outcomes.append((code, fields.get("class", "") + "#" + fields.get("test", "")))
        fields.clear()
if outcomes != [("1", selected), ("0", selected)] or not re.search(r"^OK \(1 test\)\s*$", report, re.M):
    sys.exit(f"Expected one clean execution of {selected}; observed {outcomes!r}")
if "INSTRUMENTATION_FAILED:" in report:
    sys.exit("Instrumentation failed")
PYRESULTS
    }

    record_case() {
        local result=$?
        trap - EXIT
        adb logcat -d -v threadtime NovaUnlockTrace:I TestRunner:I ActivityTaskManager:I WindowManager:I AndroidRuntime:E '*:S' > "$case_out/device-logcat.txt" || {
            ((result != 0)) || result=1
        }
        # Keep only component-scoped lifecycle events from this disposable Android instance.
        adb logcat -d -b events -v threadtime wm_on_activity_result_called:I wm_on_resume_called:I \
            wm_on_paused_called:I wm_on_create_called:I wm_on_destroy_called:I wm_finish_activity:I \
            wm_on_top_resumed_gained_called:I wm_on_top_resumed_lost_called:I '*:S' |
            awk '/[[:space:]]wm_[a-z_]+[[:space:]]*:/ && /GuardianInboxActivity|NovaLauncherActivity|com\.android\.settings\/\.password\.Confirm/' \
            > "$case_out/handoff-events.txt" || { ((result != 0)) || result=1; }
        printf '%s\n' "$result" > "$case_out/exit-status.txt"
        if [[ -n "${diagnostic_emulator_pid:-}" ]]; then
            kill "$diagnostic_emulator_pid" 2>/dev/null || true
            wait "$diagnostic_emulator_pid" 2>/dev/null || true
        fi
        exit "$result"
    }

    # The existing hosted job creates the first AVD on an empty runner with snapshots disabled.
    [[ "${ANDROID_SERIAL:-}" == "emulator-${EMULATOR_PORT:?}" && "$ANDROID_SERIAL" != emulator-5556 ]]
    (
        case_out="$out/launcher"
        trap record_case EXIT
        run_case "$case_out" "$test_root.launcher.WhatsUpLauncherTest#launcherOpensSecureLocalConversationsAndWithholdsHeldText"
    ) &
    first=$!
    launcher_status=0
    wait "$first" || launcher_status=$?

    # Provision the control in a new AVD directory with independent userdata and serial.
    (
        case_out="$out/guardian"
        export ANDROID_SERIAL=emulator-5556
        if adb devices | grep -Eq '^emulator-5556[[:space:]]'; then
            echo "Refusing an already registered emulator on port 5556" >&2
            exit 1
        fi
        trap record_case EXIT
        export ANDROID_AVD_HOME="$(mktemp -d "${RUNNER_TEMP:?}/novaos-handoff-avd.XXXXXX")"
        avd_name=novaos_handoff_guardian
        printf 'no\n' | "$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager" create avd \
            -n "$avd_name" --package 'system-images;android-37.0;google_apis;x86_64' --device pixel_2 \
            > "$case_out/avd-create.txt" 2>&1
        printf '\nhw.cpu.ncore=4\nhw.ramSize=4096\nhw.keyboard=yes\nvm.heapSize=512\ndisk.dataPartition.size=8G\n' >> "$ANDROID_AVD_HOME/$avd_name.avd/config.ini"
        "$ANDROID_HOME/emulator/emulator" -port 5556 -avd "$avd_name" -wipe-data -no-snapshot \
            -no-window -gpu software -noaudio -no-boot-anim -feature -HardwareDecoder \
            -camera-back emulated -camera-front emulated > "$case_out/emulator.txt" 2>&1 &
        diagnostic_emulator_pid=$!
        deadline=$((SECONDS + 420))
        until [[ "$(timeout 5 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; do
            kill -0 "$diagnostic_emulator_pid"
            ((SECONDS < deadline)) || { echo "Fresh Guardian emulator did not boot" >&2; exit 1; }
            sleep 2
        done
        [[ "$(adb emu avd name | tr -d '\r' | head -n 1)" == "$avd_name" ]]
        for animation in window_animation_scale transition_animation_scale animator_duration_scale; do
            adb shell settings put global "$animation" 0
        done
        run_case "$case_out" "$test_root.launcher.GuardianInbox77UiTest#inboxNotificationOpensFullScreenConversationAfterDeviceAuthentication"
    ) &
    second=$!
    guardian_status=0
    wait "$second" || guardian_status=$?

    printf 'launcher=%s\nguardian=%s\n' "$launcher_status" "$guardian_status" | tee "$out/outcomes.txt"
    sha256sum --check "$out/debug-inputs.sha256"
    ((launcher_status == 0 && guardian_status == 0))
    exit 0
fi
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
