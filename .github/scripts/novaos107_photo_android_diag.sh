#!/usr/bin/env bash
set -euo pipefail
parent=98803e9796b8fd7b0e6668cc2e846d502f9bad74
branch=refs/heads/diagnostic/novaos107-vault-photo-readonly-once
workflow=.github/workflows/novaos107-photo-android.yml
helper=.github/scripts/novaos107_photo_android_diag.sh
inspect=scripts/photointelligence/inspect_android_candidate.py
testsrc=app/src/photoModelDiagnosticAndroidTest/java/uk/co/traynor/privategallery/core/photointelligence/AndroidPhotoModelDiagnosticTest.java
testnew=app/src/androidTest/java/uk/co/traynor/privategallery/core/photointelligence/PhotoDeviceSourceDiagnosticTest.kt
evidence=photo-android-evidence
models="$RUNNER_TEMP/nova-photo-debug-assets"
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
guard(){
  [[ "$GITHUB_REPOSITORY" == traynor1987/Private-gallery- && "$GITHUB_REPOSITORY_ID" == 1374324372 ]]
  [[ "$GITHUB_ACTOR_ID" == 16270479 && "$GITHUB_EVENT_NAME" == push && "$GITHUB_REF" == "$branch" ]]
  [[ "$GITHUB_RUN_ATTEMPT" == 1 && "$GITHUB_JOB" == photo-android && "$RUNNER_ENVIRONMENT" == github-hosted ]]
  [[ "$GITHUB_WORKFLOW_REF" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "$GITHUB_SHA" && "$(git show -s --format=%P HEAD)" == "$parent" ]]
  [[ "$(git diff --name-only "$parent" HEAD)" == "$(printf '%s\n' "$helper" "$workflow" "$inspect" "$testsrc" "$testnew" | sort)" ]]
  [[ -z "$(git status --porcelain --untracked-files=no)" ]]
  python3 - "$parent" "$branch" <<'PY'
import json,os,sys
with open(os.environ["GITHUB_EVENT_PATH"]) as f:e=json.load(f)
assert e["before"]==sys.argv[1] and e["ref"]==sys.argv[2] and e["after"]==os.environ["GITHUB_SHA"]
assert e["created"] is False and e["deleted"] is False and e["forced"] is False
assert str(e["repository"]["id"])=="1374324372" and str(e["sender"]["id"])=="16270479"
PY
}
inventory(){

  python3 - "$1" "$evidence" <<'PY'
from pathlib import Path
import json,sys,xml.etree.ElementTree as ET
kind,receipt=sys.argv[1:]
cls="uk.co.traynor.privategallery.core.photointelligence."
if kind=="jvm":
    files=list(Path("app/build/test-results/testDebugUnitTest").glob("TEST-*.xml"))
    expected={(cls+"PhotoIntelligenceFoundationTest",name) for name in (
        "authenticatedReviewSelection","candidateScoringAndPreprocessing","authorityBoundInferenceBoundary",
        "immutableModelAssetPins","boundedAsciiTokenization","reviewPresentationDoesNotAuthorizeTransfers",
        "foregroundReviewLifecycleAndCloseRace","reviewSourceRevisionAdmission","vaultReviewIsReadOnly")}
else:
    files=list(Path("app/build/outputs/androidTest-results/connected/debug").rglob("TEST-*.xml"))
    expected={(cls+"PhotoVaultScanSourceTest",method) for method in ("hiddenOriginalIsReadOnlyAndOldEpochCannotReviewAfterUnlock","primaryReviewRequiresSeparateCurrentAuthentication")}
actual=[]
for file in files:
    root=ET.parse(file).getroot()
    for case in root.iter("testcase"):
        actual.append((case.attrib["classname"],case.attrib["name"]))
        assert not any(case.find(tag) is not None for tag in ("skipped","failure","error")), (file.name,case.attrib)
assert len(actual)==len(expected) and set(actual)==expected, (actual,sorted(expected))
Path(receipt,kind+"-inventory.json").write_text(json.dumps({"kind":kind,"tests":sorted(actual),"failures":0,"errors":0,"skips":0},indent=2)+"\n")
PY
}
guard
mkdir -p "$evidence"
gradle_args=(--init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --console=plain -PnovaPhotoModelDiagnostic=true "-PnovaPhotoModelDiagnosticAssets=$models")
case "${1:?}" in
  guard)
    printf 'run=%s\nattempt=%s\nsource=%s\nparent=%s\nrelease_admitted=false\narm64_runtime_verified=false\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$parent" > "$evidence/provenance.txt"
    git rev-parse HEAD^{tree} "$parent^{tree}" >> "$evidence/provenance.txt"
    sha256sum "$helper" "$workflow" "$inspect" "$testsrc" "$testnew" >> "$evidence/provenance.txt"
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
  assets)
    bash scripts/photointelligence/prepare_candidate_assets.sh "$models"
    python3 -m venv "$RUNNER_TEMP/photo-parity-venv"
    "$RUNNER_TEMP/photo-parity-venv/bin/pip" install --only-binary=:all: tokenizers==0.21.2
    "$RUNNER_TEMP/photo-parity-venv/bin/pip" freeze > "$evidence/python-dependencies.txt"
    "$RUNNER_TEMP/photo-parity-venv/bin/python" - "$models/photointelligence" <<'PY'
import hashlib,json,sys
from pathlib import Path
from tokenizers import Tokenizer
p=Path(sys.argv[1]);source=p/"tokenizer.json"
digest=hashlib.sha256(source.read_bytes()).hexdigest()
assert digest=="6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35"
tokenizer=Tokenizer.from_file(str(source))
tokenizer.enable_truncation(max_length=77)
tokenizer.enable_padding(length=77,pad_id=49407,pad_token="<|endoftext|>")
queries=["a photo of a blue square","a photo of a red circle","a photo","A photo of an adult woman","family at the beach","red shirt, person","2 dogs","photos of landscapes","woman's face"," a   tree "]
cases=[]
for query in queries:
    t=tokenizer.encode(query)
    assert len(t.ids)==len(t.attention_mask)==77
    cases.append({"query":query,"ids":t.ids,"mask":t.attention_mask})
(p/"tokenizer-parity.json").write_text(json.dumps({"tokenizer_sha256":digest,"cases":cases}))
PY
    sha256sum "$models/photointelligence/"* > "$evidence/model-assets.sha256"
    cp "$models/photointelligence/tokenizer-parity.json" "$evidence/tokenizer-parity-reference.json"
    ;;
  build)
    ./gradlew assembleDebug assembleDebugAndroidTest compileDebugUnitTestKotlin "${gradle_args[@]}"
    sha256sum "$app" "$testapk" > "$evidence/debug-apks.sha256"
    ;;
  native)
    sha256sum --check "$evidence/debug-apks.sha256"
    mapfile -t aars < <(find "$HOME/.gradle/caches/modules-2/files-2.1/com.microsoft.onnxruntime/onnxruntime-android/1.22.0" -type f -name 'onnxruntime-android-1.22.0.aar')
    [[ "${#aars[@]}" == 1 ]]
    python3 "$inspect" "$app" "${aars[0]}" "$evidence/native-static.json"
    tools=$(find "$ANDROID_HOME/build-tools" -name aapt2 -type f | sort -V | tail -1)
    "$tools" dump badging "$app" > "$evidence/apk-badging.txt"
    grep -F "package: name='uk.co.traynor.privategallery.hiddenprototype'" "$evidence/apk-badging.txt"
    zipalign="${tools%/*}/zipalign"
    "$zipalign" -c -P 16 -v 4 "$app" > "$evidence/zipalign16k.txt"
    ;;
  jvm)
    ./gradlew testDebugUnitTest "${gradle_args[@]}" --tests uk.co.traynor.privategallery.core.photointelligence.PhotoIntelligenceFoundationTest
    inventory jvm
    ;;
  android)
    bash scripts/verify_android17_device.sh "$evidence"
    [[ "$(adb shell getprop ro.product.cpu.abi | tr -d '\r')" == x86_64 ]]
    adb shell getconf PAGE_SIZE > "$evidence/emulator-page-size.txt"
    sha256sum --check "$evidence/debug-apks.sha256"
    ./gradlew connectedDebugAndroidTest "${gradle_args[@]}" -Pandroid.testInstrumentationRunnerArguments.class=uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest
    inventory android
    sha256sum --check "$evidence/debug-apks.sha256"
    ;;
  *) exit 2 ;;
esac
