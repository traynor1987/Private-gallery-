#!/usr/bin/env bash
set -euo pipefail
source=1dce15f1d78e32a1ba76e09406984bcdd4fd6a0d
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
branch=refs/heads/diagnostic/novaos107-e11-manual-exit-v2-once
workflow=.github/workflows/novaos107-e11-manual-exit-v2.yml
helper=.github/scripts/novaos107_e11_manual_exit_v2.sh
evidence=focused-evidence
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
package=uk.co.traynor.privategallery.hiddenprototype
case_id='uk.co.traynor.privategallery.launcher.LauncherSanctuaryControls70Test#coverEarlyExitDropsPinPhraseAndHoldOnPauseAndKeepsPhoneAvailable'
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD^)" == "$source" &&
     "$(git rev-parse "$source^{tree}")" == "ce47ca133f4d30dcc1b71f08f4185c7d28be16bd" ]]
  [[ "$(git show -s --format=%P HEAD)" == "$source" ]]
  [[ "$(git diff --name-only "$source" HEAD)" == "$(printf '%s\n' "$helper" "$workflow" | sort)" ]]
  git merge-base --is-ancestor "$baseline" "$source"
  [[ -z "$(git status --porcelain --untracked-files=no)" ]]
  python3 - "$source" "$branch" <<'PY'
import json,os,sys
with open(os.environ["GITHUB_EVENT_PATH"]) as f:
    e=json.load(f)
assert e["before"]==sys.argv[1] and e["ref"]==sys.argv[2] and e["after"]==os.environ["GITHUB_SHA"]
assert not e["created"] and not e["deleted"] and not e["forced"]
assert str(e["repository"]["id"])=="1374324372" and str(e["sender"]["id"])=="16270479"
PY
}
guard
mkdir -p "$evidence"
gradle_args=(--init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --console=plain -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace)
case "${1:?}" in
  guard)
    printf 'run=%s\nattempt=%s\ndiagnostic=%s\nsource=%s\nbaseline=%s\ncase=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$baseline" "$case_id" > "$evidence/provenance.txt"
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
    free -m | tee "$evidence/runner-memory.txt"
    ./gradlew assembleDebug assembleDebugAndroidTest "${gradle_args[@]}"
    # Select the main app BuildConfig, never the instrumented test or a sibling variant.
    # Preserve candidate diagnostics without exposing unrelated BuildConfig literals.
    mapfile -t cfg < <(find app/build -name BuildConfig.java -type f -print | sort)
    : > "$evidence/debug-variant-config.txt"
    matches=()
    for candidate in "${cfg[@]}"; do
      printf 'candidate=%s\n' "$candidate" >> "$evidence/debug-variant-config.txt"
      grep -E 'APPLICATION_ID = |HIDDEN_PROTOTYPE = |NOVAOS_TEST_EDITION = ' "$candidate" >> "$evidence/debug-variant-config.txt" || true
      if grep -F "APPLICATION_ID = \"$package\"" "$candidate" >/dev/null; then
        matches+=("$candidate")
      fi
    done
    [[ "${#matches[@]}" -gt 0 ]]
    for candidate in "${matches[@]}"; do
      grep -F 'HIDDEN_PROTOTYPE = true' "$candidate" >/dev/null
      grep -F 'NOVAOS_TEST_EDITION = false' "$candidate" >/dev/null
    done
    aapt=$(find "$ANDROID_HOME/build-tools" -maxdepth 2 -type f -name aapt2 | sort -V | tail -n 1)
    [[ -x "$aapt" ]]
    "$aapt" dump badging "$app" > "$evidence/app-badging.txt"
    "$aapt" dump badging "$testapk" > "$evidence/test-badging.txt"
    grep -F "package: name='$package'" "$evidence/app-badging.txt" >/dev/null
    grep -F "package: name='$package.test'" "$evidence/test-badging.txt" >/dev/null
    "$aapt" dump xmltree "$testapk" --file AndroidManifest.xml > "$evidence/test-manifest-tree.txt"
    grep -F 'android:targetPackage' "$evidence/test-manifest-tree.txt" | grep -F "\"$package\"" >/dev/null
    signer="$(dirname "$aapt")/apksigner"
    "$signer" verify --verbose --print-certs "$app" > "$evidence/app-debug-signer.txt"
    "$signer" verify --verbose --print-certs "$testapk" > "$evidence/test-debug-signer.txt"
    # Current pinned apksigner prints V2 Signer, not legacy numbered signers.
    for receipt in "$evidence/app-debug-signer.txt" "$evidence/test-debug-signer.txt"; do
      grep -Fx 'Verified using v2 scheme (APK Signature Scheme v2): true' "$receipt" >/dev/null
      grep -Fx 'Number of signers: 1' "$receipt" >/dev/null
      grep -Fx 'V2 Signer: certificate DN: C=US, O=Android, CN=Android Debug' "$receipt" >/dev/null
      [[ "$(grep -Ec '^V2 Signer: certificate SHA-256 digest: [0-9a-f]{64}$' "$receipt")" == 1 ]]
    done
    appcert=$(grep -E '^V2 Signer: certificate SHA-256 digest: [0-9a-f]{64}$' "$evidence/app-debug-signer.txt")
    testcert=$(grep -E '^V2 Signer: certificate SHA-256 digest: [0-9a-f]{64}$' "$evidence/test-debug-signer.txt")
    [[ "$appcert" == "$testcert" ]]
    sha256sum "$app" "$testapk" > "$evidence/debug-apks.sha256"
    ;;
  android)
    bash scripts/verify_android17_device.sh "$evidence"
    [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
    adb shell pm list packages | tr -d '\r' > "$RUNNER_TEMP/sanctuary-emulator-packages.txt"
    if grep -E '^package:uk\.co\.traynor\.privategallery(\.|$)' "$RUNNER_TEMP/sanctuary-emulator-packages.txt"; then
      echo 'Refusing pre-populated emulator'; exit 1
    fi
    printf 'fresh private gallery identity: absent before install\n' > "$evidence/emulator-clean.txt"
    adb shell cmd connectivity airplane-mode enable
    adb shell svc wifi disable
    adb shell svc data disable
    [[ "$(adb shell settings get global airplane_mode_on | tr -d '\r')" == 1 ]]
    [[ "$(adb shell settings get global wifi_on | tr -d '\r')" == 0 ]]
    printf 'airplane_mode=1\nwifi_on=0\n' > "$evidence/emulator-radio-state.txt"
    sha256sum --check "$evidence/debug-apks.sha256"
    # Compile was complete before emulator launch. Keep concurrent RAM bounded.
    status=0
    ./gradlew connectedDebugAndroidTest --init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --console=plain -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 "-Pandroid.testInstrumentationRunnerArguments.class=$case_id" || status=$?
    printf '%s\n' "$status" > "$evidence/android-exit.txt"
    sha256sum --check "$evidence/debug-apks.sha256"
    if [[ "$status" != 0 ]]; then exit "$status"; fi
    python3 - "$case_id" <<'PYVERIFY'
import sys,pathlib,xml.etree.ElementTree as ET
found=[]
for path in pathlib.Path("app/build/outputs/androidTest-results/connected/debug").rglob("TEST-*.xml"):
    for case in ET.parse(path).getroot().iter("testcase"):
        name=case.attrib["classname"]+"#"+case.attrib["name"]
        assert not any(c.tag in ("failure","error","skipped") for c in case),name
        found.append(name)
assert found==[sys.argv[1]], found
print("Verified exact one executed Hidden Prototype Sanctuary fixture")
PYVERIFY
    ;;
  *) exit 2 ;;
esac
