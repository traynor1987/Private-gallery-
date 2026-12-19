#!/usr/bin/env bash
set -euo pipefail
source=d3a7ff415dc8c4af638105b7dc39ab90d5303ab5
baseline=57e7e70154d576d02a2429efdb2683950cdd99a5
branch=refs/heads/diagnostic/novaos107-lens-repeat-green-once
workflow=.github/workflows/novaos107-lens-repeat-green.yml
helper=.github/scripts/novaos107_lens_repeat_green.sh
evidence=lens-repeat-evidence
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD^^)" == "$source" && "$(git rev-parse "$source^^^^")" == "$baseline" ]]
  [[ "$(git show -s --format=%P HEAD)" == "$(git rev-parse HEAD^)" && "$(git show -s --format=%P HEAD^)" == "$source" ]]
  [[ "$(git diff --name-only "$source" HEAD)" == "$(printf '%s\n' "$helper" "$workflow" | sort)" ]]
  [[ "$(git diff --name-only "$source" HEAD^)" == "$helper" ]]
  [[ "$(git diff --name-only HEAD^ HEAD)" == "$workflow" ]]
  [[ "$(git diff --name-only "$baseline" "$source")" == "$(printf '%s\n' app/src/androidTest/java/uk/co/traynor/privategallery/launcher/NovaLens107UiTest.kt app/src/main/java/uk/co/traynor/privategallery/launcher/LauncherSettings.kt app/src/main/java/uk/co/traynor/privategallery/launcher/NovaLauncherScreen.kt app/src/main/java/uk/co/traynor/privategallery/launcher/NovaLens.kt | sort)" ]]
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
    printf 'run=%s\nattempt=%s\nsource=%s\ncorrected=%s\nbase=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$baseline" > "$evidence/provenance.txt"
    git rev-parse HEAD^{tree} "$source^{tree}" "$baseline^{tree}" >> "$evidence/provenance.txt"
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
    cases="uk.co.traynor.privategallery.launcher.NovaLens107UiTest#coverFiveSecondHoldTogglesRepeatLensWithoutReplacingNormalHomeGestures,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#foldFiveSecondHoldTogglesRepeatLensWithoutReplacingNormalHomeGestures,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#coverLensRetiresOnPrivacyRevocationAndSanctuaryWithoutAutomaticRearm,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#foldLensRetiresOnPauseWithoutAutomaticRearm,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#coverHoldRejectsMovementAndSecondPointerAndBackAlwaysExits,uk.co.traynor.privategallery.launcher.NovaLens107UiTest#foldSecureWindowRefusesRepeatLensActivation,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverNovaLensArmsFromGesturesAndDismissesOnRelease,uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#foldNovaLensDrawsTheNativeSurfaceAndDismissesOnRelease"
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
assert len(expected)==8 and len(found)==8 and set(found)==expected, (sorted(expected-set(found)),sorted(set(found)-expected),len(found))
pathlib.Path(sys.argv[2]).write_text(json.dumps({"test_count":len(found),"tests":sorted(found),"result":"pass"},indent=2)+"\n")
print("Verified exact Android test inventory:",len(found))
PYVERIFY
    ;;
  *) exit 2 ;;
esac
