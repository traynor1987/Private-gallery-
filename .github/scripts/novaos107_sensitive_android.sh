#!/usr/bin/env bash
set -euo pipefail
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
source=670f1a7d3ccbfa1d85cd50dec90be6b6e83ad83c
branch=refs/heads/diagnostic/novaos107-sensitive-android-once
workflow=.github/workflows/novaos107-sensitive-android.yml
helper=.github/scripts/novaos107_sensitive_android.sh
inventory=.github/scripts/novaos107_sensitive_android_paths.txt
exporter=.github/scripts/novaos107_sensitive_source_export.py
java_pin_path=app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoModelAssets.java
java_test_path=app/src/photoModelDiagnosticAndroidTest/java/uk/co/traynor/privategallery/core/photointelligence/AndroidPhotoModelDiagnosticTest.java
evidence=focused-evidence
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD^)" == "$source" && "$(git rev-parse "$source^{tree}")" == "716f3cd53158cf083b5792aa0129972b3adcddc4" ]]
  [[ "$(git show -s --format=%P HEAD)" == "$source" ]]
  [[ "$(git diff --name-only "$source" HEAD)" == "$(printf '%s\n' "$helper" "$workflow" "$inventory" "$exporter" | sort)" ]]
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
python3 -c 'import json; a=json.load(open("docs/novaos107/photo-model-release-admission.json")); assert a["status"]=="pending" and a["approval"] is None'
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

    snapshot_results() {
      local dest="$1" root=app/build/outputs/androidTest-results/connected/debug
      mkdir -p "$dest"
      if [[ -d "$root" ]]; then
        (cd "$root" && find . -type f -name 'TEST-*.xml' -exec cp --parents -- '{}' "$OLDPWD/$dest/" \;)
      fi
    }
# Temporary runner-only pin and synthetic CPU-parity assertion; no product commit.
patch_mobile_pin() {
  [[ "$(git hash-object "$java_pin_path")" == 509ca8374f20c68e072bcc65adb7991516e0c458 ]]
  [[ "$(git hash-object "$java_test_path")" == 54504dbfc9d76d8292ff253d978c1d98e1da92a8 ]]
  trap 'git restore -- "$java_pin_path" "$java_test_path"' EXIT
  python3 - "$java_pin_path" "$java_test_path" <<'PYPIN'
import sys,pathlib
p=pathlib.Path(sys.argv[1]); s=p.read_bytes()
for a,b in [(b'SENSITIVE_BYTES=6661897;',b'SENSITIVE_BYTES=6637319;'),(b'20cc99a8986320972273253325975203f2a647ca0010a1ac9c869a0dbb9eb77d',b'8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507')]:
    assert s.count(a)==1
    s=s.replace(a,b)
p.write_bytes(s)
p=pathlib.Path(sys.argv[2]); s=p.read_bytes()
old=b'            assertEquals(2,logits.length);'
assert s.count(old)==1
# Exact zero-fixture output from independent CPU source-export receipt.
s=s.replace(old,old+b'\n            assertEquals(0.6282405257f,logits[0],0.05f);\n            assertEquals(2.0638294220f,logits[1],0.05f);')
p.write_bytes(s)
PYPIN
  [[ "$(git diff --name-only)" == "$(printf '%s\n' "$java_pin_path" "$java_test_path" | sort)" ]]
}
rebuild_mobile_candidate() {
  set -euo pipefail
  python3 -m venv "$RUNNER_TEMP/repro-venv"
  pip="$RUNNER_TEMP/repro-venv/bin/pip"
  "$pip" install --only-binary=:all: --index-url https://download.pytorch.org/whl/cpu 'torch==2.7.1+cpu' 'torchvision==0.22.1+cpu'
  "$pip" install --only-binary=:all: timm==1.0.15 numpy==2.2.6 onnx==1.18.0 onnxruntime==1.22.0 safetensors==0.5.3
  "$pip" freeze > "$evidence/model-diagnostic/python-versions.txt"
  umask 077
  root="$RUNNER_TEMP/source-export"
  mkdir "$root"
  src=https://huggingface.co/Marqo/nsfw-image-detection-384/resolve/0c26ec22111b83f106d72a55f611ec35962bcb65
  ref=https://huggingface.co/kasimtmc/nsfw-image-detection-384-onnx/resolve/8a2d1b7d93d38688c6f9a38767c16acd7de4280b
  curl --fail --location --silent --show-error --proto '=https' --proto-redir '=https' --max-time 180 --max-filesize 22404720 "$src/model.safetensors" -o "$root/source.safetensors"
  curl --fail --location --silent --show-error --proto '=https' --proto-redir '=https' --max-time 60 --max-filesize 629 "$src/config.json" -o "$root/config.json"
  curl --fail --location --silent --show-error --proto '=https' --proto-redir '=https' --max-time 180 --max-filesize 6661897 "$ref/nsfw_vit_tiny_384_int8.onnx" -o "$root/reference.onnx"
  HF_HUB_OFFLINE=1 TRANSFORMERS_OFFLINE=1 HF_HUB_DISABLE_TELEMETRY=1 OMP_NUM_THREADS=1 MKL_NUM_THREADS=1 "$RUNNER_TEMP/repro-venv/bin/python" "$exporter" "$root" > "$evidence/model-diagnostic/source-export.json"
  python3 - "$evidence/model-diagnostic/source-export.json" <<'PYEXPORT'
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
  cp -- "$candidate" "$models/photointelligence/sensitive.onnx"
  rm -rf -- "$RUNNER_TEMP/source-export" "$RUNNER_TEMP/repro-venv"
}
case "${1:?}" in
  guard)
    printf 'run=%s\nattempt=%s\nwrapper=%s\nsource=%s\nproduction=%s\nprior_source_export_run=50626669689\nprior_model_review_run=50614359367\nrelease_admitted=false\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$baseline" > "$evidence/provenance.txt"
    git rev-parse HEAD^{tree} "$source^{tree}" "$baseline^{tree}" >> "$evidence/provenance.txt"
    sha256sum "$helper" "$workflow" "$inventory" "$exporter" >> "$evidence/provenance.txt"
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
  model-build)
    # No production- or rehearsal-edition tasks/properties; candidate bytes never enter source tree.
    mkdir -p "$evidence/model-diagnostic"
    models="$RUNNER_TEMP/nova-photo-debug-assets"
    bash scripts/photointelligence/prepare_candidate_assets.sh "$models"
    rebuild_mobile_candidate
    patch_mobile_pin
    git diff -- "$java_pin_path" "$java_test_path" > "$evidence/model-diagnostic/debug-only-pin.patch"
    sha256sum "$java_pin_path" "$java_test_path" > "$evidence/model-diagnostic/debug-only-pin.sha256"
    model_args=("${gradle_args[@]}" -PnovaPhotoModelDiagnostic=true "-PnovaPhotoModelDiagnosticAssets=$models")
    bounded_compile=(-Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace)
    ./gradlew assembleDebug assembleDebugAndroidTest "${model_args[@]}" "${bounded_compile[@]}"
    sha256sum "$app" "$testapk" > "$evidence/model-diagnostic/debug-apks.sha256"
    mapfile -t aars < <(find "$HOME/.gradle/caches/modules-2/files-2.1/com.microsoft.onnxruntime/onnxruntime-android/1.22.0" -type f -name 'onnxruntime-android-1.22.0.aar')
    [[ "${#aars[@]}" == 1 ]]
    python3 - "$models/photointelligence" "$app" "${aars[0]}" "$evidence/model-diagnostic/pins.json" <<'PYPHOTO'
import hashlib, json, pathlib, sys, zipfile
root, apk, aar, receipt = map(pathlib.Path, sys.argv[1:])
models = {
    "semantic-uint8.onnx": (24281512, "10921310ddef06557ec1598d1260470a0a4db53f70ffe0deb60b946dcad6d27a"),
    "sensitive.onnx": (6637319, "8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507"),
    "tokenizer.json": (3642073, "6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35"),
}
native = {
    "lib/arm64-v8a/libonnxruntime.so": (18214224, "999ecfdb5b5a13e4097487773b6d71ce8a075408a237daab072e8f5e817bd78e"),
    "lib/arm64-v8a/libonnxruntime4j_jni.so": (100600, "5614bd018cca9031c4dbcfc2a3bece42fae52861a92ff09c4bd2491bd93ac758"),
    "lib/x86_64/libonnxruntime.so": (21880016, "e3e67500ac56271802355bad3a46dcfcb90ce6392d9c4793b5a2c48da0d2a4e9"),
    "lib/x86_64/libonnxruntime4j_jni.so": (90728, "bc96f7f9245dbf66110dccab9394c9283188ce28c4ad6d8ba3dc1ded842b9324"),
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
assert aar_hash == "04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2"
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
    patch_mobile_pin
    sha256sum --check "$evidence/model-diagnostic/debug-only-pin.sha256"
    models="$RUNNER_TEMP/nova-photo-debug-assets"
    model_args=("${gradle_args[@]}" -PnovaPhotoModelDiagnostic=true "-PnovaPhotoModelDiagnosticAssets=$models")
    bash scripts/verify_android17_device.sh "$evidence/model-diagnostic"
    sha256sum --check "$evidence/model-diagnostic/debug-apks.sha256"
    cases="uk.co.traynor.privategallery.core.photointelligence.AndroidPhotoModelDiagnosticTest#exactAssetCpuInferenceProducesFiniteExpectedOutputs"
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
