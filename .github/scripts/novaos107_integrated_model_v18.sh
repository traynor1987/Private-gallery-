#!/usr/bin/env bash
set -euo pipefail
red=0e3a299719fae6c86b78179d0b9cd94018cf4024
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
source=138aabe9ebb4b814a032add2b957a340fa9ab0be
launcher=9d88856ca0c39dc565e002f32c23447b137ab204
branch=refs/heads/diagnostic/novaos107-integrated-model-v18-once
workflow=.github/workflows/novaos107-integrated-model-v18.yml
helper=.github/scripts/novaos107_integrated_model_v18.sh
inventory=.github/scripts/novaos107_integrated_model_paths_v18.txt
evidence=focused-evidence
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD^)" == "$source" && "$(git rev-parse "$source^{tree}")" == "4be257c7dc0b20c1666ce50e4791934567c8754e" ]]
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
case "${1:?}" in
  guard)
    printf 'run=%s\nattempt=%s\nsource=%s\ncorrected=%s\nred=%s\nproduction=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$red" "$baseline" > "$evidence/provenance.txt"
    git rev-parse HEAD^{tree} "$source^{tree}" "$baseline^{tree}" >> "$evidence/provenance.txt"
    sha256sum "$helper" "$workflow" "$inventory" >> "$evidence/provenance.txt"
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
    "sensitive.onnx": (6661897, "20cc99a8986320972273253325975203f2a647ca0010a1ac9c869a0dbb9eb77d"),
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
    models="$RUNNER_TEMP/nova-photo-debug-assets"
    model_args=("${gradle_args[@]}" -PnovaPhotoModelDiagnostic=true "-PnovaPhotoModelDiagnosticAssets=$models")
    bash scripts/verify_android17_device.sh "$evidence/model-diagnostic"
    sha256sum --check "$evidence/model-diagnostic/debug-apks.sha256"
    cases="uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#hiddenOriginalIsReadOnlyAndOldEpochCannotReviewAfterUnlock,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#primaryReviewRequiresSeparateCurrentAuthentication,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#realModelReviewedPrimarySelectionMovesOnlyVerifiedEncryptedCopy"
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
