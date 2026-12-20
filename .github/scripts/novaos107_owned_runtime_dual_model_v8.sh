#!/usr/bin/env bash
set -euo pipefail
unset PYTHONOPTIMIZE
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
source=91c04d03490fb61e4737d01f58ba9dd05d8bf8a8
branch=refs/heads/diagnostic/novaos107-owned-runtime-dual-model-v8-once
workflow=.github/workflows/novaos107-owned-runtime-dual-model-v8.yml
helper=.github/scripts/novaos107_owned_runtime_dual_model_v8.sh
owned_helper=diagnostics/novaos107/owned-aar-review/owned_aar_inventory.py
owned_tests=diagnostics/novaos107/owned-aar-review/test_owned_aar_inventory.py
retry_helper=diagnostics/novaos107/owned-aar-review/retry-429-review/retry_ort_gradle_429.py
retry_tests=diagnostics/novaos107/owned-aar-review/retry-429-review/test_retry_ort_gradle_429.py
semantic_exporter=.github/scripts/novaos107_tinyclip_source_export_v2.py
sensitive_exporter=.github/scripts/novaos107_sensitive_source_export.py
java_pin_path=app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoModelAssets.java
evidence=focused-evidence
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == exact-owned-source && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD^)" == "$source" && "$(git rev-parse "$source^{tree}")" == "0e7c1e3ece8c943f0be7d06fd69abaa2f54df768" ]]
  [[ "$(git show -s --format=%P HEAD)" == "$source" ]]
  [[ "$(git diff --name-only "$source" HEAD)" == "$(printf '%s\n' "$helper" "$workflow" "$owned_helper" "$owned_tests" "$semantic_exporter" "$sensitive_exporter" "$retry_helper" "$retry_tests" | sort)" ]]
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
python3 -c 'import json; a=json.load(open("docs/novaos107/photo-model-release-admission.json")); assert a["status"]=="pending" and a["approval"] is None and len(a["required_notices"])==20 and all(v is None for v in a["required_notices"].values())'
mkdir -p "$evidence"
owned_aar="$RUNNER_TEMP/nova107-owned-repeat/private/owned-v6.aar"
[[ -f "$owned_aar" && ! -L "$owned_aar" ]]
printf '%s  %s\n' 8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e "$owned_aar" | sha256sum -c --status
gradle_args=("-PnovaPhotoOwnedRuntimeAar=$owned_aar" --init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --console=plain)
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

    snapshot_results() {
      local dest="$1" root=app/build/outputs/androidTest-results/connected/debug
      mkdir -p "$dest"
      if [[ -d "$root" ]]; then
        (cd "$root" && find . -type f -name 'TEST-*.xml' -exec cp --parents -- '{}' "$OLDPWD/$dest/" \;)
      fi
    }
# Diagnostic-only test assertion; product pins are never modified.
patch_test_fixture() {
  [[ "$(git hash-object app/src/photoModelDiagnosticAndroidTest/java/uk/co/traynor/privategallery/core/photointelligence/AndroidPhotoModelDiagnosticTest.java)" == 54504dbfc9d76d8292ff253d978c1d98e1da92a8 ]]
  test_path=app/src/photoModelDiagnosticAndroidTest/java/uk/co/traynor/privategallery/core/photointelligence/AndroidPhotoModelDiagnosticTest.java
  trap 'git restore -- "$test_path"' EXIT
  python3 - "$test_path" <<'PYPIN'
import sys,pathlib
p=pathlib.Path(sys.argv[1]); s=p.read_bytes()
old=b'            assertEquals(2,logits.length);'
assert s.count(old)==1
s=s.replace(old,old+b'\n            assertEquals(0.6282405257f,logits[0],0.05f);\n            assertEquals(2.0638294220f,logits[1],0.05f);')
p.write_bytes(s)
PYPIN
  [[ "$(git diff --name-only)" == "$test_path" ]]
}
rebuild_semantic_candidate() {
  set -euo pipefail
  python3 -m venv "$RUNNER_TEMP/repro-venv"
  pip="$RUNNER_TEMP/repro-venv/bin/pip"
  "$pip" install --only-binary=:all: --index-url https://download.pytorch.org/whl/cpu 'torch==2.7.1+cpu'
  "$pip" install --only-binary=:all: transformers==4.51.3 numpy==2.2.6 onnx==1.18.0 onnxruntime==1.22.0 safetensors==0.5.3
  "$pip" freeze > "$evidence/model-diagnostic/semantic-python-versions.txt"
  set -euo pipefail
  umask 077
  root="$RUNNER_TEMP/source-export"
  mkdir -p "$root/source"
  src=https://huggingface.co/wkcn/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M/resolve/a2a8c6eaa2549ad66eb7c31b85022bf58273a26c
  ref=https://huggingface.co/onnx-community/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M-ONNX/resolve/9463a9c508a344c837ffefe9d724f3827bf2dc79/onnx
  curl --fail --location --silent --show-error --proto '=https' --proto-redir '=https' --max-time 180 --max-filesize 93812468 "$src/model.safetensors" -o "$root/source/model.safetensors"
  curl --fail --location --silent --show-error --proto '=https' --proto-redir '=https' --max-time 60 --max-filesize 200000 "$src/config.json" -o "$root/source/config.json"
  curl --fail --location --silent --show-error --proto '=https' --proto-redir '=https' --max-time 180 --max-filesize 94071688 "$ref/model.onnx" -o "$root/reference-fp.onnx"
  curl --fail --location --silent --show-error --proto '=https' --proto-redir '=https' --max-time 180 --max-filesize 24281512 "$ref/model_uint8.onnx" -o "$root/reference-uint.onnx"
  printf '%s  %s\n' 'c586d856dbd5589b67525db9e791ee0917402405672c7773aead373efb7d7bca' "$root/source/config.json" | sha256sum --check --status
  HF_HUB_OFFLINE=1 TRANSFORMERS_OFFLINE=1 HF_HUB_DISABLE_TELEMETRY=1 "$RUNNER_TEMP/repro-venv/bin/python" "$semantic_exporter" "$RUNNER_TEMP/source-export" > "$evidence/model-diagnostic/semantic-source-export.json"
  python3 - "$evidence/model-diagnostic/semantic-source-export.json" <<'PYEXPORT'
import json,sys
r=json.load(open(sys.argv[1]))
assert r["release_admitted"] is False
assert r["same_run_repeat_uint8"] is True and r["independent_fp32_rebuild_matches_v1"] is True
assert r["parameter_count"]==222 and r["parameter_elements"]==23446017
assert len(r["exports"])==2
for x in r["exports"]:
    assert x["uint8"]["sha256"]=="6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9"
PYEXPORT
  candidate="$RUNNER_TEMP/source-export/candidate-1-uint8.onnx"
  [[ "$(wc -c < "$candidate")" == 24775439 ]]
  printf '%s  %s\n' '6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9' "$candidate" | sha256sum --check --status
  cp -- "$candidate" "$rebuilt/semantic-uint8.onnx"
  rm -rf -- "$RUNNER_TEMP/source-export" "$RUNNER_TEMP/repro-venv"
}
rebuild_sensitive_candidate() {
  set -euo pipefail
  python3 -m venv "$RUNNER_TEMP/repro-venv"
  pip="$RUNNER_TEMP/repro-venv/bin/pip"
  "$pip" install --only-binary=:all: --index-url https://download.pytorch.org/whl/cpu 'torch==2.7.1+cpu' 'torchvision==0.22.1+cpu'
  "$pip" install --only-binary=:all: timm==1.0.15 numpy==2.2.6 onnx==1.18.0 onnxruntime==1.22.0 safetensors==0.5.3
  "$pip" freeze > "$evidence/model-diagnostic/sensitive-python-versions.txt"
  umask 077
  root="$RUNNER_TEMP/source-export"
  mkdir "$root"
  src=https://huggingface.co/Marqo/nsfw-image-detection-384/resolve/0c26ec22111b83f106d72a55f611ec35962bcb65
  ref=https://huggingface.co/kasimtmc/nsfw-image-detection-384-onnx/resolve/8a2d1b7d93d38688c6f9a38767c16acd7de4280b
  curl --fail --location --silent --show-error --proto '=https' --proto-redir '=https' --max-time 180 --max-filesize 22404720 "$src/model.safetensors" -o "$root/source.safetensors"
  curl --fail --location --silent --show-error --proto '=https' --proto-redir '=https' --max-time 60 --max-filesize 629 "$src/config.json" -o "$root/config.json"
  curl --fail --location --silent --show-error --proto '=https' --proto-redir '=https' --max-time 180 --max-filesize 6661897 "$ref/nsfw_vit_tiny_384_int8.onnx" -o "$root/reference.onnx"
  HF_HUB_OFFLINE=1 TRANSFORMERS_OFFLINE=1 HF_HUB_DISABLE_TELEMETRY=1 OMP_NUM_THREADS=1 MKL_NUM_THREADS=1 "$RUNNER_TEMP/repro-venv/bin/python" "$sensitive_exporter" "$root" > "$evidence/model-diagnostic/sensitive-source-export.json"
  python3 - "$evidence/model-diagnostic/sensitive-source-export.json" <<'PYEXPORT'
import json,sys
r=json.load(open(sys.argv[1]))
assert r["release_admitted"] is False
assert r["same_run_repeat_fp32"] is True and r["same_run_repeat_int8"] is True
assert r["source_keys_exact"] is True and r["source_values_exact"] is True
assert r["source_tensors"]==152 and r["source_elements"]==5597762
assert len(r["exports"])==2
for x in r["exports"]:
    assert x["fp32"]["sha256"]=="9d22d35b12239410b320425179ce3c1fd2a2ff0455254cc0e47ff00404fb6367"
    assert x["int8"]["sha256"]=="8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507"
PYEXPORT
  candidate="$root/candidate-1-int8.onnx"
  [[ "$(wc -c < "$candidate")" == 6637319 ]]
  printf '%s  %s\n' '8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507' "$candidate" | sha256sum --check --status
  cp -- "$candidate" "$rebuilt/sensitive.onnx"
  rm -rf -- "$RUNNER_TEMP/source-export" "$RUNNER_TEMP/repro-venv"
}
case "${1:?}" in
  guard)
    printf 'run=%s\nattempt=%s\nwrapper=%s\nsource=%s\nproduction=%s\nsemantic_run=50621424684\nsensitive_run=50627141260\nsemantic_pin_compile_run=50626947802\nprior_model_review_run=50614359367\nrelease_admitted=false\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$baseline" > "$evidence/provenance.txt"
    git rev-parse HEAD^{tree} "$source^{tree}" "$baseline^{tree}" >> "$evidence/provenance.txt"
    sha256sum "$helper" "$workflow" "$owned_helper" "$owned_tests" "$semantic_exporter" "$sensitive_exporter" "$retry_helper" "$retry_tests" >> "$evidence/provenance.txt"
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
  host)
    (cd scripts/photointelligence && python3 -B -m unittest -v stage_packaged_models_test verify_packaged_models_test && python3 -B -O -m unittest -v stage_packaged_models_test verify_packaged_models_test) 2>&1 | tee "$evidence/model-admission-host.txt"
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
    truncate -s 6661897 "$fixture/old.bin"
    truncate -s 6637319 "$fixture/wrong.bin"
    bash -n scripts/photointelligence/prepare_candidate_assets.sh
    if bash scripts/photointelligence/prepare_candidate_assets.sh "$fixture/out" "$fixture/old.bin" "$fixture/old.bin"; then exit 1; fi
    if bash scripts/photointelligence/prepare_candidate_assets.sh "$fixture/out" "$fixture/wrong.bin" "$fixture/wrong.bin"; then exit 1; fi
    [[ ! -e "$fixture/out" && ! -L "$fixture/out" ]]
    PYTHONPATH=scripts/photointelligence python3 -B - <<'PYCONSISTENT' | tee "$evidence/pin-consistency.txt"
from pathlib import Path
import hashlib,json
from stage_packaged_models import MODEL_PINS, admission_pins
a=json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text())
size, exact, digest=MODEL_PINS["semantic-uint8.onnx"]
assert size==exact==24775439 and digest=="6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9"
assert a["model_sources"]["semantic"]["sha256"]==digest and a["model_sources"]["semantic"]["size_bytes"]==size
assert MODEL_PINS["sensitive.onnx"]==(6637319,6637319,"8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507")
assert a["model_sources"]["sensitive"]["sha256"]==MODEL_PINS["sensitive.onnx"][2] and a["model_sources"]["sensitive"]["size_bytes"]==6637319
assert hashlib.sha256(Path("docs/novaos107/photo-model-attribution-review/Model-Provenance.txt").read_bytes()).hexdigest()==a["candidate_notice_digests"]["Model-Provenance.txt"]
for f in ["app/build.gradle.kts","app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoModelAssets.java","scripts/photointelligence/prepare_candidate_assets.sh"]:
    text=Path(f).read_text()
    assert digest in text and str(size) in text and "10921310ddef06557ec1598d1260470a0a4db53f70ffe0deb60b946dcad6d27a" not in text
    assert MODEL_PINS["sensitive.onnx"][2] in text and "6637319" in text and "20cc99a8986320972273253325975203f2a647ca0010a1ac9c869a0dbb9eb77d" not in text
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
  model-build)
    # No production- or rehearsal-edition tasks/properties; candidate bytes never enter source tree.
    mkdir -p "$evidence/model-diagnostic"
    models="$RUNNER_TEMP/nova-photo-debug-assets"
    rebuilt=$(mktemp -d "$RUNNER_TEMP/dual-rebuilt.XXXXXXXX")
    rebuild_semantic_candidate
    rebuild_sensitive_candidate
    bash scripts/photointelligence/prepare_candidate_assets.sh "$models" "$rebuilt/semantic-uint8.onnx" "$rebuilt/sensitive.onnx"
    rm -rf -- "$rebuilt"
    patch_test_fixture
    git diff -- "$test_path" > "$evidence/model-diagnostic/debug-only-fixture.patch"
    sha256sum "$test_path" > "$evidence/model-diagnostic/debug-only-fixture.sha256"
    model_args=("${gradle_args[@]}" -PnovaPhotoModelDiagnostic=true "-PnovaPhotoModelDiagnosticAssets=$models")
    bounded_compile=(-Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace)
    ./gradlew assembleDebug assembleDebugAndroidTest "${model_args[@]}" "${bounded_compile[@]}"
    sha256sum "$app" "$testapk" > "$evidence/model-diagnostic/debug-apks.sha256"
    python3 - "$models/photointelligence" "$app" "$owned_aar" "$evidence/model-diagnostic/pins.json" <<'PYPHOTO'
import hashlib, json, pathlib, sys, zipfile
root, apk, aar, receipt = map(pathlib.Path, sys.argv[1:])
models = {
    "semantic-uint8.onnx": (24775439, "6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9"),
    "sensitive.onnx": (6637319, "8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507"),
    "tokenizer.json": (3642073, "6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35"),
}
native = {
    "lib/arm64-v8a/libonnxruntime.so": (18226400, "51e1f8b84883a44a49f8e1df06b9b0056fbcfad724b6a6b8013d855774026cab"),
    "lib/arm64-v8a/libonnxruntime4j_jni.so": (100632, "d6fbd689a40b315c6748b6e7e2b359479df08fefc0be2530a36145b6c52cd7a2"),
    "lib/x86_64/libonnxruntime.so": (21892080, "53086f5b2bc50838cebe064af8a7ce826b7d579bcf1f18c942dba99ce2723501"),
    "lib/x86_64/libonnxruntime4j_jni.so": (90712, "0f56c31438a06aa16450667ddf4a883032fd1a7e0d9e440c60c232a6dfc9f708"),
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
assert aar_size == 41165668 and aar_hash == "8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e"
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
    assert {n for n in z.namelist() if n.rsplit("/",1)[-1] in {"libonnxruntime.so","libonnxruntime4j_jni.so"}} == set(native)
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
    patch_test_fixture
    sha256sum --check "$evidence/model-diagnostic/debug-only-fixture.sha256"
    models="$RUNNER_TEMP/nova-photo-debug-assets"
    model_args=("${gradle_args[@]}" -PnovaPhotoModelDiagnostic=true "-PnovaPhotoModelDiagnosticAssets=$models")
    bash scripts/verify_android17_device.sh "$evidence/model-diagnostic"
    sha256sum --check "$evidence/model-diagnostic/debug-apks.sha256"
    cases="uk.co.traynor.privategallery.core.photointelligence.AndroidPhotoModelDiagnosticTest#exactAssetCpuInferenceProducesFiniteExpectedOutputs,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#hiddenOriginalIsReadOnlyAndOldEpochCannotReviewAfterUnlock,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#primaryReviewRequiresSeparateCurrentAuthentication,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#realModelReviewedPrimarySelectionMovesOnlyVerifiedEncryptedCopy"
    stock_home_diagnostic_preflight "$evidence/model-diagnostic/home-health.txt"
    status=0
    ./gradlew connectedDebugAndroidTest "${model_args[@]}" --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process "-Pandroid.testInstrumentationRunnerArguments.class=$cases" || status=$?
    snapshot_results "$evidence/model-diagnostic/results"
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

