#!/usr/bin/env bash
set -euo pipefail
red=0e3a299719fae6c86b78179d0b9cd94018cf4024
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
source=1c2d4fedb96659ea5b682770d0925a9413a7545a
launcher=9d88856ca0c39dc565e002f32c23447b137ab204
branch=refs/heads/diagnostic/novaos107-focused-green-once
workflow=.github/workflows/novaos107-focused-green.yml
helper=.github/scripts/novaos107_focused_green.sh
evidence=focused-evidence
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD^)" == "$source" && "$(git rev-parse "$red^")" == "$baseline" ]]
  [[ "$(git show -s --format=%P HEAD)" == "$source" && "$(git show -s --format=%P "$red")" == "$baseline" ]]
  [[ "$(git diff --name-only "$source" HEAD)" == "$(printf '%s\n' "$helper" "$workflow" | sort)" ]]
  [[ "$(git diff --name-only "$baseline" "$red")" == "$(printf '%s\n'     app/src/androidTest/java/uk/co/traynor/privategallery/intelligence/IntelligenceIncomingUiTest.kt     app/src/androidTest/java/uk/co/traynor/privategallery/launcher/LauncherFolderPreview107UiTest.kt     app/src/test/java/uk/co/traynor/privategallery/intelligence/IntelligenceCloudTest.kt | sort)" ]]
  [[ "$(git rev-parse "$source^")" == "$launcher" && "$(git rev-parse "$launcher^")" == "$red" ]]
  [[ "$(git diff --name-only "$red" "$launcher")" == "$(printf '%s\n' app/src/main/java/uk/co/traynor/privategallery/intelligence/IntelligenceScreen.kt app/src/main/java/uk/co/traynor/privategallery/launcher/NovaLauncherScreen.kt | sort)" ]]
  [[ "$(git diff --name-only "$launcher" "$source")" == "$(printf '%s\n' app/src/main/java/uk/co/traynor/privategallery/intelligence/IntelligenceRequest.kt app/src/test/java/uk/co/traynor/privategallery/intelligence/IntelligenceCloudTest.kt | sort)" ]]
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
    ./gradlew assembleDebug assembleDebugAndroidTest compileDebugUnitTestKotlin "${gradle_args[@]}"
    sha256sum "$app" "$testapk" > "$evidence/debug-apks.sha256"
    ;;
  jvm)
    status=0
    ./gradlew testDebugUnitTest "${gradle_args[@]}" \
      --tests "$jvm_class.oneLedgerIdRejectsChangedApprovedContextButAllowsExactRetry" \
      --tests "$jvm_class.contradictoryProviderChoiceRefusesBeforeCredentialReadOrNetwork" \
      --tests "$jvm_class.choiceLessRetryCannotCrossProviderOnSameOrigin" \
      --tests "$jvm_class.retryBindingDistinguishesExactUnicodeCodeUnitsWithoutNormalisation" || status=$?
    printf '%s\n' "$status" > "$evidence/jvm-exit.txt"
    exit "$status"
    ;;
  android)
    bash scripts/verify_android17_device.sh "$evidence"
    sha256sum --check "$evidence/debug-apks.sha256"
    cases="$android_a#coverIncomingBriefingHasNoFakeProgressOrActions,$android_a#innerProtectedIncomingBriefingHasNoFakeProgressOrActions,$android_b#coverFolderPreviewKeepsEveryBadgeWithinTheOuterMask,$android_b#innerFolderPreviewKeepsEveryBadgeWithinTheOuterMask"
    status=0
    ./gradlew connectedDebugAndroidTest "${gradle_args[@]}" "-Pandroid.testInstrumentationRunnerArguments.class=$cases" || status=$?
    printf '%s\n' "$status" > "$evidence/android-exit.txt"
    sha256sum --check "$evidence/debug-apks.sha256"
    exit "$status"
    ;;
  *) exit 2 ;;
esac
