#!/usr/bin/env bash
set -euo pipefail
red=0e3a299719fae6c86b78179d0b9cd94018cf4024
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
source=60731948e347d250ac76b13d8d1d4dd8aef9d6cf
launcher=9d88856ca0c39dc565e002f32c23447b137ab204
branch=refs/heads/diagnostic/novaos107-integrated-check-v10-once
workflow=.github/workflows/novaos107-integrated-check-v10.yml
helper=.github/scripts/novaos107_integrated_check_v10.sh
inventory=.github/scripts/novaos107_integrated_paths_v10.txt
evidence=focused-evidence
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD^)" == "$source" && "$(git rev-parse "$source^{tree}")" == "eb5b6ffd7ac8028beb048d1f81b7d8ebe4b11cbf" ]]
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
    # Ordinary/debug candidate stays model-free; the two model-dependent methods use a separate build.
    python3 - "$app" <<'PYABSENT'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    assert not any(n.startswith("assets/photointelligence/") for n in z.namelist())
PYABSENT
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
      --tests 'uk.co.traynor.privategallery.core.gallery.GalleryTransferUiLeaseTest' \
      --tests 'uk.co.traynor.privategallery.home2.SanctuaryChallengeRulesTest' \
      --tests 'uk.co.traynor.privategallery.home2.NovaFilesSelectionRevisionTest' \
      --tests 'uk.co.traynor.privategallery.launcher.NovaCapturedDateRangePolicyTest' \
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
expected.update(["uk.co.traynor.privategallery.core.companion.CompanionReminderPolicyTest#notificationReconcileDoesNotGrantPermission","uk.co.traynor.privategallery.core.gallery.GalleryTransferUiLeaseTest#duplicateStartsAndCompletionsNeverMutateCurrentPresentation","uk.co.traynor.privategallery.core.gallery.GalleryTransferUiLeaseTest#retirementAndDisposalRejectOutstandingCallbacks","uk.co.traynor.privategallery.core.guardian.GuardianMessengerDuplicatePolicyTest#requiresEveryIndependentGate","uk.co.traynor.privategallery.core.guardian.GuardianMessengerDuplicatePolicyTest#refusesOtherOrUnresolvedProfiles","uk.co.traynor.privategallery.core.guardian.GuardianMessengerDuplicatePolicyTest#refusesOtherAccountsAndUnprovenConversation"])
expected.update(["uk.co.traynor.privategallery.home2.NovaFilesSelectionRevisionTest#changedProviderObservedIdentityOrMetadataRetiresSelection","uk.co.traynor.privategallery.home2.NovaFilesSelectionRevisionTest#unknownMetadataCannotBeInventedOrTreatedAsKnownRevision","uk.co.traynor.privategallery.core.camera.CameraZoomPolicyTest#continuousRequestsRequireFiniteActualBounds","uk.co.traynor.privategallery.launcher.NovaCapturedDateRangePolicyTest#noFutureReversedOrMissingRangeCanBeApplied","uk.co.traynor.privategallery.launcher.NovaCapturedDateRangePolicyTest#dateLabelsStayUkAndLeapDatesRemainExact"])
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
    cases="uk.co.traynor.privategallery.intelligence.IntelligenceIncomingUiTest#coverIncomingBriefingHasNoFakeProgressOrActions,uk.co.traynor.privategallery.intelligence.IntelligenceIncomingUiTest#innerProtectedIncomingBriefingHasNoFakeProgressOrActions,uk.co.traynor.privategallery.launcher.LauncherFolderPreview107UiTest#coverFolderPreviewKeepsEveryBadgeWithinTheOuterMask,uk.co.traynor.privategallery.launcher.LauncherFolderPreview107UiTest#innerFolderPreviewKeepsEveryBadgeWithinTheOuterMask,uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#defaultsOffAndPermissionLossDestroysExpandedState,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#brandedAuthenticationSearchAndAccountFilters,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#launcherOpensSecureLocalConversationsAndWithholdsHeldText,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#coverDrivingHidesEditingAndFinishingPersistsTheShift,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#coverMissingTrackerExplainsUnavailableSourceAndOffersNoUnboundWidget,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#coverDrivingKeepsLargeAppShortcutsSeparateFromParkedTools,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#coverDrivingCategoriesAndExplicitParkedHandoffWithoutGps,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#compactCoverDrivingFitsEveryShortcut,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#innerDrivingFitsEveryShortcut,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#landscapeDrivingFitsEveryShortcut,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#accessibleDrivingKeepsEmergencyPhoneReachableWithLargeText,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#innerScheduledWorkingShiftStartsOnceWithoutDriving,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#coverVehicleSettingsMaskIdentifierAndUseAProtectedChooser,uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#exportReportsStagesInOrderAndDoesNotPublishSuccessUntilVerified,uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#exportStageVerificationFailureNeverReachesRecording,uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#exportRetiredAccessStopsBeforeDestinationWrite,uk.co.traynor.privategallery.home2.CompanionReminder107UiTest#routeCarriesNoPrivatePayload,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#novaModeRequiresExplicitConsentAndRetainsReader,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#guardianLocalInsightsReviewASelectedExcerptAndItsFollowUp,uk.co.traynor.privategallery.GalleryExternalEditRecovery107Test#explicitGalleryRecoveryKeepsDismissedReceiptAndChecksOriginSpace,uk.co.traynor.privategallery.core.guardian.GuardianGuardedAtomicWriteTest#denialAtEveryGuardPreservesExactPreviousBytes,uk.co.traynor.privategallery.core.home2.CompanionReminderBackup107Test#existingAndNewPrimaryTasksValidateAndPortableSnapshotPreservesOptIn,uk.co.traynor.privategallery.core.home2.CompanionReminderBackup107Test#persistentReminderMustBePrimaryBooleanWithDueDateAndTime,uk.co.traynor.privategallery.launcher.GuardianAdaptiveActionUiTest#exactMessageNeedsSecondTapAndRevocationPreventsHandoff,uk.co.traynor.privategallery.launcher.GuardianAdaptiveActionUiTest#widerScopeCanOnlyRequestExistingControls,uk.co.traynor.privategallery.launcher.LauncherWarmArtworkTest#exactWarmPersonalArtworkStartsWithCachedBitmap,uk.co.traynor.privategallery.launcher.LauncherWarmArtworkTest#changedRevisionOrDensityStartsWithoutStaleArtwork,uk.co.traynor.privategallery.launcher.LauncherWarmArtworkTest#profileKeysAndMalformedPersonalCollisionNeverSeedPersonalArtwork,uk.co.traynor.privategallery.launcher.LauncherWarmArtworkTest#zeroRevisionNeverSeedsEvenIfThatKeyHasCachedArtwork,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#coverFiveSecondHoldTogglesRepeatLensWithoutReplacingNormalHomeGestures,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#foldFiveSecondHoldTogglesRepeatLensWithoutReplacingNormalHomeGestures,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#coverLensRetiresOnPrivacyRevocationAndSanctuaryWithoutAutomaticRearm,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#foldLensRetiresOnPauseWithoutAutomaticRearm,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#coverHoldRejectsMovementAndSecondPointerAndBackAlwaysExits,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#foldSecureWindowRefusesRepeatLensActivation,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#webLinkConsentNeverOpensHiddenOrCoolingMessage,uk.co.traynor.privategallery.ui.CameraWaveE107UiTest#compensationIsDiscreteAndDisabledAtLimitsAndDuringCapture,uk.co.traynor.privategallery.ui.CameraWaveE107UiTest#modeStripSwipesWithoutCaptureAndDisablesChangesWhileBusy,uk.co.traynor.privategallery.core.home2.Home2IntegrationTest#androidCalendarVisibilityPersistsOnlyInsideAuthenticatedPrimary,uk.co.traynor.privategallery.core.home2.Home2IntegrationTest#androidCalendarVisibilityDeniesHiddenAndRetiredAuthority,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverNovaLensArmsFromGesturesAndDismissesOnRelease,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#foldNovaLensDrawsTheNativeSurfaceAndDismissesOnRelease,uk.co.traynor.privategallery.core.camera.CameraHardwareTest#primarySquareJpeg,uk.co.traynor.privategallery.core.camera.CameraHardwareTest#hiddenWideJpeg,uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#armRequiresSecondTapAndFreshPermission,uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#activePauseCanBeCancelledAndDoesNotClaimAppBlocking,uk.co.traynor.privategallery.ui.CameraWaveE107UiTest#savedPhotoCropChoiceIsExplicitAndCannotChangeDuringCapture,uk.co.traynor.privategallery.ui.GalleryTransferScope107UiTest#destinationSwitchClearsOldSelectionAndDoesNotPresentStaleTransferResult,uk.co.traynor.privategallery.core.guardian.CompanionReminderSource107Test#exactLowRiskSourceRetiresOnConcealmentOwnerWarningOrHold,uk.co.traynor.privategallery.core.guardian.CompanionReminderSource107Test#metadataGateRejectsUnknownPartialPreviouslyProtectedAndHistory,uk.co.traynor.privategallery.launcher.CompanionReminderReview107UiTest#ownerMustRequestReviewThenExplicitlyOpenBlankRoute,uk.co.traynor.privategallery.ui.CameraCapability107UiTest#visibleZoomShowsReportedValueAndDoesNotInventAlternates,uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#launcherRestrictionNeverImplicitAndHasSeparateConsent,uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#inwardSwipeMovesOnceWithoutRoutingAndTapStillOpens,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#novaTextGesturesSelectOnlyReadableMessages,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultReadOnlyReviewUiTest#hiddenVaultReviewHasNoSelectionOrTransferActions,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultReadOnlyReviewUiTest#primaryVaultReviewClosesWhenSeparateAuthorityRevoked,uk.co.traynor.privategallery.launcher.GuardianQuietMainNoticeTest#privateAndPublicViewsHaveOnlyGenericText,uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#quietNovaNoticeConsentIsIndependentAndOffByDefault,uk.co.traynor.privategallery.launcher.LauncherSanctuaryControls70Test#coverEarlyExitRequiresConfiguredHoldAndFinalConfirmation,uk.co.traynor.privategallery.launcher.LauncherSanctuaryControls70Test#innerExpiryRetiresAnOpenManualExitWithoutReportingEarlyEnd,uk.co.traynor.privategallery.DeviceThumbnail107UiTest#staleTileCallbackCannotReplaceNewTilePreview,uk.co.traynor.privategallery.home2.CoreWorkspacePicker107UiTest#calendarSelectionAndCancelAreExplicit,uk.co.traynor.privategallery.home2.CoreWorkspacePicker107UiTest#timeSelectionIsExplicitAndRevocationClosesDialog,uk.co.traynor.privategallery.ui.GalleryTransferLease107UiTest#sameNumericIdDifferentUrisBothTransferAndBusyControlsDisable,uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#exactOwnerConsentAndLaunchBoundaryKeepFriendsAndPhoneAvailable,uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#captureAuthorizationLossRetiresArmedConsent,uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#launchAlreadyAdmittedCompletesBeforeConcurrentActivation,uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#notesPalettePersistsEncryptedDraftAndRejectsStaleColourRevision,uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#noteColourBackupSchemaAcceptsOnlyKnownIdsAndLegacyOmission,uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#listGridAndPaletteNeverSurfaceProtectedNotebookContents,uk.co.traynor.privategallery.launcher.GuardianMessengerDuplicateNoticeTest#bothVersionsAreGenericAndProvideNoReplacementOrReplyAction,uk.co.traynor.privategallery.ui.CameraCapability107UiTest#visibleContinuousZoomReportsActualPositionAndDisablesDuringCapture,uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#successfulManualSanctuarySupersedesConsentEvenWhenEndedBeforeNextPolicyRead,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#novaDateRangeDraftUsesUkDatesAndCanBeCancelled"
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
  camera)
    mkdir -p "$evidence/camera-viewport" "$evidence/ordinary-android-results"
    if [[ -d app/build/outputs/androidTest-results/connected/debug ]]; then
      cp -a app/build/outputs/androidTest-results/connected/debug/. "$evidence/ordinary-android-results/"
    fi
    bash scripts/verify_android17_device.sh "$evidence/camera-viewport"
    sha256sum --check "$evidence/debug-apks.sha256"
    adb shell wm size | tr -d '\r' > "$evidence/camera-viewport/original-size.txt"
    adb shell wm density | tr -d '\r' > "$evidence/camera-viewport/original-density.txt"
    orig_size=$(sed -n 's/^Override size: //p' "$evidence/camera-viewport/original-size.txt")
    orig_density=$(sed -n 's/^Override density: //p' "$evidence/camera-viewport/original-density.txt")
    restore_viewport() {
      local rc=$1 restored=0
      trap - EXIT
      set +e
      if [[ -n "$orig_size" ]]; then adb shell wm size "$orig_size" || restored=1; else adb shell wm size reset || restored=1; fi
      if [[ -n "$orig_density" ]]; then adb shell wm density "$orig_density" || restored=1; else adb shell wm density reset || restored=1; fi
      adb shell wm size | tr -d '\r' > "$evidence/camera-viewport/restored-size.txt"
      adb shell wm density | tr -d '\r' > "$evidence/camera-viewport/restored-density.txt"
      cmp -s "$evidence/camera-viewport/original-size.txt" "$evidence/camera-viewport/restored-size.txt" || restored=1
      cmp -s "$evidence/camera-viewport/original-density.txt" "$evidence/camera-viewport/restored-density.txt" || restored=1
      if [[ "$restored" != 0 ]]; then exit 1; fi
      exit "$rc"
    }
    trap 'restore_viewport "$?"' EXIT
    adb shell wm size 1440x1600
    adb shell wm density 160
    ready=0
    for attempt in $(seq 1 30); do
      adb shell am get-config | tr -d '\r' > "$evidence/camera-viewport/active-config.txt"
      if python3 - "$evidence/camera-viewport/active-config.txt" <<'PYGEOM'
import pathlib,re,sys
s=pathlib.Path(sys.argv[1]).read_text()
m=re.search(r'(?:^|-)w(\d+)dp-h(\d+)dp(?:-|\s|$)',s)
assert m and min(map(int,m.groups()))>=1000, s
PYGEOM
      then ready=1; break; fi
      sleep 2
    done
    [[ "$ready" == 1 ]]
    adb shell wm size > "$evidence/camera-viewport/active-size.txt"
    adb shell wm density > "$evidence/camera-viewport/active-density.txt"
    cases="uk.co.traynor.privategallery.ui.CameraPresentationTest#recordingKeepsStopAvailableAndDisablesCameraChanges,uk.co.traynor.privategallery.ui.CameraPresentationTest#saveAndRecoveryStatusStayReadableAndCaptureDisabledOnNarrowPane,uk.co.traynor.privategallery.ui.CameraPresentationTest#countdownPreventsDuplicateShutterInput,uk.co.traynor.privategallery.ui.CameraPresentationTest#portraitDockDoesNotCoverViewfinder,uk.co.traynor.privategallery.ui.CameraPresentationTest#textBoundsCheckRejectsClippingAndTruncationButAcceptsVisibleText,uk.co.traynor.privategallery.ui.CameraPresentationTest#coverPortraitLight,uk.co.traynor.privategallery.ui.CameraPresentationTest#innerPortraitDark,uk.co.traynor.privategallery.ui.CameraPresentationTest#coverLandscapeDarkLargeText,uk.co.traynor.privategallery.ui.CameraPresentationTest#innerLandscapeLightLargeText"
    status=0
    ./gradlew connectedDebugAndroidTest "${gradle_args[@]}" --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process "-Pandroid.testInstrumentationRunnerArguments.class=$cases" || status=$?
    printf '%s\n' "$status" > "$evidence/camera-viewport/android-exit.txt"
    sha256sum --check "$evidence/debug-apks.sha256"
    if [[ "$status" == 0 ]]; then
      python3 - "$cases" <<'PYVERIFYCAM'
import sys,pathlib,xml.etree.ElementTree as ET
expected=set(sys.argv[1].split(","))
found=[]
for path in pathlib.Path("app/build/outputs/androidTest-results/connected/debug").rglob("TEST-*.xml"):
    for case in ET.parse(path).getroot().iter("testcase"):
        name=case.attrib["classname"]+"#"+case.attrib["name"]
        assert not any(c.tag in ("failure","error","skipped") for c in case),name
        found.append(name)
assert set(found)==expected and len(found)==len(expected),(sorted(expected-set(found)),sorted(set(found)-expected),len(found))
print("Verified camera presentation inventory:",len(found))
PYVERIFYCAM
    fi
    exit "$status"
    ;;
  model-build)
    # No production- or rehearsal-edition tasks/properties; candidate bytes never enter source tree.
    # Preserve previous camera XML before the second debug variant overwrites Gradle outputs.
    mkdir -p "$evidence/model-diagnostic" "$evidence/camera-viewport/results"
    if [[ -d app/build/outputs/androidTest-results/connected/debug ]]; then
      find app/build/outputs/androidTest-results/connected/debug -type f -name 'TEST-*.xml' -print0 |
        while IFS= read -r -d '' result; do cp -- "$result" "$evidence/camera-viewport/results/"; done
    fi
    sha256sum --check "$evidence/debug-apks.sha256"
    models="$RUNNER_TEMP/nova-photo-debug-assets"
    bash scripts/photointelligence/prepare_candidate_assets.sh "$models"
    model_args=("${gradle_args[@]}" -PnovaPhotoModelDiagnostic=true "-PnovaPhotoModelDiagnosticAssets=$models")
    bounded_compile=(-Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace)
    ./gradlew assembleDebug assembleDebugAndroidTest "${model_args[@]}" "${bounded_compile[@]}"
    sha256sum "$app" "$testapk" > "$evidence/model-diagnostic/debug-apks.sha256"
    mapfile -t aars < <(find "$HOME/.gradle/caches/modules-2/files-2.1/com.microsoft.onnxruntime/onnxruntime-android/1.22.0" -type f -name 'onnxruntime-android-1.22.0.aar')
    [[ "${#aars[@]}" == 1 ]]
    python3 - "$models/photointelligence" "$app" "${aars[0]}" "$evidence/model-diagnostic/pins.json" <<'PYPHOTO'
import hashlib, json, pathlib, sys, zipfile
root, apk, aar, receipt = map(pathlib.Path, sys.argv[1:])
models = {
    "semantic-uint8.onnx": (24281512, "10921310ddef06557ec1598d1260470a0a4db53f70ffe0deb60b946dcad6d27a"),
    "sensitive.onnx": (6661897, "20cc99a8986320972273253325975203f2a647ca0010a1ac9c869a0dbb9eb77d"),
    "tokenizer.json": (3642073, "6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35"),
}
native = {
    "lib/arm64-v8a/libonnxruntime.so": (18214224, "999ecfdb5b5a13e4097487773b6d71ce8a075408a237daab072e8f5e817bd78e"),
    "lib/arm64-v8a/libonnxruntime4j_jni.so": (100600, "5614bd018cca9031c4dbcfc2a3bece42fae52861a92ff09c4bd2491bd93ac758"),
    "lib/x86_64/libonnxruntime.so": (21880016, "e3e67500ac56271802355bad3a46dcfcb90ce6392d9c4793b5a2c48da0d2a4e9"),
    "lib/x86_64/libonnxruntime4j_jni.so": (90728, "bc96f7f9245dbf66110dccab9394c9283188ce28c4ad6d8ba3dc1ded842b9324"),
}
def identify(stream):
    digest = hashlib.sha256()
    size = 0
    while chunk := stream.read(1024 * 1024):
        digest.update(chunk)
        size += len(chunk)
    return size, digest.hexdigest()
assert {p.name for p in root.iterdir()} == set(models)
with aar.open("rb") as stream:
    aar_size, aar_hash = identify(stream)
assert aar_hash == "04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2"
actual = {}
with zipfile.ZipFile(apk) as z:
    prefix = "assets/photointelligence/"
    actual_names = [x.filename for x in z.infolist() if x.filename.startswith(prefix) and not x.is_dir()]
    expected_names = {prefix + name for name in models}
    assert len(actual_names) == len(expected_names) and set(actual_names) == expected_names
    for name, expected in models.items():
        with (root / name).open("rb") as stream:
            assert identify(stream) == expected, name
        with z.open(prefix + name) as stream:
            assert identify(stream) == expected, name
        actual[prefix + name] = {"bytes": expected[0], "sha256": expected[1]}
    for name, expected in native.items():
        assert z.namelist().count(name) == 1
        with z.open(name) as stream:
            assert identify(stream) == expected, name
        actual[name] = {"bytes": expected[0], "sha256": expected[1]}
receipt.write_text(json.dumps({"release_admitted": False, "diagnostic_only": True,
    "arm64_runtime_verified": False, "apk_assets_and_native": actual,
    "aar": {"bytes": aar_size, "sha256": aar_hash}}, sort_keys=True, indent=2) + "\n")
PYPHOTO
    ;;
  model-android)
    models="$RUNNER_TEMP/nova-photo-debug-assets"
    model_args=("${gradle_args[@]}" -PnovaPhotoModelDiagnostic=true "-PnovaPhotoModelDiagnosticAssets=$models")
    bash scripts/verify_android17_device.sh "$evidence/model-diagnostic"
    sha256sum --check "$evidence/model-diagnostic/debug-apks.sha256"
    cases="uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#hiddenOriginalIsReadOnlyAndOldEpochCannotReviewAfterUnlock,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#primaryReviewRequiresSeparateCurrentAuthentication"
    status=0
    ./gradlew connectedDebugAndroidTest "${model_args[@]}" --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process "-Pandroid.testInstrumentationRunnerArguments.class=$cases" || status=$?
    printf '%s\n' "$status" > "$evidence/model-diagnostic/android-exit.txt"
    sha256sum --check "$evidence/model-diagnostic/debug-apks.sha256"
    if [[ "$status" == 0 ]]; then
      python3 - "$cases" <<'PYMODEL'
import sys, pathlib, xml.etree.ElementTree as ET
expected=set(sys.argv[1].split(","))
found=[]
for path in pathlib.Path("app/build/outputs/androidTest-results/connected/debug").rglob("TEST-*.xml"):
    for case in ET.parse(path).getroot().iter("testcase"):
        name=case.attrib["classname"]+"#"+case.attrib["name"]
        assert not any(c.tag in ("failure","error","skipped") for c in case),name
        found.append(name)
assert set(found)==expected and len(found)==len(expected),(sorted(expected-set(found)),sorted(set(found)-expected),len(found))
print("Verified exact model-required Android test inventory:",len(found))
PYMODEL
    fi
    exit "$status"
    ;;
  *) exit 2 ;;
esac
