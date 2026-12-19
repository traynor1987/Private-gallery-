#!/usr/bin/env bash
set -euo pipefail
red=0e3a299719fae6c86b78179d0b9cd94018cf4024
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
source=250837c0c050d546948ab142eeb070a77d2ef1b4
launcher=9d88856ca0c39dc565e002f32c23447b137ab204
branch=refs/heads/diagnostic/novaos107-integrated-check-v13-once
workflow=.github/workflows/novaos107-integrated-check-v13.yml
helper=.github/scripts/novaos107_integrated_check_v13.sh
inventory=.github/scripts/novaos107_integrated_paths_v13.txt
evidence=focused-evidence
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD^)" == "$source" && "$(git rev-parse "$source^{tree}")" == "3987149ee00893e2da9c96ef8138cb9c2b333362" ]]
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
# Diagnostic-only bounded stock HOME health boundary; do not call while fixture runs.
stock_home_diagnostic_preflight() {
    local receipt=$1 launcher=com.google.android.apps.nexuslauncher
    local recovered=false focus power resolved
    mkdir -p "$(dirname "$receipt")"
    [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || return 1
    resolved=$(adb shell cmd package resolve-activity --brief --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME | tr -d '\r')
    [[ "$resolved" == *"$launcher/"* ]] || { printf 'Unexpected HOME resolver\n' > "$receipt"; return 1; }
    adb shell input keyevent KEYCODE_WAKEUP || return 1
    for attempt in {1..30}; do
        focus=$(adb shell dumpsys window displays | tr -d '\r' | awk '/mCurrentFocus=/ { print }') || return 1
        power=$(adb shell dumpsys power | tr -d '\r' | awk '/^[[:space:]]*mWakefulness=/ { print }') || return 1
        printf '%s focus=%s power=%s\n' "$attempt" "$focus" "$power" >> "$receipt"
        if [[ "$focus" == *"Application Not Responding: $launcher}"* && "$recovered" == false ]]; then
            recovered=true
            printf 'bounded stock HOME ANR recovery\n' >> "$receipt"
            adb shell am force-stop --user 0 "$launcher" || return 1
            adb shell am start --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME -p "$launcher" >> "$receipt" || return 1
        elif [[ "$focus" == *'Application Not Responding'* ]]; then
            printf 'unexpected or persistent ANR; no app recovery attempted\n' >> "$receipt"
            return 1
        elif [[ "$focus" == *" u0 $launcher/"* && "$power" == *'mWakefulness=Awake'* ]]; then
            printf 'healthy stock HOME\n' >> "$receipt"
            return 0
        elif ((attempt == 1)); then
            adb shell input keyevent KEYCODE_HOME || return 1
        fi
        sleep 1
    done
    printf 'stock HOME did not become healthy; no keyguard dismissal or data clearance\n' >> "$receipt"
    return 1
}

# Called with the exact ordinary inventory string. Store each Gradle XML outside
# Gradle's replaceable output path before the next batch starts, including failures.
run_ordinary_bounded_batches() {
    local inventory=$1 results="$evidence/ordinary-android-results" group selection status overall=0
    local report=app/build/outputs/androidTest-results/connected/debug
    mkdir -p "$results"
    python3 - "$inventory" "$results" <<'PYBATCH' || return 1
import pathlib,sys
inventory=sys.argv[1].split(",")
out=pathlib.Path(sys.argv[2])
assert len(inventory)==len(set(inventory))
groups={"notes":["uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#listGridAndPaletteNeverSurfaceProtectedNotebookContents"],"companion-photo":["uk.co.traynor.privategallery.core.photointelligence.PhotoReviewHostAuthorityEffectTest#externalAuthorityRetiresHostWithoutRecomposition","uk.co.traynor.privategallery.core.photointelligence.PhotoVaultReadOnlyReviewUiTest#hiddenVaultReviewHasNoSelectionOrTransferActions","uk.co.traynor.privategallery.core.photointelligence.PhotoVaultReadOnlyReviewUiTest#higherScoreFilterKeepsHiddenSelectionsOutOfTransfer","uk.co.traynor.privategallery.core.photointelligence.PhotoVaultReadOnlyReviewUiTest#primaryVaultReviewClosesWhenSeparateAuthorityRevoked","uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#inwardSwipeMovesOnceWithoutRoutingAndTapStillOpens","uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#defaultsOffAndPermissionLossDestroysExpandedState","uk.co.traynor.privategallery.home2.CompanionReminder107UiTest#routeCarriesNoPrivatePayload"],"guardian":["uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#exactOwnerConsentAndLaunchBoundaryKeepFriendsAndPhoneAvailable","uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#confirmedSettingsAndCurrentOwnerAreRequiredAtCommit","uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#staleCancelCannotRevokeNewPermissionButCanCancelSameActivatedGrant","uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#captureAuthorizationLossRetiresArmedConsent","uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#successfulManualSanctuarySupersedesConsentEvenWhenEndedBeforeNextPolicyRead","uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#launchAlreadyAdmittedCompletesBeforeConcurrentActivation","uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#armRequiresSecondTapAndFreshPermission","uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#activePauseCanBeCancelledAndDoesNotClaimAppBlocking","uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#launcherRestrictionNeverImplicitAndHasSeparateConsent","uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#quietNovaNoticeConsentIsIndependentAndOffByDefault","uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#remainingTimeDistinguishesArmedConsentAndActivePauseWithoutExtendingEither","uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#sanctuaryEntryIsNeutralAndOnlyOpensAuthenticatedReview"],"camera-messaging":["uk.co.traynor.privategallery.launcher.NativeHistoryTimelineTest#mixedTimelinePreservesScopeAndRevealRequiresExactOwnerAction","uk.co.traynor.privategallery.ui.CameraFlash107UiTest#visibleTorchReportsActualStateDuringPendingAndDisablesUnknownOrBusy","uk.co.traynor.privategallery.ui.CameraFlash107UiTest#photoFlashIsDescribedAsSettingRatherThanConfirmedLight"]}
assert all(groups.values())
assert sorted(case for group in groups.values() for case in group)==sorted(inventory)
for name,cases in groups.items():
    (out/(name+".selection")).write_text(",".join(cases)+"\n")
PYBATCH
    for group in notes companion-photo guardian camera-messaging; do
        selection=$(cat "$results/$group.selection")
        mkdir -p "$results/$group"
        sha256sum --check "$evidence/debug-apks.sha256" || return 1
        if ! stock_home_diagnostic_preflight "$results/$group/home-health.txt"; then
            printf 'not-executed: unhealthy emulator\n' > "$results/$group/status.txt"
            overall=1
            continue
        fi
        # Remove only generated local reports (not packages or device data).
        rm -rf -- "$report"
        status=0
        ./gradlew connectedDebugAndroidTest "${gradle_args[@]}" --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process "-Pandroid.testInstrumentationRunnerArguments.class=$selection" || status=$?
        printf '%s\n' "$status" > "$results/$group/android-exit.txt"
        adb shell dumpsys window displays | tr -d '\r' | awk '/mCurrentFocus=/ { print }' > "$results/$group/focus-after.txt" || return 1
        sha256sum --check "$evidence/debug-apks.sha256" || return 1
        if [[ -d "$report" ]]; then
            (cd "$report" && find . -type f -name 'TEST-*.xml' -exec cp --parents -- '{}' "$OLDPWD/$results/$group/" \;) || return 1
        else
            status=1
        fi
        # Never retry an executed method or mark failures as pass.
        if ! python3 - "$selection" "$results/$group" <<'PYBATCHVERIFY'
import pathlib,sys,xml.etree.ElementTree as ET
expected=sys.argv[1].split(",")
found=[]
bad=[]
for p in pathlib.Path(sys.argv[2]).rglob("TEST-*.xml"):
    for c in ET.parse(p).getroot().iter("testcase"):
        method=c.attrib["classname"]+"#"+c.attrib["name"]
        found.append(method)
        if any(x.tag in ("failure","error","skipped") for x in c):
            bad.append(method)
assert sorted(found)==sorted(expected),(sorted(set(expected)-set(found)), sorted(set(found)-set(expected)),len(found))
assert not bad,bad
PYBATCHVERIFY
        then status=1; fi
        if ((status!=0)); then overall=1; fi
    done
    printf '%s\n' "$overall" > "$evidence/android-exit.txt"
    # Reconcile all executed methods even after a failure; no duplication/waiver.
    python3 - "$inventory" "$results" <<'PYAGG' || return 1
import pathlib,sys,xml.etree.ElementTree as ET
expected=sys.argv[1].split(",")
found=[]
bad=[]
for p in pathlib.Path(sys.argv[2]).rglob("TEST-*.xml"):
    for c in ET.parse(p).getroot().iter("testcase"):
        method=c.attrib["classname"]+"#"+c.attrib["name"]
        found.append(method)
        if any(x.tag in ("failure","error","skipped") for x in c):
            bad.append(method)
assert sorted(found)==sorted(expected),(sorted(set(expected)-set(found)), sorted(set(found)-set(expected)),len(found))
assert not bad,bad
PYAGG
    return "$overall"
}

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
    sha256sum "$app" "$testapk" > "$evidence/debug-apks.sha256"
    # Ordinary/debug candidate stays model-free; the two model-dependent methods use a separate build.
    python3 - "$app" <<'PYABSENT'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    assert not any(n.startswith("assets/photointelligence/") for n in z.namelist())
PYABSENT
    ;;
  jvm)
    status=0
    ./gradlew testDebugUnitTest "${gradle_args[@]}" -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace \
      --tests 'uk.co.traynor.privategallery.core.camera.CameraFlashPolicyTest.flashRequiresActualVisibleIdleKnownCapability' \
      --tests 'uk.co.traynor.privategallery.core.camera.CameraFlashPolicyTest.staleRequestOrRetiredBindingCannotComplete' \
      --tests 'uk.co.traynor.privategallery.core.photointelligence.PhotoIntelligenceFoundationTest.reviewPresentationDoesNotAuthorizeTransfers' \
      --tests 'uk.co.traynor.privategallery.core.companion.CompanionPolicyTest.requiresEveryCapabilityAndRechecksRoutes' \
      --tests 'uk.co.traynor.privategallery.home2.NovaReminderScheduleTest.snoozeKeepsOriginalDueDateAndReturnsOnlyWhenDelayExpires' \
      --tests 'uk.co.traynor.privategallery.launcher.NativeHistoryTimelineKeyTest.mixedSmsAndMmsSortNewestFirstAndKeepSeparateIds' \
      --tests 'uk.co.traynor.privategallery.launcher.NativeHistoryTimelineKeyTest.equalTimestampsAreDeterministicAndInvalidTimesFailClosed' || status=$?
    printf '%s\n' "$status" > "$evidence/jvm-exit.txt"
    mkdir -p "$evidence/jvm-results"
    if [[ -d app/build/test-results/testDebugUnitTest ]]; then
      cp app/build/test-results/testDebugUnitTest/TEST-*.xml "$evidence/jvm-results/"
    fi
    python3 - <<'PYJVM'
import pathlib,xml.etree.ElementTree as ET
expected=["uk.co.traynor.privategallery.core.camera.CameraFlashPolicyTest#flashRequiresActualVisibleIdleKnownCapability","uk.co.traynor.privategallery.core.camera.CameraFlashPolicyTest#staleRequestOrRetiredBindingCannotComplete","uk.co.traynor.privategallery.core.photointelligence.PhotoIntelligenceFoundationTest#reviewPresentationDoesNotAuthorizeTransfers","uk.co.traynor.privategallery.core.companion.CompanionPolicyTest#requiresEveryCapabilityAndRechecksRoutes","uk.co.traynor.privategallery.home2.NovaReminderScheduleTest#snoozeKeepsOriginalDueDateAndReturnsOnlyWhenDelayExpires","uk.co.traynor.privategallery.launcher.NativeHistoryTimelineKeyTest#mixedSmsAndMmsSortNewestFirstAndKeepSeparateIds","uk.co.traynor.privategallery.launcher.NativeHistoryTimelineKeyTest#equalTimestampsAreDeterministicAndInvalidTimesFailClosed"]
found=[]
for path in pathlib.Path("focused-evidence/jvm-results").glob("TEST-*.xml"):
    for case in ET.parse(path).getroot().iter("testcase"):
        name=case.attrib["classname"]+"#"+case.attrib["name"]
        found.append(name)
        assert not any(c.tag in ("failure","error","skipped") for c in case),name
assert sorted(found)==sorted(expected),(found,expected)
print("Verified exact JVM methods:",len(found))
PYJVM
    exit "$status"
    ;;
  android)
    bash scripts/verify_android17_device.sh "$evidence"
    sha256sum --check "$evidence/debug-apks.sha256"
    # Focused changed-area checks, not a full integration or release pass.
    cases="uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#listGridAndPaletteNeverSurfaceProtectedNotebookContents,uk.co.traynor.privategallery.core.photointelligence.PhotoReviewHostAuthorityEffectTest#externalAuthorityRetiresHostWithoutRecomposition,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultReadOnlyReviewUiTest#hiddenVaultReviewHasNoSelectionOrTransferActions,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultReadOnlyReviewUiTest#higherScoreFilterKeepsHiddenSelectionsOutOfTransfer,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultReadOnlyReviewUiTest#primaryVaultReviewClosesWhenSeparateAuthorityRevoked,uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#inwardSwipeMovesOnceWithoutRoutingAndTapStillOpens,uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#defaultsOffAndPermissionLossDestroysExpandedState,uk.co.traynor.privategallery.home2.CompanionReminder107UiTest#routeCarriesNoPrivatePayload,uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#exactOwnerConsentAndLaunchBoundaryKeepFriendsAndPhoneAvailable,uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#confirmedSettingsAndCurrentOwnerAreRequiredAtCommit,uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#staleCancelCannotRevokeNewPermissionButCanCancelSameActivatedGrant,uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#captureAuthorizationLossRetiresArmedConsent,uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#successfulManualSanctuarySupersedesConsentEvenWhenEndedBeforeNextPolicyRead,uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPauseController107Test#launchAlreadyAdmittedCompletesBeforeConcurrentActivation,uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#armRequiresSecondTapAndFreshPermission,uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#activePauseCanBeCancelledAndDoesNotClaimAppBlocking,uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#launcherRestrictionNeverImplicitAndHasSeparateConsent,uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#quietNovaNoticeConsentIsIndependentAndOffByDefault,uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#remainingTimeDistinguishesArmedConsentAndActivePauseWithoutExtendingEither,uk.co.traynor.privategallery.launcher.GuardianWhatsUpPauseControlsTest#sanctuaryEntryIsNeutralAndOnlyOpensAuthenticatedReview,uk.co.traynor.privategallery.launcher.NativeHistoryTimelineTest#mixedTimelinePreservesScopeAndRevealRequiresExactOwnerAction,uk.co.traynor.privategallery.ui.CameraFlash107UiTest#visibleTorchReportsActualStateDuringPendingAndDisablesUnknownOrBusy,uk.co.traynor.privategallery.ui.CameraFlash107UiTest#photoFlashIsDescribedAsSettingRatherThanConfirmedLight"
    run_ordinary_bounded_batches "$cases"
    ;;
  *) exit 2 ;;
esac

