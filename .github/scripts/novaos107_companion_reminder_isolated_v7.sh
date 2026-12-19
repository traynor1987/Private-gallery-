#!/usr/bin/env bash
set -euo pipefail
source=6e9d1bbc1232d9fb1994509c76e4126856235b72
interaction_base=60896e910ff94504e02d112b9c301257566405d4
fixture_base=ed6846288bad5f90d10c29cb7892564e60b7d598
prior=b20b48977a1e629e9b5205f869eb8a6ba94734c7
base=4112db885797959a4abf6c9d7ec78c88395ce6ba
product_base=e844ed51c8bb6677cc91f61354fc3748e7bce7f1
branch=refs/heads/diagnostic/novaos107-companion-reminder-isolated-v7-once
workflow=.github/workflows/novaos107-companion-reminder-isolated-v7.yml
helper=.github/scripts/novaos107_companion_reminder_isolated_v7.sh
evidence=focused-evidence
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
package=uk.co.traynor.privategallery.companionreminderdiagnostic
case_id='uk.co.traynor.privategallery.home2.CompanionReminder107UiTest#authenticatedDraftRequiresSaveAndPersistsThroughExistingTaskStore'
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD^)" == "$source" &&
     "$(git rev-parse "$source^{tree}")" == "3bcbf64febf7b199d49f433bb313d2e1280913f5" ]]
  [[ "$(git show -s --format=%P HEAD)" == "$source" && "$(git show -s --format=%P "$source")" == "$interaction_base" && "$(git show -s --format=%P "$interaction_base")" == "$fixture_base" && "$(git show -s --format=%P "$fixture_base")" == "$prior" && "$(git show -s --format=%P "$prior")" == "$base" ]]
  [[ "$(git diff --name-only "$source" HEAD)" == "$(printf '%s\n' "$helper" "$workflow" | sort)" ]]
  [[ "$(git rev-parse "$prior^{tree}")" == "f8f411831f50f44992248390759bca3d3c3ec49f" ]]
  [[ "$(git rev-parse "$fixture_base^{tree}")" == "4be8ebe8817e12a28714dc81e03ac4ec18b31dcc" ]]
  [[ "$(git rev-parse "$interaction_base^{tree}")" == "a0d3a877c636f34d8e072554013bc463ccda427e" ]]
  [[ "$(git diff --name-only "$interaction_base" "$source")" == "app/src/androidTest/java/uk/co/traynor/privategallery/home2/CompanionReminder107UiTest.kt" ]]
  [[ "$(git diff --name-only "$fixture_base" "$interaction_base")" == "app/src/androidTest/java/uk/co/traynor/privategallery/home2/CompanionReminder107UiTest.kt" ]]
  [[ "$(git diff --name-only "$prior" "$fixture_base")" == "app/src/androidTest/java/uk/co/traynor/privategallery/home2/CompanionReminder107UiTest.kt" ]]
  [[ "$(git diff --name-only "$base" "$prior")" == "app/src/androidTest/java/uk/co/traynor/privategallery/launcher/CompanionReminderReview107UiTest.kt" ]]
  [[ "$(git rev-parse "$base^{tree}")" == "4590c7867acc4aa8d736ce873a3ac9093c4ffb12" && "$(git show -s --format=%P "$base")" == "$product_base" ]]
  [[ "$(git diff --name-only "$product_base" "$base")" == "$(printf '%s\n' app/build.gradle.kts docs/novaos107/companion-reminder-diagnostic.md | sort)" ]]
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
gradle_args=(--init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" -Pkotlin.incremental=false -Pkotlin.compiler.execution.strategy=in-process "-Dorg.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8" --max-workers=2 --no-daemon --console=plain -PnovaosCompanionReminderDiagnostic=true)
case "${1:?}" in
  guard)
    printf 'run=%s\nattempt=%s\ndiagnostic=%s\nisolated_source=%s\nbase=%s\ncase=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$base" "$case_id" > "$evidence/provenance.txt"
    git rev-parse HEAD^{tree} "$source^{tree}" "$base^{tree}" >> "$evidence/provenance.txt"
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
    ./gradlew assembleDebug assembleDebugAndroidTest "${gradle_args[@]}"
    # Match the app's generated BuildConfig, never androidTest's similarly named config.
    # The APK manifests below independently verify both installed identities.
    python3 - "$package" "$evidence/test-edition-config.txt" <<'PYCONFIG'
import pathlib,re,sys
expected=sys.argv[1]
matches=[]
for path in pathlib.Path("app/build/generated").rglob("BuildConfig.java"):
    source=path.read_text()
    ids=re.findall(r'(?m)^\s*public static final String APPLICATION_ID\s*=\s*"([^"]+)";\s*$',source)
    if ids==[expected]:
        matches.append((path,source))
assert len(matches)==1, f"Expected exactly one main diagnostic BuildConfig, found {len(matches)}"
path,source=matches[0]
flags=re.findall(r'(?m)^\s*public static final boolean NOVAOS_TEST_EDITION\s*=\s*(true|false);\s*$',source)
assert flags==["true"], f"Main diagnostic Test Edition flag not true: {flags!r}"
pathlib.Path(sys.argv[2]).write_text(f"source={path}\nAPPLICATION_ID={expected}\nNOVAOS_TEST_EDITION=true\n")
print("Verified exact main debug BuildConfig; Test Edition no-alarm flag true")
PYCONFIG
    [[ -f "$app" && -f "$testapk" ]] || { echo 'Missing expected debug APK paths'; exit 1; }
    aapt=$(find "$ANDROID_HOME/build-tools" -maxdepth 2 -type f -name aapt2 | sort -V | tail -n 1)
    [[ -x "$aapt" ]]
    "$aapt" dump badging "$app" > "$evidence/app-badging.txt"
    "$aapt" dump badging "$testapk" > "$evidence/test-badging.txt"
    grep -F "package: name='$package'" "$evidence/app-badging.txt" >/dev/null || { echo "Incorrect debug app package"; exit 1; }
    grep -F "package: name='$package.test'" "$evidence/test-badging.txt" >/dev/null || { echo "Incorrect debug test package"; exit 1; }
    # Verify the instrumentation target from the actual binary manifest (not test source).
    "$aapt" dump xmltree --file AndroidManifest.xml "$testapk" > "$evidence/test-manifest.txt"
    python3 - "$package" "$evidence/test-manifest.txt" <<'PYTARGET'
import pathlib,re,sys
expected=sys.argv[1]
tree=pathlib.Path(sys.argv[2]).read_text()
target=re.findall(r'(?m)^\s*A:\s+(?:android:|http://schemas.android.com/apk/res/android:)targetPackage(?:\([^)]*\))?\s*=\s*"([^"]+)"',tree)
assert target==[expected], f"Incorrect or missing instrumentation target: {target!r}"
print("Verified exact instrumentation target",expected)
PYTARGET
    signer="$(dirname "$aapt")/apksigner"
    "$signer" verify --verbose --print-certs "$app" > "$evidence/app-debug-signer.txt"
    "$signer" verify --verbose --print-certs "$testapk" > "$evidence/test-debug-signer.txt"
    # Pinned apksigner emits V2 Signer rather than older Signer #1 lines.
    # Exact signer count, verified v2 scheme, DN and 64-hex certificate digest are mandatory.
    python3 - "$evidence/app-debug-signer.txt" "$evidence/test-debug-signer.txt" <<'PYCERT'
import pathlib,re,sys
def digest(path):
    text=pathlib.Path(path).read_text()
    assert re.findall(r'(?m)^Number of signers: (\d+)$',text)==["1"], path
    assert re.findall(r'(?m)^Verified using v2 scheme \(APK Signature Scheme v2\): (true|false)$',text)==["true"], path
    assert re.findall(r'(?m)^V2 Signer: certificate DN: (.+)$',text)==["C=US, O=Android, CN=Android Debug"], path
    cert=re.findall(r'(?m)^V2 Signer: certificate SHA-256 digest: ([0-9a-f]{64})$',text)
    assert len(cert)==1, path
    return cert[0]
assert digest(sys.argv[1])==digest(sys.argv[2]), "Diagnostic APK certificates do not match"
print("Verified one identical Android Debug v2 certificate for app and instrumentation APKs")
PYCERT
    sha256sum "$app" "$testapk" > "$evidence/debug-apks.sha256"
    ;;
  android)
    bash scripts/verify_android17_device.sh "$evidence"
    [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
    adb shell pm list packages | tr -d '\r' > "$RUNNER_TEMP/companion-emulator-packages.txt"
    if grep -E '^package:uk\.co\.traynor\.privategallery(\.|$)' "$RUNNER_TEMP/companion-emulator-packages.txt"; then
      echo 'Refusing pre-populated emulator'; exit 1
    fi
    printf 'fresh private gallery identity: absent before install\n' > "$evidence/emulator-clean.txt"
    adb shell cmd connectivity airplane-mode enable
    adb shell svc wifi disable
    adb shell svc data disable
    for i in $(seq 1 20); do
      [[ "$(adb shell settings get global airplane_mode_on | tr -d '\r')" == 1 && "$(adb shell settings get global wifi_on | tr -d '\r')" == 0 ]] && break
      sleep 1
    done
    [[ "$(adb shell settings get global airplane_mode_on | tr -d '\r')" == 1 ]]
    [[ "$(adb shell settings get global wifi_on | tr -d '\r')" == 0 ]]
    printf 'airplane_mode=1\nwifi_on=0\n' > "$evidence/emulator-radio-state.txt"
    sha256sum --check "$evidence/debug-apks.sha256"
    status=0
    ./gradlew connectedDebugAndroidTest "${gradle_args[@]}" "-Pandroid.testInstrumentationRunnerArguments.class=$case_id" || status=$?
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
print("Verified exact one executed Companion Test Edition diagnostic fixture")
PYVERIFY
    ;;
  *) exit 2 ;;
esac
