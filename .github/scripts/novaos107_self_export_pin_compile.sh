#!/usr/bin/env bash
set -euo pipefail
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
source=25046e789fcd80474571381a87c7d63d1c5cf1d3
branch=refs/heads/diagnostic/novaos107-self-export-pin-compile-once
workflow=.github/workflows/novaos107-self-export-pin-compile.yml
helper=.github/scripts/novaos107_self_export_pin_compile.sh
inventory=.github/scripts/novaos107_self_export_pin_compile_paths.txt
evidence=focused-evidence
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD^)" == "$source" && "$(git rev-parse "$source^{tree}")" == "bcfdee75981fb859ac013c1002ec4c9c831cd288" ]]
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
unset PYTHONOPTIMIZE
python3 -B - <<'PYPENDING'
import json
from pathlib import Path
a=json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text())
if a["status"]!="pending" or a["approval"] is not None or any(v is not None for v in a["required_notices"].values()):
    raise ValueError("Diagnostic requires unchanged pending admission")
PYPENDING
mkdir -p "$evidence"
gradle_args=(--init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --console=plain)
case "${1:?}" in
  guard)
    printf 'run=%s\nattempt=%s\nwrapper=%s\nsource=%s\nproduction=%s\nscope=compile_only_no_model_bytes_no_apk\nrelease_admitted=false\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$baseline" > "$evidence/provenance.txt"
    git rev-parse HEAD^{tree} "$source^{tree}" "$baseline^{tree}" >> "$evidence/provenance.txt"
    sha256sum "$helper" "$workflow" "$inventory" >> "$evidence/provenance.txt"
    ;;
  prepare)
    bash scripts/prime_gradle95_ci.sh
    # Compile-only: official pinned platform and build tools, no emulator image needed.
    bash .github/scripts/prepare_build100_api37_sdk.sh --release-preview
    PYTHONPATH=scripts python3 -B -c 'from novaos_security_shard_runtime import prepare_compose; prepare_compose()'
    bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle"
    python3 scripts/verify_android17_sdk.py "$ANDROID_HOME" "$evidence/android17-sdk.json"
    sha256sum "$ANDROID_HOME/platforms/android-37.1/android.jar" "$ANDROID_HOME/build-tools/36.0.0/aapt2" "$JAVA_HOME/release" "$JAVA_HOME/lib/modules" gradlew gradle/wrapper/gradle-wrapper.jar gradle/wrapper/gradle-wrapper.properties gradle/libs.versions.toml > "$evidence/compile-toolchain.sha256"
    ;;
  host)
    (cd scripts/photointelligence && python3 -B -m unittest -v stage_packaged_models_test verify_packaged_models_test) 2>&1 | tee "$evidence/model-admission-host.txt"
    java_src=app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoModelAssets.java
    java_test=app/src/test/java/uk/co/traynor/privategallery/core/photointelligence/PhotoModelAssetsTest.java
    classes=$(mktemp -d "$RUNNER_TEMP/photo-pin-java.XXXXXXXX")
    trap 'rm -rf -- "$classes"' EXIT
    javac --release 17 -d "$classes" "$java_src" "$java_test"
    java -cp "$classes" uk.co.traynor.privategallery.core.photointelligence.PhotoModelAssetsTest | tee "$evidence/java-pin-host.txt"
    python3 scripts/photointelligence/verify_packaged_models.py "$RUNNER_TEMP/nonexistent.apk" "$RUNNER_TEMP/nonexistent.aar" > "$evidence/pending-refusal.txt" 2>&1 && exit 1
    grep -F 'Photo model distribution admission is not approved' "$evidence/pending-refusal.txt"
    fixture=$(mktemp -d "$RUNNER_TEMP/semantic-pin-refusal.XXXXXXXX")
    trap 'rm -rf -- "$classes" "$fixture"' EXIT
    truncate -s 24281512 "$fixture/old.bin"
    truncate -s 24775439 "$fixture/wrong.bin"
    bash -n scripts/photointelligence/prepare_candidate_assets.sh
    if bash scripts/photointelligence/prepare_candidate_assets.sh "$fixture/out" "$fixture/old.bin"; then exit 1; fi
    if bash scripts/photointelligence/prepare_candidate_assets.sh "$fixture/out" "$fixture/wrong.bin"; then exit 1; fi
    [[ ! -e "$fixture/out" && ! -L "$fixture/out" ]]
    PYTHONPATH=scripts/photointelligence python3 -B - <<'PYCONSISTENT' | tee "$evidence/pin-consistency.txt"
from pathlib import Path
import hashlib,json
from stage_packaged_models import MODEL_PINS, admission_pins
a=json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text())
size, exact, digest=MODEL_PINS["semantic-uint8.onnx"]
assert size==exact==24775439 and digest=="6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9"
assert a["model_sources"]["semantic"]["sha256"]==digest and a["model_sources"]["semantic"]["size_bytes"]==size
assert hashlib.sha256(Path("docs/novaos107/photo-model-attribution-review/Model-Provenance.txt").read_bytes()).hexdigest()==a["candidate_notice_digests"]["Model-Provenance.txt"]
for f in ["app/build.gradle.kts","app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoModelAssets.java","scripts/photointelligence/prepare_candidate_assets.sh"]:
    text=Path(f).read_text()
    assert digest in text and str(size) in text and "10921310ddef06557ec1598d1260470a0a4db53f70ffe0deb60b946dcad6d27a" not in text
try: admission_pins(a)
except ValueError as e: assert "not approved" in str(e)
else: raise ValueError("Pending admission accepted")
print("Exact candidate pin and candidate notice digest consistent; canonical admission refused")
PYCONSISTENT
    mkdir -p "$fixture/pending/photointelligence/licenses"
    # Must refuse the real pending manifest even when an input directory exists.
    if ./gradlew help -PnovaPhotoModelApprovedAssets="$fixture/pending" "${gradle_args[@]}" \
      -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" --max-workers=2 > "$evidence/gradle-pending-refusal.txt" 2>&1; then exit 1; fi
    grep -F 'Model redistribution review is still pending' "$evidence/gradle-pending-refusal.txt"
    [[ -z "$(find app/build/outputs/apk -name '*.apk' -type f 2>/dev/null || true)" ]]
    ;;
  compile)
    # Real Java and Kotlin debug + restricted compile, no assemble, model inputs or signing.
    free -m | tee "$evidence/runner-memory.txt"
    ./gradlew :app:compileDebugKotlin :app:compileDebugJavaWithJavac :app:compileRehearsalEditionKotlin :app:compileRehearsalEditionJavaWithJavac :app:processRehearsalEditionManifestForPackage \
      "${gradle_args[@]}" -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace 2>&1 | tee "$evidence/compile.txt"
    manifest=$(find app/build/intermediates/packaged_manifests/rehearsalEdition -name AndroidManifest.xml -type f)
    [[ -f "$manifest" ]]
    cp "$manifest" "$evidence/test-edition-effective-manifest.xml"
    python3 scripts/verify_novaos107_test_edition.py "$manifest" | tee "$evidence/test-edition-effective-manifest.txt"
    [[ -z "$(find app/build/outputs/apk -name '*.apk' -type f 2>/dev/null || true)" ]]
    printf '%s\n' 'PASS compile-only; no APK output, no model bytes or admission approval' > "$evidence/compile-result.txt"
    ;;
  *) exit 2 ;;
esac
