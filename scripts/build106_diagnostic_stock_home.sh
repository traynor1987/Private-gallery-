#!/usr/bin/env bash
# Diagnostic-only copy of stock_home_preflight. No certification admission authority.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true ]]
[[ "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- ]]
[[ "${GITHUB_REF:-}" == refs/heads/diagnostic/build106-certification-50165599095 ]]
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
stock_home_preflight() {
    local launcher=com.google.android.apps.nexuslauncher
    local recovered=false home_ready=false focus power
    adb shell input keyevent KEYCODE_WAKEUP
    adb shell wm dismiss-keyguard
    for attempt in {1..30}; do
        focus=$(adb shell dumpsys window displays | tr -d '\r' | awk '/mCurrentFocus=/ { print }')
        power=$(adb shell dumpsys power | tr -d '\r' | awk '/^[[:space:]]*mWakefulness=/ { print }')
        if [[ "$focus" == *"Application Not Responding: $launcher}"* && "$recovered" == false ]]; then
            recovered=true
            adb shell am force-stop --user current "$launcher"
            adb shell am start --user current -a android.intent.action.MAIN -c android.intent.category.HOME -p "$launcher"
        elif [[ "$focus" == *'Application Not Responding'* ]]; then
            echo "Unexpected or persistent emulator ANR before Build 99 security batch: $focus" >&2
            return 1
        elif [[ "$focus" == *" u0 $launcher/"* && "$power" == *'mWakefulness=Awake'* ]]; then
            home_ready=true
            break
        elif ((attempt == 1)); then
            adb shell input keyevent KEYCODE_HOME
        fi
        sleep 1
    done
    [[ "$home_ready" == true ]]
}
stock_home_preflight
