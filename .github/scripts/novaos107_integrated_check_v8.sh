#!/usr/bin/env bash
set -euo pipefail
red=0e3a299719fae6c86b78179d0b9cd94018cf4024
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
source=fa1238c368e74e33ac8a5b481c2edfe0d270f1b8
launcher=9d88856ca0c39dc565e002f32c23447b137ab204
branch=refs/heads/diagnostic/novaos107-integrated-check-v8-once
workflow=.github/workflows/novaos107-integrated-check-v8.yml
helper=.github/scripts/novaos107_integrated_check_v8.sh
inventory=.github/scripts/novaos107_integrated_paths_v8.txt
evidence=focused-evidence
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD^)" == "$source" && "$(git rev-parse "$source^{tree}")" == "d04cbc8e5bd888c135fb4d67ae94beeb2e427c2f" ]]
  [[ "$(git show -s --format=%P HEAD)" == "$source" ]]
  [[ "$(git diff --name-only "$source" HEAD)" == "$(printf '%s\n' "$helper" "$workflow" "$inventory" | sort)" ]]
  git cat-file -e "$baseline^{commit}"
  git merge-base --is-ancestor "$baseline" "$source"
  local changed
  changed=$(git diff --name-only "$baseline" "$source")
  [[ "$changed" == "$(cat "$inventory")" ]]
  if printf '%s\n' "$changed" | grep -Eq '^\.github/|^scripts/novaos_security|^scripts/verify_android'; then
    return 1
  fi
  [[ -z "$(git status --porcelain --untracked-files=no)" ]]
  python3 - "$source" "$branch" <<'PY'
import json,os,sys
with open(os.environ["GITHUB_EVENT_PATH"]) as f:
    e=json.load(f)
assert e["before"]==sys.argv[1] and e["ref"]==sys.argv[2] and e["after"]==os.environ["GITHUB_SHA"]
assert e["created"] is False and e["deleted"] is False and e["forced"] is False
assert str(e["repository"]["id"])=="1374324372" and str(e["sender"]["id"])=="16270479"
PY
}
guard
mkdir -p "$evidence"
gradle_args=(--init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --console=plain)
jvm_class=uk.co.traynor.privategallery.intelligence.IntelligenceCloudTest
android_a=uk.co.traynor.privategallery.intelligence.IntelligenceIncomingUiTest
android_b=uk.co.traynor.privategallery.launcher.LauncherFolderPreview107UiTest
case "${1:?}" in
  guard)
    printf 'run=%s\nattempt=%s\nsource=%s\ncorrected=%s\nred=%s\nproduction=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$red" "$baseline" > "$evidence/provenance.txt"
    git rev-parse HEAD^{tree} "$source^{tree}" "$baseline^{tree}" >> "$evidence/provenance.txt"
    sha256sum "$helper" "$workflow" "$inventory" >> "$evidence/provenance.txt"
    ;;
  prepare)
    bash scripts/prime_gradle95_ci.sh
    bash .github/scripts/prepare_build100_api37_sdk.sh
    PYTHONPATH=scripts python3 -B -c 'from novaos_security_shard_runtime import prepare_compose; prepare_compose()'
    bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle"
    sudo chmod 666 /dev/kvm
    "$ANDROID_HOME/emulator/emulator" -accel-check
    bash .github/scripts/prepare_api37_emulator_image.sh --bounded
    python3 scripts/verify_android17_sdk.py "$ANDROID_HOME" "$evidence/android17-sdk.json"
    PYTHONPATH=scripts python3 -B -c 'import json; from novaos_security_shard_runtime import toolchain; print(json.dumps(toolchain(),sort_keys=True))' > "$evidence/toolchain.json"
    ;;
  build)
    # Compile before starting the emulator; avoid parallel compiler JVMs and retain backend stacktrace.
    free -m | tee "$evidence/runner-memory.txt"
    bounded_compile=(-Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace)
    ./gradlew assembleDebug assembleDebugAndroidTest "${gradle_args[@]}" "${bounded_compile[@]}"
    ./gradlew compileDebugUnitTestKotlin "${gradle_args[@]}" "${bounded_compile[@]}"
    sha256sum "$app" "$testapk" > "$evidence/debug-apks.sha256"
    ;;
  jvm)
    PYTHONPATH=scripts/photointelligence python3 -B -m unittest discover -s scripts/photointelligence -p '*_test.py'
    status=0
    ./gradlew testDebugUnitTest "${gradle_args[@]}" -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace \
      --tests 'uk.co.traynor.privategallery.intelligence.IntelligenceCloudTest' \
      --tests 'uk.co.traynor.privategallery.core.brain.CloudTeacherProtocolTest' \
      --tests 'uk.co.traynor.privategallery.core.companion.*' \
      --tests 'uk.co.traynor.privategallery.core.photointelligence.*' \
      --tests 'uk.co.traynor.privategallery.core.guardian.*' \
      --tests 'uk.co.traynor.privategallery.novaos2.working.*' \
      --tests 'uk.co.traynor.privategallery.novaos2.OwnerAcceptanceTest' \
      --tests 'uk.co.traynor.privategallery.launcher.WhatsUpConversationsTest' \
      --tests 'uk.co.traynor.privategallery.launcher.WhatsUpLinkPolicyTest' \
      --tests 'uk.co.traynor.privategallery.launcher.WhatsUpLinkReaderTest' \
      --tests 'uk.co.traynor.privategallery.home2.NovaReminderScheduleTest' \
      --tests 'uk.co.traynor.privategallery.core.camera.CameraExposurePolicyTest' \
      --tests 'uk.co.traynor.privategallery.core.camera.PhotoCropTest' \
      --tests 'uk.co.traynor.privategallery.core.camera.CameraZoomPolicyTest' \
      --tests 'uk.co.traynor.privategallery.core.gallery.DeviceThumbnailEpochTest' \
      --tests 'uk.co.traynor.privategallery.home2.SanctuaryChallengeRulesTest' \
      --tests 'uk.co.traynor.privategallery.core.vault.PhoneTransferStatusPolicyTest' || status=$?
    printf '%s\n' "$status" > "$evidence/jvm-exit.txt"
    if [[ "$status" == 0 ]]; then
      python3 - <<'PYJVM'
import pathlib,xml.etree.ElementTree as ET
prefix="uk.co.traynor.privategallery."
expected={
    prefix+"intelligence.IntelligenceCloudTest#"+m for m in [
      "oneLedgerIdRejectsChangedApprovedContextButAllowsExactRetry",
      "contradictoryProviderChoiceRefusesBeforeCredentialReadOrNetwork",
      "choiceLessRetryCannotCrossProviderOnSameOrigin",
      "retryBindingDistinguishesExactUnicodeCodeUnitsWithoutNormalisation"]
}
expected|={prefix+"core.photointelligence.PhotoIntelligenceFoundationTest#"+m for m in [
    "authenticatedReviewSelection","candidateScoringAndPreprocessing","authorityBoundInferenceBoundary",
    "immutableModelAssetPins","boundedAsciiTokenization"]}
expected|={prefix+"core.guardian.AdaptiveGuardianPolicyTest#suggestionsAreExactBoundedAndOptIn",
           prefix+"core.guardian.GuardianAdaptiveRecommendationTest#exactDurableRowMapsToSuggestionButNeverChangesExistingHold",
           prefix+"core.guardian.GuardianAdaptiveRecommendationTest#staleMissingUncertainAndCrossAccountRowsNeverProduceSuggestions"}
expected|={prefix+"novaos2.OwnerAcceptanceTest#"+m for m in ["originalIndicesStayBoundToExactOwnerChecks","filteredViewNeverChangesPersistedIndices","build107ChecksAppendStableIdsAndDefaultToUntested","resetUntestedRemovesOnlyTheSelectedSavedOutcome","completeReportIncludesEachStableIdAndNeverInventsPass"]}
expected.add(prefix+"launcher.WhatsUpConversationsTest#localInsightsUseOnlyReviewedExcerptsAndKeepThreatWordingSeparate")
expected|=set(["uk.co.traynor.privategallery.core.camera.CameraExposurePolicyTest#onlyActualFiniteRangesAreAvailable","uk.co.traynor.privategallery.core.camera.CameraExposurePolicyTest#everyCaptureAuthorityConditionIsRequired","uk.co.traynor.privategallery.core.photointelligence.PhotoIntelligenceFoundationTest#authenticatedReviewSelection","uk.co.traynor.privategallery.core.photointelligence.PhotoIntelligenceFoundationTest#candidateScoringAndPreprocessing","uk.co.traynor.privategallery.core.photointelligence.PhotoIntelligenceFoundationTest#authorityBoundInferenceBoundary","uk.co.traynor.privategallery.core.photointelligence.PhotoIntelligenceFoundationTest#immutableModelAssetPins","uk.co.traynor.privategallery.core.photointelligence.PhotoIntelligenceFoundationTest#boundedAsciiTokenization","uk.co.traynor.privategallery.core.photointelligence.PhotoIntelligenceFoundationTest#reviewPresentationDoesNotAuthorizeTransfers","uk.co.traynor.privategallery.core.photointelligence.PhotoIntelligenceFoundationTest#foregroundReviewLifecycleAndCloseRace","uk.co.traynor.privategallery.core.photointelligence.PhotoIntelligenceFoundationTest#reviewSourceRevisionAdmission","uk.co.traynor.privategallery.home2.NovaReminderScheduleTest#calendarKeepsLocalHourAcrossDstAndSkipsExceptions","uk.co.traynor.privategallery.home2.NovaReminderScheduleTest#taskFollowsCurrentZoneAndDoesNotRepeatWithoutANewTask","uk.co.traynor.privategallery.home2.NovaReminderScheduleTest#monthlyRecurrenceRetainsOriginalDayAndLeadMayCrossMidnight","uk.co.traynor.privategallery.home2.NovaReminderScheduleTest#persistentTaskWaitsUntilDueAndSurvivesDuplicateDispatch","uk.co.traynor.privategallery.home2.NovaReminderScheduleTest#existingOneShotAndCalendarDoNotBecomePersistent","uk.co.traynor.privategallery.launcher.WhatsUpLinkPolicyTest#onlyBoundedExplicitHttpsLinks","uk.co.traynor.privategallery.launcher.WhatsUpLinkPolicyTest#noChangedOrUnapprovedSource","uk.co.traynor.privategallery.launcher.WhatsUpLinkPolicyTest#dnsMustNotReachPrivateOrSpecialAddresses","uk.co.traynor.privategallery.launcher.WhatsUpLinkReaderTest#parsersMustAgreeOnHttpsOrigin","uk.co.traynor.privategallery.launcher.WhatsUpLinkReaderTest#deniedOrInvalidRequestNeverTouchesTransport","uk.co.traynor.privategallery.launcher.WhatsUpLinkReaderTest#sourceRevocationDiscardsResultAndAuthorizedRequestReturnsIt","uk.co.traynor.privategallery.launcher.WhatsUpLinkReaderTest#readerDisposalCancelsInFlightTransport","uk.co.traynor.privategallery.core.guardian.AdaptiveGuardianActionPolicyTest#ownerApprovalIsExactOnceOnlyAndCannotBroadenScope","uk.co.traynor.privategallery.core.guardian.AdaptiveGuardianAutomationConsentTest#consentNeverEscalatesOrCrossesProfilesAndIsSingleUse","uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicyTest#explicitGatePrecedesMessageRead","uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicyTest#literalBoundedSuggestionIsNotAParsedDueDate"])
expected|=set(["uk.co.traynor.privategallery.launcher.WhatsUpConversationsTest#explicitLocalReassessmentAdmitsExactLegacyPersonButNeverInheritsTrust","uk.co.traynor.privategallery.core.camera.PhotoCropTest#choicesAreExplicitAndRotateWithTheDisplay","uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseScopeTest#onlyExactVerifiedMainRowsArePausedUntilExpiry","uk.co.traynor.privategallery.core.vault.PhoneTransferStatusPolicyTest#countsStayInTheirOriginalAuthenticatedGalleryLease"])
expected.update(["uk.co.traynor.privategallery.core.camera.CameraZoomPolicyTest#invalidOrFixedRangesNeverOfferAdjustments","uk.co.traynor.privategallery.core.camera.CameraZoomPolicyTest#staleOrUnauthorizedObserverCannotUpdateZoom","uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseScopeTest#launcherGateRequiresSeparateOptInAndVerifiedPersonalTarget","uk.co.traynor.privategallery.core.companion.CompanionDockPolicyTest#swapsOnlyWithDeliberateInwardMotion"])
expected.update(["uk.co.traynor.privategallery.core.photointelligence.PhotoIntelligenceFoundationTest#vaultReviewIsReadOnly","uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseScopeTest#quietNovaNoticeRequiresSeparateOptInAndExactMainRow","uk.co.traynor.privategallery.home2.SanctuaryChallengeRulesTest#manualExitProofRequiresAllStepsExactAttemptAndLiveSession","uk.co.traynor.privategallery.core.gallery.DeviceThumbnailEpochTest#oldDecodeCannotRepopulateRetiredCache","uk.co.traynor.privategallery.core.gallery.DeviceThumbnailEpochTest#retirementAlsoInvalidatesOutstandingCacheHits"])
found=set()
for path in pathlib.Path("app/build/test-results/testDebugUnitTest").glob("TEST-*.xml"):
    for case in ET.parse(path).getroot().iter("testcase"):
        name=case.attrib["classname"]+"#"+case.attrib["name"]
        assert not any(c.tag in ("failure","error") for c in case),name
        if not any(c.tag=="skipped" for c in case):
            found.add(name)
assert expected<=found, sorted(expected-found)
print("Verified required JVM test inventory:",len(expected),"executed:",len(found))
PYJVM
    fi
    exit "$status"
    ;;
  android)
    bash scripts/verify_android17_device.sh "$evidence"
    sha256sum --check "$evidence/debug-apks.sha256"
    # authenticatedDraftRequiresSaveAndPersistsThroughExistingTaskStore requires isolated debug Test Edition identity.
    # Separate mandatory exact-variant verification; never mark assumption skip as passed.
    cases="uk.co.traynor.privategallery.intelligence.IntelligenceIncomingUiTest#coverIncomingBriefingHasNoFakeProgressOrActions,uk.co.traynor.privategallery.intelligence.IntelligenceIncomingUiTest#innerProtectedIncomingBriefingHasNoFakeProgressOrActions,uk.co.traynor.privategallery.launcher.LauncherFolderPreview107UiTest#coverFolderPreviewKeepsEveryBadgeWithinTheOuterMask,uk.co.traynor.privategallery.launcher.LauncherFolderPreview107UiTest#innerFolderPreviewKeepsEveryBadgeWithinTheOuterMask,uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#defaultsOffAndPermissionLossDestroysExpandedState,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#brandedAuthenticationSearchAndAccountFilters,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#launcherOpensSecureLocalConversationsAndWithholdsHeldText,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#coverDrivingHidesEditingAndFinishingPersistsTheShift,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#coverMissingTrackerExplainsUnavailableSourceAndOffersNoUnboundWidget,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#coverDrivingKeepsLargeAppShortcutsSeparateFromParkedTools,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#coverDrivingCategoriesAndExplicitParkedHandoffWithoutGps,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#compactCoverDrivingFitsEveryShortcut,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#innerDrivingFitsEveryShortcut,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#landscapeDrivingFitsEveryShortcut,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#accessibleDrivingKeepsEmergencyPhoneReachableWithLargeText,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#innerScheduledWorkingShiftStartsOnceWithoutDriving,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#coverVehicleSettingsMaskIdentifierAndUseAProtectedChooser,uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#exportReportsStagesInOrderAndDoesNotPublishSuccessUntilVerified,uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#exportStageVerificationFailureNeverReachesRecording,uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#exportRetiredAccessStopsBeforeDestinationWrite,uk.co.traynor.privategallery.home2.CompanionReminder107UiTest#routeCarriesNoPrivatePayload,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#novaModeRequiresExplicitConsentAndRetainsReader,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#guardianLocalInsightsReviewASelectedExcerptAndItsFollowUp,uk.co.traynor.privategallery.GalleryExternalEditRecovery107Test#explicitGalleryRecoveryKeepsDismissedReceiptAndChecksOriginSpace,uk.co.traynor.privategallery.core.guardian.GuardianGuardedAtomicWriteTest#denialAtEveryGuardPreservesExactPreviousBytes,uk.co.traynor.privategallery.core.home2.CompanionReminderBackup107Test#existingAndNewPrimaryTasksValidateAndPortableSnapshotPreservesOptIn,uk.co.traynor.privategallery.core.home2.CompanionReminderBackup107Test#persistentReminderMustBePrimaryBooleanWithDueDateAndTime,uk.co.traynor.privategallery.launcher.GuardianAdaptiveActionUiTest#exactMessageNeedsSecondTapAndRevocationPreventsHandoff,uk.co.traynor.privategallery.launcher.GuardianAdaptiveActionUiTest#widerScopeCanOnlyRequestExistingControls,uk.co.traynor.privategallery.launcher.LauncherWarmArtworkTest#exactWarmPersonalArtworkStartsWithCachedBitmap,uk.co.traynor.privategallery.launcher.LauncherWarmArtworkTest#changedRevisionOrDensityStartsWithoutStaleArtwork,uk.co.traynor.privategallery.launcher.LauncherWarmArtworkTest#profileKeysAndMalformedPersonalCollisionNeverSeedPersonalArtwork,uk.co.traynor.privategallery.launcher.LauncherWarmArtworkTest#zeroRevisionNeverSeedsEvenIfThatKeyHasCachedArtwork,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#coverFiveSecondHoldTogglesRepeatLensWithoutReplacingNormalHomeGestures,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#foldFiveSecondHoldTogglesRepeatLensWithoutReplacingNormalHomeGestures,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#coverLensRetiresOnPrivacyRevocationAndSanctuaryWithoutAutomaticRearm,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#foldLensRetiresOnPauseWithoutAutomaticRearm,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#coverHoldRejectsMovementAndSecondPointerAndBackAlwaysExits,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#foldSecureWindowRefusesRepeatLensActivation,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#webLinkConsentNeverOpensHiddenOrCoolingMessage,uk.co.traynor.privategallery.ui.CameraWaveE107UiTest#compensationIsDiscreteAndDisabledAtLimitsAndDuringCapture,uk.co.traynor.privategallery.ui.CameraWaveE107UiTest#modeStripSwipesWithoutCaptureAndDisablesChangesWhileBusy,uk.co.traynor.privategallery.core.home2.Home2IntegrationTest#androidCalendarVisibilityPersistsOnlyInsideAuthenticatedPrimary,uk.co.traynor.privategallery.core.home2.Home2IntegrationTest#androidCalendarVisibilityDeniesHiddenAndRetiredAuthority,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverNovaLensArmsFromGesturesAndDismissesOnRelease,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#foldNovaLensDrawsTheNativeSurfaceAndDismissesOnRelease,uk.co.traynor.privategallery.core.camera.CameraHardwareTest#primarySquareJpeg,uk.co.traynor.privategallery.core.camera.CameraHardwareTest#hiddenWideJpeg,uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#armRequiresSecondTapAndFreshPermission,uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#activePauseCanBeCancelledAndDoesNotClaimAppBlocking,uk.co.traynor.privategallery.ui.CameraWaveE107UiTest#savedPhotoCropChoiceIsExplicitAndCannotChangeDuringCapture,uk.co.traynor.privategallery.ui.GalleryTransferScope107UiTest#destinationSwitchClearsOldSelectionAndDoesNotPresentStaleTransferResult,uk.co.traynor.privategallery.core.guardian.CompanionReminderSource107Test#exactLowRiskSourceRetiresOnConcealmentOwnerWarningOrHold,uk.co.traynor.privategallery.core.guardian.CompanionReminderSource107Test#metadataGateRejectsUnknownPartialPreviouslyProtectedAndHistory,uk.co.traynor.privategallery.launcher.CompanionReminderReview107UiTest#ownerMustRequestReviewThenExplicitlyOpenBlankRoute,uk.co.traynor.privategallery.ui.CameraCapability107UiTest#visibleZoomShowsReportedValueAndDoesNotInventAlternates,uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#launcherRestrictionNeverImplicitAndHasSeparateConsent,uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#inwardSwipeMovesOnceWithoutRoutingAndTapStillOpens,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#novaTextGesturesSelectOnlyReadableMessages,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#hiddenOriginalIsReadOnlyAndOldEpochCannotReviewAfterUnlock,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#primaryReviewRequiresSeparateCurrentAuthentication,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultReadOnlyReviewUiTest#hiddenVaultReviewHasNoSelectionOrTransferActions,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultReadOnlyReviewUiTest#primaryVaultReviewClosesWhenSeparateAuthorityRevoked,uk.co.traynor.privategallery.launcher.GuardianQuietMainNoticeTest#privateAndPublicViewsHaveOnlyGenericText,uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#quietNovaNoticeConsentIsIndependentAndOffByDefault,uk.co.traynor.privategallery.launcher.LauncherSanctuaryControls70Test#coverEarlyExitRequiresConfiguredHoldAndFinalConfirmation,uk.co.traynor.privategallery.launcher.LauncherSanctuaryControls70Test#innerExpiryRetiresAnOpenManualExitWithoutReportingEarlyEnd,uk.co.traynor.privategallery.DeviceThumbnail107UiTest#staleTileCallbackCannotReplaceNewTilePreview"
    status=0
    ./gradlew connectedDebugAndroidTest "${gradle_args[@]}" --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process "-Pandroid.testInstrumentationRunnerArguments.class=$cases" || status=$?
    printf '%s\n' "$status" > "$evidence/android-exit.txt"
    sha256sum --check "$evidence/debug-apks.sha256"
    if [[ "$status" == 0 ]]; then
      python3 - "$cases" <<'PYVERIFY'
import sys, pathlib, xml.etree.ElementTree as ET
expected=set(sys.argv[1].split(","))
found=[]
for path in pathlib.Path("app/build/outputs/androidTest-results/connected/debug").rglob("TEST-*.xml"):
    for case in ET.parse(path).getroot().iter("testcase"):
        name=case.attrib["classname"]+"#"+case.attrib["name"]
        assert not any(c.tag in ("failure","error","skipped") for c in case),name
        found.append(name)
assert set(found)==expected and len(found)==len(expected), (sorted(expected-set(found)),sorted(set(found)-expected),len(found))
print("Verified exact Android test inventory:",len(found))
PYVERIFY
    fi
    exit "$status"
    ;;
  *) exit 2 ;;
esac
