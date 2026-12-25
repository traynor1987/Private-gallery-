#!/usr/bin/env bash
# Preparation only: separate Test Edition signer, no production tasks or publication.
# Invoke only in a reviewed exact-source isolated workflow. Do not upload the
# installer until run_novaos109_test_edition.py succeeds on the exact signed bytes.
set -euo pipefail
umask 077
[[ $# == 3 ]] || { echo "Usage: $0 local-model-input exact-ort-aar new-private-output"; exit 2; }
[[ "${GITHUB_REPOSITORY:-}" == traynor1987/NovaOS-Test-Delivery && "${GITHUB_REPOSITORY_ID:-}" == 1511445943 && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
root=$(git rev-parse --show-toplevel)
cd "$root"
# Check exact tracked source before importing any repository verification code.
[[ "$(git rev-parse HEAD)" == "${NOVAOS_TEST_SOURCE:?}" ]]
[[ "$(git rev-parse HEAD^{tree})" == "${NOVAOS_TEST_TREE:?}" ]]
[[ -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
[[ -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
unset PYTHONOPTIMIZE
# No key creation, Gradle or external input reads until canonical admission passes.
PYTHONPATH=scripts/photointelligence python3 -B - <<'PYADMISSION'
from pathlib import Path
import json
from stage_packaged_models import admission_pins
admission_pins(json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text()))
PYADMISSION
python3 -B scripts/verify_novaos107_owned_runtime.py gate >/dev/null
[[ -z "${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_STORE_FILE:-}" && -z "${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_STORE_PASSWORD:-}" && -z "${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_KEY_ALIAS:-}" && -z "${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_KEY_PASSWORD:-}" ]]
[[ -z "${PRIVATE_GALLERY_STORE_FILE:-}" && -z "${PRIVATE_GALLERY_STORE_PASSWORD:-}" && -z "${PRIVATE_GALLERY_KEY_ALIAS:-}" && -z "${PRIVATE_GALLERY_KEY_PASSWORD:-}" ]]
[[ -n "${RUNNER_TEMP:?}" && -n "${ANDROID_HOME:?}" ]]
input=$(realpath -e "$1")
[[ -f "$2" && ! -L "$2" ]]
aar=$(realpath -e "$2")
[[ ! -e "$3" && ! -L "$3" ]]
output=$(realpath -m "$3")
private_root=$(realpath -e "$RUNNER_TEMP")
[[ "$output" == "$private_root/"* && ! -e "$output" && ! -L "$output" && -d "$(dirname "$output")" ]]
[[ "$(stat -c %s "$aar")" == 41165668 && "$(sha256sum "$aar" | cut -d' ' -f1)" == 8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e ]]
[[ -f "$RUNNER_TEMP/novaos100-compose-seed.gradle" ]]
tmp=$(mktemp -d "$RUNNER_TEMP/nova109-test-edition.XXXXXXXX")
trap 'rm -rf -- "$tmp"' EXIT
bash scripts/prepare_novaos107_test_edition_assets.sh "$input" "$tmp/approved-assets"
# Never use the production variant, signing config, credentials, or release task.
args=(--init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle"
      -PnovaosTestEditionJourney=true -PnovaosJourneyVariant=rehearsalEdition
      "-PnovaPhotoModelApprovedAssets=$tmp/approved-assets" "-PnovaPhotoOwnedRuntimeAar=$aar" -Pkotlin.incremental=false
      --no-daemon --console=plain --max-workers=2
      -Pkotlin.daemon.jvmargs=-Xmx6g)
# Refuse stale artifacts rather than silently reuse an unrelated APK.
[[ ! -e app/build/outputs/apk/rehearsalEdition && ! -e app/build/outputs/apk/androidTest/rehearsalEdition && ! -e app/build/reports/lint-results-rehearsalEdition.xml ]]
# The shared admission verifier is non-signing; prove it can run without any
# production credentials, before building either isolated installer or test APK.
./gradlew :app:verifyReleasePhotoModelAdmission "${args[@]}" 2>&1 | tee "$tmp/admission-preflight.log"
./gradlew :app:assembleRehearsalEdition :app:assembleRehearsalEditionAndroidTest "${args[@]}" 2>&1 | tee "$tmp/assemble.log"
set +e
./gradlew :app:lintRehearsalEdition "${args[@]}" 2>&1 | tee "$tmp/lint.log"
result=("${PIPESTATUS[@]}")
set -e
[[ "${result[1]}" == 0 ]]
status="${result[0]}"
cat "$tmp/admission-preflight.log" "$tmp/assemble.log" "$tmp/lint.log" > "$tmp/build-and-lint.log"
python3 scripts/verify_novaos109_test_edition.py --lint app/build/reports/lint-results-rehearsalEdition.xml "$tmp/build-and-lint.log" "$status"
shopt -s nullglob
inputs=(app/build/outputs/apk/rehearsalEdition/*.apk)
tests=(app/build/outputs/apk/androidTest/rehearsalEdition/*.apk)
[[ "${#inputs[@]}" == 1 && "${#tests[@]}" == 1 ]]
tools="$ANDROID_HOME/build-tools/36.0.0"
export NOVA_TEST_KEY_PASS="$(openssl rand -hex 32)"
keytool -genkeypair -noprompt -storetype PKCS12 -keystore "$tmp/test.p12" \
  -storepass:env NOVA_TEST_KEY_PASS -alias nova-test -keyalg RSA -keysize 3072 -validity 3650 \
  -dname "CN=NovaOS Build 109 Test Edition,O=NovaOS Test" >/dev/null 2>&1
mkdir "$tmp/private-output"
apk="$tmp/private-output/NovaOS-2.6.6-Build109-Test-Edition.apk"
instrumentation="$tmp/private-output/instrumentation.apk"
for pair in app tests; do
  if [[ "$pair" == app ]]; then src="${inputs[0]}"; dst="$apk"; else src="${tests[0]}"; dst="$instrumentation"; fi
  "$tools/zipalign" -P 16 -f 4 "$src" "$tmp/aligned-$pair.apk"
  "$tools/apksigner" sign --ks "$tmp/test.p12" --ks-pass env:NOVA_TEST_KEY_PASS \
    --key-pass env:NOVA_TEST_KEY_PASS --ks-key-alias nova-test --out "$dst" "$tmp/aligned-$pair.apk"
  "$tools/apksigner" verify --verbose --print-certs "$dst" > "$tmp/private-output/$pair-signature.txt"
  "$tools/zipalign" -c -P 16 4 "$dst"
done
unset NOVA_TEST_KEY_PASS
"$ANDROID_HOME/cmdline-tools/latest/bin/apkanalyzer" manifest print "$apk" > "$tmp/private-output/manifest.xml"
python3 scripts/verify_novaos109_test_edition.py "$tmp/private-output/manifest.xml"
python3 scripts/photointelligence/verify_packaged_models.py "$apk" "$aar" > "$tmp/private-output/packaged-models.json"
# Match signer/target before any output; journey repeats these checks after install.
PYTHONPATH=scripts python3 -B - "$tmp/private-output" <<'PYCERT'
from pathlib import Path
import sys
from run_novaos109_test_edition import certificate
root=Path(sys.argv[1])
assert certificate((root/"app-signature.txt").read_text())==certificate((root/"tests-signature.txt").read_text())
PYCERT
"$ANDROID_HOME/cmdline-tools/latest/bin/apkanalyzer" manifest print "$instrumentation" > "$tmp/private-output/instrumentation-manifest.xml"
PYTHONPATH=scripts python3 -B - "$tmp/private-output/instrumentation-manifest.xml" <<'PYIDENTITY'
from pathlib import Path
import sys
from run_novaos109_test_edition import verify_test_manifest
verify_test_manifest(Path(sys.argv[1]))
PYIDENTITY
git rev-parse HEAD > "$tmp/private-output/source-sha.txt"
cp "$tmp/build-and-lint.log" "$tmp/private-output/build-and-lint.log"
(cd "$tmp/private-output" && sha256sum "$(basename "$apk")" instrumentation.apk > SHA256SUMS)
# Private output is not delivery or approval. No keys are copied.
mkdir -m 700 "$output"
cp -a "$tmp/private-output/." "$output/"
printf '%s\n' 'PRIVATE PREPARATION ONLY: run isolated signed journey before owner delivery.'
