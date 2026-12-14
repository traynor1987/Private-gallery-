#!/usr/bin/env bash
set -euo pipefail

[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- ]]
[[ "${RUNNER_ENVIRONMENT:-}" == github-hosted && "${GITHUB_REF:-}" == refs/heads/development/novaos-build105 ]]
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" ]]
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]

out=app/build/build105-focused
apk=app/build/outputs/apk/debug/app-debug.apk
test_apk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
app=uk.co.traynor.privategallery.hiddenprototype
pictures="/sdcard/Android/media/$app/additional_test_output"
mkdir -p "$out/screens"
bash scripts/verify_android17_device.sh "$out"
"${ANDROID_HOME:?}/build-tools/36.0.0/aapt" dump badging "$apk" > "$out/debug-apk-badging.txt"
grep -Fq "package: name='$app' versionCode='105' versionName='2.4.0-TEST-ONLY'" "$out/debug-apk-badging.txt"
grep -Fxq application-debuggable "$out/debug-apk-badging.txt"
sha256sum "$apk" "$test_apk" > "$out/debug-inputs.sha256"

adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put secure immersive_mode_confirmations confirmed
# The Google APIs preview image can open a Digital Wellbeing crash dialog over
# NovaOS after boot. Isolate that unrelated package on this disposable emulator.
wellbeing=com.google.android.apps.wellbeing
if adb shell pm path --user 0 "$wellbeing" | tr -d '\r' | grep -q '^package:'; then
    adb shell pm disable-user --user 0 "$wellbeing" | tr -d '\r' > "$out/emulator-isolation.txt"
    grep -Fq "Package $wellbeing new state: disabled-user" "$out/emulator-isolation.txt"
fi
adb install -t "$apk"
adb install -t "$test_apk"

launcher=uk.co.traynor.privategallery.launcher
working=uk.co.traynor.privategallery.novaos2.working
tests=(
    "uk.co.traynor.privategallery.core.brain.NovaBrain86RuntimeTest"
    "uk.co.traynor.privategallery.core.guardian.GuardianEvidence90RuntimeTest"
    "$launcher.AssistantProvider105UiTest"
    "$launcher.CloudTeacher83UiTest"
    "$launcher.LauncherSanctuaryControls70Test"
    "$launcher.LauncherHomeLibraryPager73UiTest#coverNotificationSwipeFromHomeHeaderKeepsHorizontalGuardianNavigation"
    "$launcher.LauncherHomeLibraryPager73UiTest#coverNovaLensArmsFromGesturesAndDismissesOnRelease"
    "$launcher.LauncherHomeLibraryPager73UiTest#foldNovaLensDrawsTheNativeSurfaceAndDismissesOnRelease"
    "$launcher.WhatsUpLauncherTest#groupUpdatesUseTheRankedConversationAndStaySeparateAcrossAccounts"
    "$launcher.WhatsUpLauncherTest#capturesGuardianAnalysisConsent"
    "$launcher.WhatsUpLauncherTest#guardianLocalInsightsReviewASelectedExcerptAndItsFollowUp"
    "$launcher.WhatsUpLauncherTest#rendersFictionalThreadsOnCoverAndInnerDisplays"
    "$launcher.WhatsUpLauncherTest#bulkVisibilityAndOpeningPreference"
    "$launcher.WhatsUpLauncherTest#supportedMessengerCaptureUsesItsOwnServiceIdentityAndExplicitContactScope"
    "$launcher.WhatsUpLauncherTest#serviceCaptureSettingsRequireConfirmationAndKeepTheChoicesIndependent"
    "uk.co.traynor.privategallery.core.guardian.GuardianNotificationCompatibility77Test#optedInMessengerCaptureRetainsOnlyAllowedPersonalNotifications"
    "$launcher.WhatsUpLauncherTest#standaloneDrivingHomeBlocksSmsComposeWithoutAnActiveShift"
    "uk.co.traynor.privategallery.core.messaging.SmsComposeHandoffTest"
    "uk.co.traynor.privategallery.core.messaging.WhatsUpSmsComposerTest"
    "uk.co.traynor.privategallery.core.messaging.WhatsUpNativeComposerTest"
    "uk.co.traynor.privategallery.core.messaging.NativeMessagingRoleAndroidTest"
    "$launcher.WhatsUpLauncherTest#novaModeRequiresExplicitConsentAndRetainsReader"
    "$working.WorkingModeUiTest#coverDrivingKeepsLargeAppShortcutsSeparateFromParkedTools"
    "$working.WorkingModeUiTest#compactCoverDrivingFitsEveryShortcut"
    "$working.WorkingModeUiTest#innerDrivingFitsEveryShortcut"
    "$working.WorkingModeUiTest#landscapeDrivingFitsEveryShortcut"
    "$working.WorkingModeUiTest#accessibleDrivingKeepsEmergencyPhoneReachableWithLargeText"
    "uk.co.traynor.privategallery.novaos2.NovaUtilitiesApi37Test"
    "uk.co.traynor.privategallery.novaos2.NovaHealthMindUiTest"
)
if [[ "${NOVAOS105_LAUNCHER_RECHECK:-false}" == true ]]; then
    tests=(
        "$launcher.LauncherHomeLibraryPager73UiTest#coverNotificationSwipeFromHomeHeaderKeepsHorizontalGuardianNavigation"
        "$launcher.LauncherHomeLibraryPager73UiTest#coverNovaLensArmsFromGesturesAndDismissesOnRelease"
        "$launcher.LauncherHomeLibraryPager73UiTest#foldNovaLensDrawsTheNativeSurfaceAndDismissesOnRelease"
        "$working.WorkingModeUiTest#coverDrivingKeepsLargeAppShortcutsSeparateFromParkedTools"
        "$working.WorkingModeUiTest#compactCoverDrivingFitsEveryShortcut"
        "$working.WorkingModeUiTest#landscapeDrivingFitsEveryShortcut"
        "$working.WorkingModeUiTest#accessibleDrivingKeepsEmergencyPhoneReachableWithLargeText"
    )
elif [[ "${NOVAOS105_NATIVE_RECHECK:-false}" == true ]]; then
    tests=(
        "uk.co.traynor.privategallery.core.messaging.SmsComposeHandoffTest"
        "uk.co.traynor.privategallery.core.messaging.WhatsUpSmsComposerTest"
        "uk.co.traynor.privategallery.core.messaging.WhatsUpNativeComposerTest"
        "uk.co.traynor.privategallery.core.messaging.NativeMessagingRoleAndroidTest"
        "$launcher.WhatsUpLauncherTest#standaloneDrivingHomeBlocksSmsComposeWithoutAnActiveShift"
    )
elif [[ "${NOVAOS105_INTERFACE_RECHECK:-false}" == true ]]; then
    tests=(
        "$launcher.AssistantProvider105UiTest"
        "$launcher.LauncherSanctuaryControls70Test"
        "uk.co.traynor.privategallery.core.messaging.WhatsUpSmsComposerTest"
        "$working.WorkingModeUiTest#compactCoverDrivingFitsEveryShortcut"
        "$working.WorkingModeUiTest#innerDrivingFitsEveryShortcut"
        "$working.WorkingModeUiTest#landscapeDrivingFitsEveryShortcut"
        "uk.co.traynor.privategallery.novaos2.NovaUtilitiesApi37Test#coverStorageQuestionsUseLocalEvidenceBeforeAnyCloudReview"
        "uk.co.traynor.privategallery.novaos2.NovaUtilitiesApi37Test#innerStorageAndAppUsageUseReadableLightPremiumChrome"
    )
elif [[ "${NOVAOS105_HEALTH_RECHECK:-false}" == true ]]; then
    tests=(
        "uk.co.traynor.privategallery.core.guardian.GuardianEvidence90RuntimeTest"
        "$launcher.AssistantProvider105UiTest"
        "$launcher.CloudTeacher83UiTest"
        "$launcher.LauncherSanctuaryControls70Test"
        "$launcher.WhatsUpLauncherTest#capturesGuardianAnalysisConsent"
        "$launcher.WhatsUpLauncherTest#guardianLocalInsightsReviewASelectedExcerptAndItsFollowUp"
        "$launcher.WhatsUpLauncherTest#novaModeRequiresExplicitConsentAndRetainsReader"
        "uk.co.traynor.privategallery.novaos2.NovaHealthMindUiTest"
    )
fi
filter=$(IFS=,; printf '%s' "${tests[*]}")
runner_status=0
adb shell am instrument -w -e class "$filter" \
    -e novaosBuild101Preview true -e novaosBuild102Preview true \
    -e additionalTestOutputDir "$pictures" \
    "$app.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/instrumentation.log" || runner_status=$?
adb shell dumpsys window displays | awk '/mCurrentFocus=/' > "$out/final-window-focus.txt"
adb pull "$pictures/." "$out/screens/" || true
if adb shell run-as "$app" test -d cache/novaos2-captures; then
    while IFS= read -r picture; do
        [[ "$picture" =~ ^[a-z0-9-]+\.png$ ]] || continue
        adb exec-out run-as "$app" cat "cache/novaos2-captures/$picture" > "$out/screens/$picture"
    done < <(adb shell run-as "$app" ls cache/novaos2-captures | tr -d '\r')
fi
sha256sum --check "$out/debug-inputs.sha256"

((runner_status == 0))
grep -Eq '^OK \([1-9][0-9]* tests?\)' "$out/instrumentation.log"
find "$out/screens" -type f -name '*.png' -print -quit | grep -q .
