#!/usr/bin/env bash
set -euo pipefail
unset PYTHONOPTIMIZE GH_TOKEN GITHUB_TOKEN
umask 077
[[ "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:-}" == 1374324372 && "${GITHUB_ACTOR_ID:-}" == 16270479 && "${RUNNER_ENVIRONMENT:-}" == github-hosted && "${GITHUB_REF:-}" == refs/heads/diagnostic/novaos107-synthetic-integrated-once && "${GITHUB_EVENT_NAME:-}" == push && "${GITHUB_RUN_ATTEMPT:-}" == 1 ]]
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
[[ -z "${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_STORE_FILE:-}${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_STORE_PASSWORD:-}${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_KEY_ALIAS:-}${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_KEY_PASSWORD:-}${PRIVATE_GALLERY_STORE_FILE:-}${PRIVATE_GALLERY_STORE_PASSWORD:-}${PRIVATE_GALLERY_KEY_ALIAS:-}${PRIVATE_GALLERY_KEY_PASSWORD:-}" ]]
[[ ! -e app/build/outputs/apk/syntheticProbe && ! -e app/build/outputs/apk/androidTest/syntheticProbe ]]
out="${RUNNER_TEMP:?}/nova107-synthetic-receipt"
[[ ! -e "$out" && ! -L "$out" ]]
mkdir -m 700 "$out"
debug_key="$HOME/.android/debug.keystore"
[[ ! -e "$debug_key" && ! -L "$debug_key" ]]
success=false
trap 'rm -f -- "$debug_key"; rm -rf -- app/build/outputs/apk/syntheticProbe app/build/outputs/apk/androidTest/syntheticProbe; if [[ "$success" != true ]]; then rm -rf -- "$out"; fi' EXIT
params=(-PnovaosSynthetic107=true --init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --console=plain --max-workers=2 '-Dorg.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8' -Pkotlin.compiler.execution.strategy=in-process)
./gradlew :app:tasks --all "${params[@]}" >"$RUNNER_TEMP/nova107-synthetic-tasks.txt"
if grep -Eq '^(assembleRelease|assembleRehearsalEdition|assembleDebug|packageRelease|packageRehearsalEdition|packageDebug)( |$)' "$RUNNER_TEMP/nova107-synthetic-tasks.txt"; then exit 1; fi
./gradlew :app:assembleSyntheticProbe :app:assembleSyntheticProbeAndroidTest "${params[@]}"
[[ -f "$debug_key" && ! -L "$debug_key" ]]
shopt -s nullglob
apps=(app/build/outputs/apk/syntheticProbe/*.apk)
tests=(app/build/outputs/apk/androidTest/syntheticProbe/*.apk)
[[ "${#apps[@]}" == 1 && "${#tests[@]}" == 1 ]]
python3 -B scripts/run_novaos107_synthetic_probe.py "${apps[0]}" "${tests[0]}" "$out/receipt.json"
[[ "$(find "$out" -maxdepth 1 -type f | wc -l)" == 1 && -f "$out/receipt.json" ]]
success=true
