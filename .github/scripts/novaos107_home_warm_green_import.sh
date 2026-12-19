#!/usr/bin/env bash
set -euo pipefail
source=c1965ef1c0284dcc9d87ba5e9431cd53a6aff503
prior=a824b0a4c1dde70f9ed809f9a3721035fe051c91
red=e9fc84bd0153ade0cc0ceefb73d19f01112f4d03
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
branch=refs/heads/diagnostic/novaos107-home-warm-green-import-once
workflow=.github/workflows/novaos107-home-warm-green-import.yml
helper=.github/scripts/novaos107_home_warm_green_import.sh
evidence=home-warm-evidence
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD^^)" == "$source" && "$(git rev-parse "$source^")" == "$prior" && "$(git rev-parse "$prior^")" == "$red" && "$(git rev-parse "$red^")" == "$baseline" ]]
  [[ "$(git show -s --format=%P HEAD)" == "$(git rev-parse HEAD^)" && "$(git show -s --format=%P HEAD^)" == "$source" && "$(git show -s --format=%P "$source")" == "$prior" && "$(git show -s --format=%P "$prior")" == "$red" && "$(git show -s --format=%P "$red")" == "$baseline" ]]
  [[ "$(git diff --name-only "$source" HEAD)" == "$(printf '%s\n' "$helper" "$workflow" | sort)" ]]
  [[ "$(git diff --name-only "$source" HEAD^)" == "$helper" ]]
  [[ "$(git diff --name-only HEAD^ HEAD)" == "$workflow" ]]
  [[ "$(git diff --name-only "$red" "$source")" == "app/src/main/java/uk/co/traynor/privategallery/launcher/LauncherAppDirectory.kt" ]]
  [[ "$(git rev-parse "$source:app/src/main/java/uk/co/traynor/privategallery/launcher/LauncherAppDirectory.kt")" == 525be45d27b650c4ed0de183ce20599b2a370cb7 ]]
  [[ "$(git diff --name-only "$baseline" "$red")" == "$(printf '%s\n'     app/src/androidTest/java/uk/co/traynor/privategallery/launcher/LauncherWarmArtworkTest.kt app/src/main/java/uk/co/traynor/privategallery/launcher/LauncherAppDirectory.kt docs/novaos2/BUILD107_HOME_RETURN_DIAGNOSIS.md | sort)" ]]
  [[ -z "$(git status --porcelain --untracked-files=no)" ]]
  python3 - "$(git rev-parse HEAD^)" "$branch" <<'PY'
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
case "${1:?}" in
  guard)
    printf 'run=%s\nattempt=%s\nsource=%s\ncorrected=%s\nred=%s\nproduction=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$red" "$baseline" > "$evidence/provenance.txt"
    git rev-parse HEAD^{tree} "$source^{tree}" "$red^{tree}" "$baseline^{tree}" >> "$evidence/provenance.txt"
    sha256sum "$helper" "$workflow" >> "$evidence/provenance.txt"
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
    ./gradlew assembleDebug assembleDebugAndroidTest "${gradle_args[@]}"
    sha256sum "$app" "$testapk" > "$evidence/debug-apks.sha256"
    ;;
  android)
    bash scripts/verify_android17_device.sh "$evidence"
    sha256sum --check "$evidence/debug-apks.sha256"
    cases="uk.co.traynor.privategallery.launcher.LauncherWarmArtworkTest#exactWarmPersonalArtworkStartsWithCachedBitmap,uk.co.traynor.privategallery.launcher.LauncherWarmArtworkTest#changedRevisionOrDensityStartsWithoutStaleArtwork,uk.co.traynor.privategallery.launcher.LauncherWarmArtworkTest#profileKeysAndMalformedPersonalCollisionNeverSeedPersonalArtwork,uk.co.traynor.privategallery.launcher.LauncherWarmArtworkTest#zeroRevisionNeverSeedsEvenIfThatKeyHasCachedArtwork,uk.co.traynor.privategallery.launcher.LauncherLibrary73UiTest#iconArtworkPreservesIntrinsicAspectAndNativeAdaptiveMask,uk.co.traynor.privategallery.launcher.LauncherLibrary73UiTest#coverLaunchesTopIconAndOpensGroupForRemainingApps,uk.co.traynor.privategallery.launcher.LauncherLibrary73UiTest#coverShowsPinsAndTrackingStatusWhenRecentsAreOff,uk.co.traynor.privategallery.launcher.LauncherLibrary73UiTest#innerUsesAtLeastThreeColumns,uk.co.traynor.privategallery.launcher.LauncherLibrary73UiTest#coverDragsFromLibraryToHomeAndKeepsTheDrawer,uk.co.traynor.privategallery.launcher.LauncherLibrary73UiTest#coverFocusedSearchShowsAlphabeticalListAndJumpsByLetter,uk.co.traynor.privategallery.launcher.LauncherLibrary73UiTest#coverRanksXFirstAndSubmitsTheBestAllowedSearchResult,uk.co.traynor.privategallery.launcher.LauncherLibrary73UiTest#coverExpandedOtherCategoryRendersLargeCollectionLazily,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverChristmasPaletteLeavesTheWorkspaceIntact,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#foldChristmasPaletteLeavesTheWorkspaceIntact,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverGuardianIsLeftOfHomeAndDoesNotExposeAnInboxOrDock,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#foldGuardianDisplaysTheRealPanicSnapshotAndCanBeDisabled,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#landscapeGuardianRemainsReachableWithLargeText,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverSwipesAcrossEveryHomePageBeforeLibraryAndBack,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#foldSwipesBetweenItsLastHomePageAndLibrary,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverBackLeavesLibraryForLastHomePageAndDrawerStillOpens,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverDrawerShortcutOpensPagerLibraryAndBackReturnsToDrawer,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverDragsFromTrailingLibraryOntoLastHomePage,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverHomeVerticalGesturesStillOpenDrawerAndWorkspace,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverNotificationSwipeFromHomeHeaderKeepsHorizontalGuardianNavigation,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverNovaLensArmsFromGesturesAndDismissesOnRelease,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#foldNovaLensDrawsTheNativeSurfaceAndDismissesOnRelease,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverDockRemainsStationaryDuringAndAfterSwipeAndLibraryScroll,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverDrawerReturnRevealsDockOverMultipleFrames,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverLibraryHonorsSavedDockVisibilityWithoutShowingItInDrawer,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#foldNativeArtworkScalesAcrossAllSizesAndKeepsAppLaunchWorking,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverDockLockKeepsNormalLaunchAndBlocksLayoutEdits,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverSanctuaryHidesOnlyRestrictedProfileAndRestoresItsSlots,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverProtectedCardAtLargeTextShowsDeadlineWithoutPreview,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#foldProtectedCardAtLargeTextShowsDeadlineWithoutPreview,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#conversationTrainingCardRequiresReviewAndConcealsHeldText"
    status=0
    ./gradlew connectedDebugAndroidTest "${gradle_args[@]}" "-Pandroid.testInstrumentationRunnerArguments.class=$cases" || status=$?
    printf '%s\n' "$status" > "$evidence/android-exit.txt"
    sha256sum --check "$evidence/debug-apks.sha256"
    [[ "$status" == 0 ]] || exit "$status"
    python3 - "$cases" "$evidence/diagnostic-receipt.json" <<'PYVERIFY'
import json,pathlib,sys,xml.etree.ElementTree as ET
expected=set(sys.argv[1].split(","))
found=[]
for p in pathlib.Path("app/build/outputs/androidTest-results/connected/debug").rglob("TEST-*.xml"):
    for case in ET.parse(p).getroot().iter("testcase"):
        name=case.attrib["classname"]+"#"+case.attrib["name"]
        assert not any(c.tag in ("failure","error","skipped") for c in case),name
        found.append(name)
assert len(expected)==35 and len(found)==35 and set(found)==expected, (sorted(expected-set(found)),sorted(set(found)-expected),len(found))
pathlib.Path(sys.argv[2]).write_text(json.dumps({"test_count":len(found),"tests":sorted(found),"result":"pass"},indent=2)+"\n")
print("Verified exact Android test inventory:",len(found))
PYVERIFY
    ;;
  *) exit 2 ;;
esac
