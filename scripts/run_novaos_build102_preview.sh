#!/usr/bin/env bash
# Collect Android compositor screenshots from disposable, fictional fixtures.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- ]]
[[ "${RUNNER_ENVIRONMENT:-}" == github-hosted && "${GITHUB_REF:-}" == refs/heads/review/novaos-build102-preview ]]
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" ]]
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]

out=app/build/build102-preview
apk=app/build/outputs/apk/debug/app-debug.apk
app=uk.co.traynor.privategallery.hiddenprototype
mkdir -p "$out"
bash scripts/verify_android17_device.sh "$out"
"${ANDROID_HOME:?}/build-tools/36.0.0/aapt" dump badging "$apk" > "$out/debug-apk-badging.txt"
grep -Fq "package: name='$app' versionCode='102' versionName='2.2.0-TEST-ONLY'" "$out/debug-apk-badging.txt"
grep -Fxq 'application-debuggable' "$out/debug-apk-badging.txt"

adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put secure immersive_mode_confirmations confirmed
test_classes=(
    uk.co.traynor.privategallery.launcher.NovaOsBuild102PreviewTest
    uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#rendersFictionalThreadsOnCoverAndInnerDisplays
)
class_filter=$(IFS=,; printf '%s' "${test_classes[*]}")
./gradlew --init-script "${RUNNER_TEMP:?}/novaos100-compose-seed.gradle" connectedDebugAndroidTest \
    "-Pandroid.testInstrumentationRunnerArguments.class=$class_filter" \
    -Pandroid.testInstrumentationRunnerArguments.novaosBuild102Preview=true \
    -Pandroid.testInstrumentationRunnerArguments.novaosBuild101Preview=true \
    "-Pandroid.testInstrumentationRunnerArguments.additionalTestOutputDir=/sdcard/Android/media/$app/additional_test_output" \
    -Pandroid.enableAdditionalTestOutput=true -PnovaosBuild102Preview=true \
    -Pkotlin.incremental=false --no-daemon --console=plain
python3 -B scripts/collect_novaos_build102_preview.py "$out" "$apk"
