#!/usr/bin/env bash
set -euo pipefail

[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- ]]
[[ "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
case "${GITHUB_REF:-}" in
    refs/heads/development/novaos-build105) version_code=105; version_name=2.4.0 ;;
    refs/heads/development/novaos-build106|refs/heads/development/novaos-build106-followup) version_code=106; version_name=2.5.0 ;;
    *) exit 1 ;;
esac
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
grep -Fq "package: name='$app' versionCode='$version_code' versionName='$version_name-TEST-ONLY'" "$out/debug-apk-badging.txt"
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
native_role_test=uk.co.traynor.privategallery.core.messaging.NativeMessagingRoleAndroidTest
verify_native_role=true
tests=(
    "uk.co.traynor.privategallery.core.brain.NovaBrain86RuntimeTest"
    "uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#readerFourRestoresFoldLayoutsAndWorkspaceModeWithoutTransferringWidgetBindings"
    "uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#readerFiveRestoresDesktopOnlyToAuthenticatedPrimary"
    "uk.co.traynor.privategallery.core.evidence.EvidenceArchive179Test#encryptedRecoveryCopiesExactBytesAndRejectsProviderTruncation"
    "uk.co.traynor.privategallery.core.evidence.EvidenceArchive179Test#authenticatedCatalogueRecoveryRestoresOriginalsAndIsIdempotentInBothVaults"
    "uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#scopedRestoreRetainsEligibleClipboardAndExcludesSensitiveSnippets"
    "uk.co.traynor.privategallery.core.home2.SpacePreferencesTest#favourite_photo_and_workspace_choices_survive_reauthentication_in_their_own_space"
    "uk.co.traynor.privategallery.HiddenSpaceDashboardUiTest#modernWorkspaceHeartPicksAndReopensTheProtectedViewer"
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
    "uk.co.traynor.privategallery.core.guardian.GuardianNotificationCompatibility77Test#phoneMessageStyleIsAcceptedOnlyFromTheSelectedSmsApp"
    "$launcher.WhatsUpLauncherTest#supportedMessengerCaptureUsesItsOwnServiceIdentityAndExplicitContactScope"
    "$launcher.WhatsUpLauncherTest#serviceCaptureSettingsRequireConfirmationAndKeepTheChoicesIndependent"
    "$launcher.WhatsUpLauncherTest#settingsSaveEachNotificationRoutingChoice"
    "uk.co.traynor.privategallery.core.guardian.GuardianNotificationCompatibility77Test#optedInMessengerCaptureRetainsOnlyAllowedPersonalNotifications"
    "$launcher.WhatsUpLauncherTest#standaloneDrivingHomeBlocksSmsComposeWithoutAnActiveShift"
    "uk.co.traynor.privategallery.core.messaging.SmsComposeHandoffTest"
    "uk.co.traynor.privategallery.core.messaging.WhatsUpSmsComposerTest"
    "uk.co.traynor.privategallery.core.messaging.WhatsUpNativeComposerTest"
    "$launcher.WhatsUpLauncherTest#novaModeRequiresExplicitConsentAndRetainsReader"
    "$working.WorkingModeUiTest#coverDrivingKeepsLargeAppShortcutsSeparateFromParkedTools"
    "uk.co.traynor.privategallery.novaos2.desktop.DesktopModeUiTest#activeDesktopShortcutMenuReordersOnlyTheCurrentWorkspace"
    "uk.co.traynor.privategallery.novaos2.desktop.DesktopModeUiTest#innerDesktopPlacesShortcutInANonAdjacentCellWithoutChangingTaskbar"
    "$launcher.LauncherThemesStudioUiTest#coverPreviewsOriginalAndAppliesRoundedWithoutChangingLayout"
    "$launcher.LauncherThemesStudioUiTest#innerPreviewAndDefaultRestoreKeepBothDisplaysIntact"
    "$working.WorkingModeUiTest#compactCoverDrivingFitsEveryShortcut"
    "$working.WorkingModeUiTest#innerDrivingFitsEveryShortcut"
    "$working.WorkingModeUiTest#landscapeDrivingFitsEveryShortcut"
    "$working.WorkingModeUiTest#accessibleDrivingKeepsEmergencyPhoneReachableWithLargeText"
    "uk.co.traynor.privategallery.novaos2.NovaUtilitiesApi37Test"
    "uk.co.traynor.privategallery.novaos2.NovaHealthMindUiTest"
)
if [[ "$version_code" == 106 ]]; then
    tests+=(
        "uk.co.traynor.privategallery.novaos2.NovaLockScreenStudioUiTest"
        "uk.co.traynor.privategallery.novaos2.NovaPrivacyDashboardUiTest"
        "$launcher.LauncherLayoutStore70Test#christmasPresetRoundTripsWithExistingAppearanceAndDefaultsOffForOlderPresets"
        "$launcher.LauncherHomeLibraryPager73UiTest#coverChristmasPaletteLeavesTheWorkspaceIntact"
        "$launcher.LauncherHomeLibraryPager73UiTest#foldChristmasPaletteLeavesTheWorkspaceIntact"
        "uk.co.traynor.privategallery.core.update.NovaUpdate106UiTest"
    )
fi
if [[ "$GITHUB_REF" == refs/heads/development/novaos-build106-followup ]]; then
    verify_native_role=false
    tests=(
        "uk.co.traynor.privategallery.novaos2.NovaLockScreenStudioUiTest"
        "uk.co.traynor.privategallery.novaos2.NovaPrivacyDashboardUiTest"
        "uk.co.traynor.privategallery.novaos2.NovaHealthMindUiTest#healthConnectEntryOpensDataSourcesDirectly"
        "$launcher.LauncherLayoutStore70Test#christmasPresetRoundTripsWithExistingAppearanceAndDefaultsOffForOlderPresets"
        "$launcher.LauncherHomeLibraryPager73UiTest#coverChristmasPaletteLeavesTheWorkspaceIntact"
        "$launcher.LauncherHomeLibraryPager73UiTest#foldChristmasPaletteLeavesTheWorkspaceIntact"
        "uk.co.traynor.privategallery.core.update.NovaUpdate106UiTest"
    )
elif [[ "${NOVAOS105_LAUNCHER_RECHECK:-false}" == true ]]; then
    verify_native_role=false
    tests=(
        "$launcher.LauncherHomeLibraryPager73UiTest#coverNotificationSwipeFromHomeHeaderKeepsHorizontalGuardianNavigation"
        "$launcher.LauncherHomeLibraryPager73UiTest#coverNovaLensArmsFromGesturesAndDismissesOnRelease"
        "$launcher.LauncherHomeLibraryPager73UiTest#foldNovaLensDrawsTheNativeSurfaceAndDismissesOnRelease"
        "$working.WorkingModeUiTest#coverDrivingKeepsLargeAppShortcutsSeparateFromParkedTools"
        "$working.WorkingModeUiTest#compactCoverDrivingFitsEveryShortcut"
        "$working.WorkingModeUiTest#landscapeDrivingFitsEveryShortcut"
        "$working.WorkingModeUiTest#accessibleDrivingKeepsEmergencyPhoneReachableWithLargeText"
    )
elif [[ "${NOVAOS105_NATIVE_ROLE_RECHECK:-false}" == true ]]; then
    tests=("$launcher.WhatsUpLauncherTest#standaloneDrivingHomeBlocksSmsComposeWithoutAnActiveShift")
elif [[ "${NOVAOS105_NATIVE_RECHECK:-false}" == true ]]; then
    tests=(
        "uk.co.traynor.privategallery.core.messaging.SmsComposeHandoffTest"
        "uk.co.traynor.privategallery.core.messaging.WhatsUpSmsComposerTest"
        "uk.co.traynor.privategallery.core.messaging.WhatsUpNativeComposerTest"
        "$launcher.WhatsUpLauncherTest#standaloneDrivingHomeBlocksSmsComposeWithoutAnActiveShift"
    )
elif [[ "${NOVAOS105_NOTIFICATION_AUTH_RECHECK:-false}" == true ]]; then
    verify_native_role=false
    tests=(
        "$launcher.WhatsUpLauncherTest#notificationEntriesRequireCredentialAfterCancelAndOpenTheirOwnConversation"
        "$launcher.WhatsUpLauncherTest#nativeBrandingPostsOnlySenderAndOpensAuthenticatedHeldThread"
        "$launcher.WhatsUpLauncherTest#launcherOpensSecureLocalConversationsAndWithholdsHeldText"
    )
elif [[ "${NOVAOS105_NOTIFICATION_CANCEL_RECHECK:-false}" == true ]]; then
    verify_native_role=false
    tests=("$launcher.WhatsUpLauncherTest#notificationEntriesRequireCredentialAfterCancelAndOpenTheirOwnConversation")
elif [[ "${NOVAOS105_BRANDED_NOTICE_RECHECK:-false}" == true ]]; then
    verify_native_role=false
    tests=("$launcher.WhatsUpLauncherTest#nativeBrandingPostsOnlySenderAndOpensAuthenticatedHeldThread")
elif [[ "${NOVAOS105_ROUTING_RECHECK:-false}" == true ]]; then
    verify_native_role=false
    tests=(
        "$launcher.WhatsUpLauncherTest#settingsSaveEachNotificationRoutingChoice"
        "$launcher.WhatsUpLauncherTest#nativeBrandingPostsOnlySenderAndOpensAuthenticatedHeldThread"
        "$launcher.WhatsUpLauncherTest#serviceCaptureSettingsRequireConfirmationAndKeepTheChoicesIndependent"
        "uk.co.traynor.privategallery.core.messaging.WhatsUpNativeComposerTest#carrierMmsReviewKeepsTheReadersWindowFocusedUntilConfirmation"
    )
elif [[ "${NOVAOS105_INTERFACE_RECHECK:-false}" == true ]]; then
    verify_native_role=false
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
    verify_native_role=false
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
if [[ "${NOVAOS105_NATIVE_ROLE_RECHECK:-false}" != true && "${NOVAOS105_BRANDED_NOTICE_RECHECK:-false}" != true &&
      "${NOVAOS105_NOTIFICATION_AUTH_RECHECK:-false}" != true && "${NOVAOS105_NOTIFICATION_CANCEL_RECHECK:-false}" != true ]]; then
    find "$out/screens" -type f -name '*.png' -print -quit | grep -q .
fi

if [[ "$verify_native_role" == true ]]; then
    run_role_check() {
        local test=$1 log=$2
        shift 2
        adb shell am instrument -w -e class "$native_role_test#$test" "$@" \
            "$app.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/$log" || return 1
        grep -Eq '^OK \(1 test\)' "$out/$log"
    }
    run_role_check prepareAndroidRoleRequest sms-role-before.log
    previous=$(tr -d '\r' < "$out/sms-role-before.log" | sed -n 's/.*INSTRUMENTATION_STATUS: nova105_previous_sms_app=//p')
    if [[ "$previous" != __none__ && ! "$previous" =~ ^[A-Za-z][A-Za-z0-9_.]+$ ]]; then
        echo 'Android did not report one valid previous SMS role holder.' >&2
        exit 1
    fi
    [[ "$previous" != "$app" ]]
    restore_role() {
        if [[ "$previous" == __none__ ]]; then
            adb shell cmd role remove-role-holder --user 0 android.app.role.SMS "$app" 0
        else
            adb shell cmd role add-role-holder --user 0 android.app.role.SMS "$previous" 0
        fi
    }
    # Role permission changes can kill the package. Run each assertion in a fresh process.
    trap restore_role EXIT
    if ! run_role_check selectPreviewInAndroidRoleChooser sms-role-chooser.log; then
        grep -Fq 'shortMsg=Process crashed' "$out/sms-role-chooser.log"
    fi
    adb shell cmd appops get "$app" > "$out/sms-role-appops.txt"
    adb shell logcat -d -s SmsApplication RoleControllerService RoleManagerService > "$out/sms-role-platform.log"
    native_role_status=0
    run_role_check previewHoldsAndroidRoleAndSendPermission sms-role-held.log || native_role_status=$?
    restore_role
    trap - EXIT
    run_role_check roleLossRestoresFallbackAndRetiresPreviewComponents sms-role-after.log \
        -e nova105PreviousSmsApp "$previous"
    ((native_role_status == 0))
fi
