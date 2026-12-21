#!/usr/bin/env bash
set -euo pipefail
unset PYTHONOPTIMIZE GH_TOKEN GITHUB_TOKEN
umask 077
[[ "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:-}" == 1374324372 && "${GITHUB_ACTOR_ID:-}" == 16270479 && "${RUNNER_ENVIRONMENT:-}" == github-hosted && "${GITHUB_REF:-}" == refs/heads/diagnostic/novaos107-synthetic-integrated-v6-permission-checked-once && "${GITHUB_EVENT_NAME:-}" == push && "${GITHUB_RUN_ATTEMPT:-}" == 1 ]]
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
[[ -z "${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_STORE_FILE:-}${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_STORE_PASSWORD:-}${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_KEY_ALIAS:-}${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_KEY_PASSWORD:-}${PRIVATE_GALLERY_STORE_FILE:-}${PRIVATE_GALLERY_STORE_PASSWORD:-}${PRIVATE_GALLERY_KEY_ALIAS:-}${PRIVATE_GALLERY_KEY_PASSWORD:-}" ]]
[[ ! -e app/build/outputs/apk/syntheticProbe && ! -e app/build/outputs/apk/androidTest/syntheticProbe ]]
out="${RUNNER_TEMP:?}/nova107-synthetic-receipt"
[[ ! -e "$out" && ! -L "$out" ]]
mkdir -m 700 "$out"
scratch=$(mktemp -d "$RUNNER_TEMP/nova107-synthetic-sign.XXXXXXXX")
success=false
trap 'rm -rf -- "$scratch" app/build/outputs/apk/syntheticProbe app/build/outputs/apk/androidTest/syntheticProbe; if [[ "$success" != true ]]; then rm -rf -- "$out"; fi' EXIT
fail() { printf '%s\n' "Synthetic diagnostic gate failed: $1" >&2; exit 1; }
params=(-PnovaosSynthetic107=true --init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --console=plain --max-workers=2 '-Dorg.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8' -Pkotlin.compiler.execution.strategy=in-process)
./gradlew :app:tasks --all "${params[@]}" >"$RUNNER_TEMP/nova107-synthetic-tasks.txt"
if grep -Eq '^(assembleRelease|assembleRehearsalEdition|assembleDebug|packageRelease|packageRehearsalEdition|packageDebug)( |$)' "$RUNNER_TEMP/nova107-synthetic-tasks.txt"; then exit 1; fi
./gradlew :app:assembleSyntheticProbe :app:assembleSyntheticProbeAndroidTest "${params[@]}"
printf "%s\n" "Synthetic APK assembly completed; checking exact output inventory."
shopt -s nullglob
apps=(app/build/outputs/apk/syntheticProbe/*.apk)
tests=(app/build/outputs/apk/androidTest/syntheticProbe/*.apk)
printf 'Synthetic assembled APK counts app=%s test=%s\n' "${#apps[@]}" "${#tests[@]}"
[[ "${#apps[@]}" == 1 && "${#tests[@]}" == 1 ]] || fail "expected exactly one app and test APK"
[[ -f "${apps[0]}" && ! -L "${apps[0]}" && -f "${tests[0]}" && ! -L "${tests[0]}" ]] || fail "nonregular APK output"
tools="$ANDROID_HOME/build-tools/36.0.0"
export NOVA_SYNTHETIC_KEY_PASS="$(openssl rand -hex 32)"
keytool -genkeypair -noprompt -storetype PKCS12 -keystore "$scratch/test.p12" -storepass:env NOVA_SYNTHETIC_KEY_PASS -alias nova-synthetic -keyalg RSA -keysize 3072 -validity 3650 -dname "CN=NovaOS Synthetic 107 Disposable Debug" >/dev/null 2>&1 || fail "ephemeral test key generation"
expected=$(keytool -exportcert -keystore "$scratch/test.p12" -storepass:env NOVA_SYNTHETIC_KEY_PASS -alias nova-synthetic | sha256sum | cut -d' ' -f1)
[[ "$expected" =~ ^[0-9a-f]{64}$ ]] || fail "ephemeral certificate fingerprint"
for label in app test; do
  if [[ "$label" == app ]]; then src="${apps[0]}"; else src="${tests[0]}"; fi
  "$tools/zipalign" -P 16 -f 4 "$src" "$scratch/aligned-$label.apk" || fail "alignment $label"
  "$tools/apksigner" sign --ks "$scratch/test.p12" --ks-pass env:NOVA_SYNTHETIC_KEY_PASS --key-pass env:NOVA_SYNTHETIC_KEY_PASS --ks-key-alias nova-synthetic --out "$scratch/$label.apk" "$scratch/aligned-$label.apk" || fail "disposable signing $label"
  "$tools/apksigner" verify --verbose --print-certs "$scratch/$label.apk" || fail "signature verification $label"
done
unset NOVA_SYNTHETIC_KEY_PASS
rm -f -- "$scratch/test.p12"
printf "%s\n" "Exact ephemeral signatures verified; checking package and method isolation."
NOVA_SYNTHETIC_EXPECTED_SIGNER="$expected" python3 -B scripts/run_novaos107_synthetic_probe.py "$scratch/app.apk" "$scratch/test.apk" "$out/receipt.json"
[[ "$(find "$out" -maxdepth 1 -type f | wc -l)" == 1 && -f "$out/receipt.json" ]]
success=true
