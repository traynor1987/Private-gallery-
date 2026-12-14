#!/usr/bin/env bash
# Run focused Android UI checks and capture disposable, fictional fixtures.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- ]]
[[ "${RUNNER_ENVIRONMENT:-}" == github-hosted && "${GITHUB_REF:-}" == refs/heads/review/novaos-build104-preview ]]
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" ]]
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]

out=app/build/build104-preview
apk=app/build/outputs/apk/debug/app-debug.apk
test_apk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
app=uk.co.traynor.privategallery.hiddenprototype
reports=app/build/outputs/androidTest-results/connected/debug
collector=scripts/collect_novaos_build104_preview.py
mkdir -p "$out"
bash scripts/verify_android17_device.sh "$out"
"${ANDROID_HOME:?}/build-tools/36.0.0/aapt" dump badging "$apk" > "$out/debug-apk-badging.txt"
grep -Fq "package: name='$app' versionCode='104' versionName='2.3.0-TEST-ONLY'" "$out/debug-apk-badging.txt"
grep -Fxq 'application-debuggable' "$out/debug-apk-badging.txt"
sha256sum "$apk" "$test_apk" > "$out/debug-inputs.sha256"

adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put secure immersive_mode_confirmations confirmed
run_tests() {
    local stage=$1 class_filter
    shift
    class_filter=$(python3 -B "$collector" tests "$stage") || return
    ./gradlew --init-script "${RUNNER_TEMP:?}/novaos100-compose-seed.gradle" connectedDebugAndroidTest --rerun \
        "-Pandroid.testInstrumentationRunnerArguments.class=$class_filter" "$@" \
        -Pandroid.enableAdditionalTestOutput=true -PnovaosBuild102Preview=true \
        -Pkotlin.incremental=false --no-daemon --console=plain
}

if [[ "${NOVAOS104_PREVIEW_TARGET:-full}" == owner-preview ]]; then
    preview_status=0
    run_tests owner-preview || preview_status=$?
    if [[ -d "$reports" ]]; then
        mv "$reports" "$out/owner-preview-tests"
    fi
    ((preview_status == 0)) || exit "$preview_status"
    sha256sum --check "$out/debug-inputs.sha256"
    python3 -B "$collector" verify-owner-preview "$out" "$apk" "$test_apk"
    exit
fi

if [[ "${NOVAOS104_PREVIEW_TARGET:-full}" == guardian-analysis ]]; then
    run_tests guardian-analysis \
        -Pandroid.testInstrumentationRunnerArguments.novaosBuild101Preview=true \
        "-Pandroid.testInstrumentationRunnerArguments.additionalTestOutputDir=/sdcard/Android/media/$app/additional_test_output"
    sha256sum --check "$out/debug-inputs.sha256"
    python3 -B "$collector" collect "$out" "$apk" "$test_apk" --guardian-analysis
    exit
fi

functional_status=0
run_tests functional || functional_status=$?
if [[ -d "$reports" ]]; then
    mv "$reports" "$out/functional-tests"
fi
if ((functional_status == 0)); then
    python3 -B "$collector" verify-functional "$out" || functional_status=$?
fi
sha256sum --check "$out/debug-inputs.sha256"

# Give the screenshot fixtures a newly installed copy of the same test app.
for package in "$app.test" "$app"; do
    if adb shell pm path "$package" | grep -q '^package:'; then
        adb uninstall "$package"
    fi
done

run_tests snapshot \
    -Pandroid.testInstrumentationRunnerArguments.novaosBuild102Preview=true \
    -Pandroid.testInstrumentationRunnerArguments.novaosBuild101Preview=true \
    "-Pandroid.testInstrumentationRunnerArguments.additionalTestOutputDir=/sdcard/Android/media/$app/additional_test_output"
sha256sum --check "$out/debug-inputs.sha256"
if ((functional_status != 0)); then exit "$functional_status"; fi
python3 -B "$collector" collect "$out" "$apk" "$test_apk"
