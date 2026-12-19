#!/usr/bin/env bash
set -euo pipefail
red=0e3a299719fae6c86b78179d0b9cd94018cf4024
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
source=57e7e70154d576d02a2429efdb2683950cdd99a5
launcher=9d88856ca0c39dc565e002f32c23447b137ab204
branch=refs/heads/diagnostic/novaos107-integrated-check-v2-once
workflow=.github/workflows/novaos107-integrated-check-v2.yml
helper=.github/scripts/novaos107_integrated_check_v2.sh
inventory=.github/scripts/novaos107_integrated_paths_v2.txt
evidence=focused-evidence
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD^)" == "$source" && "$(git rev-parse "$source^{tree}")" == "20c157e7b70e477f496209717f6f8670fc9ead66" ]]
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
    ./gradlew assembleDebug assembleDebugAndroidTest compileDebugUnitTestKotlin "${gradle_args[@]}"
    sha256sum "$app" "$testapk" > "$evidence/debug-apks.sha256"
    ;;
  jvm)
    status=0
    ./gradlew testDebugUnitTest "${gradle_args[@]}" \
      --tests 'uk.co.traynor.privategallery.intelligence.IntelligenceCloudTest' \
      --tests 'uk.co.traynor.privategallery.core.brain.CloudTeacherProtocolTest' \
      --tests 'uk.co.traynor.privategallery.core.companion.*' \
      --tests 'uk.co.traynor.privategallery.core.photointelligence.*' \
      --tests 'uk.co.traynor.privategallery.core.guardian.*' \
      --tests 'uk.co.traynor.privategallery.novaos2.working.*' \
      --tests 'uk.co.traynor.privategallery.novaos2.OwnerAcceptanceTest' \
      --tests 'uk.co.traynor.privategallery.launcher.WhatsUpConversationsTest' || status=$?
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
    cases="uk.co.traynor.privategallery.intelligence.IntelligenceIncomingUiTest#coverIncomingBriefingHasNoFakeProgressOrActions,uk.co.traynor.privategallery.intelligence.IntelligenceIncomingUiTest#innerProtectedIncomingBriefingHasNoFakeProgressOrActions,uk.co.traynor.privategallery.launcher.LauncherFolderPreview107UiTest#coverFolderPreviewKeepsEveryBadgeWithinTheOuterMask,uk.co.traynor.privategallery.launcher.LauncherFolderPreview107UiTest#innerFolderPreviewKeepsEveryBadgeWithinTheOuterMask,uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#defaultsOffAndPermissionLossDestroysExpandedState,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#brandedAuthenticationSearchAndAccountFilters,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#launcherOpensSecureLocalConversationsAndWithholdsHeldText,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#coverDrivingHidesEditingAndFinishingPersistsTheShift,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#coverMissingTrackerExplainsUnavailableSourceAndOffersNoUnboundWidget,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#coverDrivingKeepsLargeAppShortcutsSeparateFromParkedTools,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#coverDrivingCategoriesAndExplicitParkedHandoffWithoutGps,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#compactCoverDrivingFitsEveryShortcut,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#innerDrivingFitsEveryShortcut,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#landscapeDrivingFitsEveryShortcut,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#accessibleDrivingKeepsEmergencyPhoneReachableWithLargeText,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#innerScheduledWorkingShiftStartsOnceWithoutDriving,uk.co.traynor.privategallery.novaos2.working.WorkingModeUiTest#coverVehicleSettingsMaskIdentifierAndUseAProtectedChooser,uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#exportReportsStagesInOrderAndDoesNotPublishSuccessUntilVerified,uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#exportStageVerificationFailureNeverReachesRecording,uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#exportRetiredAccessStopsBeforeDestinationWrite,uk.co.traynor.privategallery.home2.CompanionReminder107UiTest#routeCarriesNoPrivatePayload,uk.co.traynor.privategallery.home2.CompanionReminder107UiTest#authenticatedDraftRequiresSaveAndPersistsThroughExistingTaskStore,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#novaModeRequiresExplicitConsentAndRetainsReader,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#guardianLocalInsightsReviewASelectedExcerptAndItsFollowUp"
    status=0
    ./gradlew connectedDebugAndroidTest "${gradle_args[@]}" "-Pandroid.testInstrumentationRunnerArguments.class=$cases" || status=$?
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
