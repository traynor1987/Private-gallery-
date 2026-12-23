#!/usr/bin/env bash
# Focused corrective diagnostic only. Never release certification or production signing.
set -euo pipefail
umask 077
unset PYTHONOPTIMIZE
source=c637519c14772efade75bb01b218ef8f88bab148
tree=4aa0894835f7f3c2aaf35bc9453cba13a735d88a
branch=refs/heads/diagnostic/novaos107-post-v14-corrective-focus-v2
workflow=.github/workflows/novaos107-corrective-focus.yml
helper=.github/scripts/novaos107_corrective_focus.sh
consumer=scripts/qualification_producer_receipt.py
transport=scripts/qualification_input_bundle.py
pin=scripts/qualification-producer-pin.json
producer_source=cc1560b8ff46787f8f60632f7d9f688c79d1099b
root=$(realpath -e "${RUNNER_TEMP:?}")
[[ "$root" == "$RUNNER_TEMP" && "$root" != / && "$root" == /* ]]
evidence="$root/nova107-focused-preview-evidence"
bundle="$root/nova107-focused-preview-inputs"
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
guard() {
  [[ "${GITHUB_ACTIONS:?}" == true ]]
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == preview && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" && "${GITHUB_WORKFLOW_SHA:?}" == "${GITHUB_SHA:?}" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git show -s --format=%P HEAD)" == "$source" ]]
  [[ "$(git rev-parse "$source^{tree}")" == "$tree" ]]
  [[ -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
  [[ -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
  python3 -B - "$source" "$branch" "$workflow" "$helper" scripts/verify_novaos_fixture_context.sh <<'PYGUARD'
import hashlib,json,os,subprocess,sys
from pathlib import Path
source,branch,*paths=sys.argv[1:]
event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes())
def need(v,m):
    if not v: raise ValueError(m)
need(event["ref"]==branch and event["after"]==os.environ["GITHUB_SHA"],"Wrong event identity")
need((event["created"] is True and event["before"]=="0"*40) or (event["created"] is False and event["before"]==source),"Wrong first owner event")
need(all(event[k] is False for k in ("deleted","forced")),"Not a normal one-shot push")
need(str(event["repository"]["id"])=="1374324372" and str(event["sender"]["id"])=="16270479","Wrong repository or owner")
raw=subprocess.check_output(["git","diff","--name-only","--no-renames","-z",source,"HEAD"])
need(raw.endswith(b"\0") and sorted(raw[:-1].decode().split("\0"))==sorted(paths),"Unexpected wrapper delta")
p=Path("scripts/qualification-producer-pin.json")
need(json.loads(p.read_bytes()).get("status")=="INDEPENDENTLY_REVIEWED_EXACT_PRODUCER","Producer receipt remains unbound")
for name in ("PRIVATE_GALLERY_STORE_FILE","PRIVATE_GALLERY_STORE_PASSWORD","PRIVATE_GALLERY_KEY_ALIAS","PRIVATE_GALLERY_KEY_PASSWORD","novaPhotoModelApprovedAssets","novaPhotoOwnedRuntimeAar","novaPhotoModelDiagnostic","novaPhotoModelDiagnosticAssets"):
    need(name not in os.environ and "ORG_GRADLE_PROJECT_"+name not in os.environ,"External signing/model configuration prohibited")
for props in (Path.home()/".gradle/gradle.properties",Path("gradle.properties")):
    if props.is_file():
        need(not any(line.strip().split("=",1)[0].strip() in ("PRIVATE_GALLERY_STORE_FILE","PRIVATE_GALLERY_STORE_PASSWORD","PRIVATE_GALLERY_KEY_ALIAS","PRIVATE_GALLERY_KEY_PASSWORD") for line in props.read_text().splitlines()),"Signing property prohibited")
PYGUARD
  # Required F03 ordinary androidTest source must exist after final product rebind.
  [[ "$(git hash-object app/src/androidTest/java/uk/co/traynor/privategallery/core/photointelligence/PhotoVaultScanSourceTest.kt)" == 0d507d7348df2b8374a70433d9f4e2ce83805775 ]]
  grep -Fq "fun exactModelIndexedHiddenReviewRejectsTamperedOriginalOnReuse()" app/src/androidTest/java/uk/co/traynor/privategallery/core/photointelligence/PhotoVaultScanSourceTest.kt
  grep -Fq "fun exactModelIndexedScopeRetirementInvalidatesRetainedReview()" app/src/androidTest/java/uk/co/traynor/privategallery/core/photointelligence/PhotoVaultScanSourceTest.kt
  [[ "$(git hash-object "$consumer")" == 60520492b9e5bde1b34ac40a09e61fbd9077c644 ]]
  [[ "$(git hash-object "$transport")" == 072b3e3d3d9207a8be8f3df943dd6fcd9f6425a2 ]]
  [[ "$(git hash-object "$pin")" == 0222b42219ce78e48473048dc7742fef9f6cd947 ]]
  [[ "$(git hash-object docs/novaos107/photo-model-release-admission.json)" == c965943d2a5e46272079469dbc28c6a0a7557946 ]]
  [[ "$(git hash-object docs/novaos107/owned-runtime-production-pins.json)" == 54cb6417971eb46305e040e6945818623c58499a ]]
  [[ "$(git hash-object app/src/androidTest/java/uk/co/traynor/privategallery/launcher/CompanionReminderReview107UiTest.kt)" == 0819240a6c7ec46724bfce834f80b12503cbb4b2 ]]
  [[ "$(git hash-object app/src/androidTest/java/uk/co/traynor/privategallery/home2/TaskLocalRead107AndroidTest.kt)" == 545c0fbc8fcf5babb9369a79994841659cfea6ac ]]
  [[ "$(git hash-object app/src/androidTest/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexEnrollmentOwnerAndroidTest.kt)" == 3b4a68ee94289653c40c719ed654cb3005973d44 ]]
  [[ "$(git hash-object app/src/androidTest/java/uk/co/traynor/privategallery/core/companion/CompanionOutsideAdmissionTest.kt)" == cf0fd3f3df63e1db84607e76e4a4fd059aa2c645 ]]
  [[ "$(git hash-object app/src/androidTest/java/uk/co/traynor/privategallery/core/brain/PrimaryMemorySyncJourneyAndroidTest.kt)" == e8e2a735837a585cedb928dab43594e47cfb7f32 ]]
  [[ "$(git hash-object app/src/androidTest/java/uk/co/traynor/privategallery/core/home2/NovaNotesPresentation107Test.kt)" == 80e518e49f5b4140c466c5113642580ebff7dbb3 ]]
  python3 -B scripts/verify_novaos107_owned_runtime.py gate >/dev/null
  printf '%s  %s\n' 86b4c7c60d1f0cdbe25285f7f8b225d20fe296f7c52fc3180e125465d8b00d94 docs/novaos107/photo-model-release-admission.json | sha256sum -c --status
}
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
guard
gradle_args=(--init-script "$root/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --console=plain -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace)
model_args=("${gradle_args[@]}" "-PnovaPhotoOwnedRuntimeAar=$bundle/onnxruntime.aar" "-PnovaPhotoModelApprovedAssets=$bundle/assets")
case "${1:?}" in
 fixture-context)
   [[ "${GITHUB_JOB:?}" == preview ]]
   ;;
 guard)
   [[ ! -e "$evidence" && ! -L "$evidence" && ! -e "$bundle" && ! -L "$bundle" ]]
   mkdir -m 700 "$evidence"
   printf 'scope=CORRECTIVE_FOCUSED_DIAGNOSTIC_ONLY\nrun=%s\nattempt=%s\nwrapper=%s\nsource=%s\nsource_tree=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$tree" >"$evidence/provenance.txt"
   sha256sum "$workflow" "$helper" "$consumer" "$transport" "$pin" docs/novaos107/photo-model-release-admission.json docs/novaos107/owned-runtime-production-pins.json >> "$evidence/provenance.txt"
   ;;
 toolchain)
   bash scripts/prime_gradle95_ci.sh
   bash .github/scripts/prepare_build100_api37_sdk.sh
   PYTHONPATH=scripts python3 -B -c 'from novaos_security_shard_runtime import prepare_compose; prepare_compose()'
   bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$root/novaos100-compose-seed.gradle"
   sudo chmod 666 /dev/kvm
   "$ANDROID_HOME/emulator/emulator" -accel-check
   bash .github/scripts/prepare_api37_emulator_image.sh --bounded
   python3 scripts/verify_android17_sdk.py "$ANDROID_HOME" "$evidence/android17-sdk.json"
   ;;
 inputs)
   PYTHONPATH=scripts python3 -B "$consumer" "$bundle" "$evidence" "$pin"
   python3 -B - "$evidence/producer-reuse.json" "$producer_source" <<'PYORIGIN'
import json,sys
from pathlib import Path
r=json.loads(Path(sys.argv[1]).read_bytes())
if r.get("source")!=sys.argv[2] or r.get("scope")!="REUSED_EXACT_ADMITTED_INPUTS_ONLY":
    raise ValueError("Producer origin is not the exact admitted V17 source")
PYORIGIN
   ;;
 build)
   unset GH_TOKEN GITHUB_TOKEN
   bash scripts/no_secret_scan.sh >"$evidence/no-secret-scan.txt" 2>&1
   ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest "${model_args[@]}"
   [[ -f "$app" && ! -L "$app" && -f "$testapk" && ! -L "$testapk" ]]
   python3 -B scripts/photointelligence/verify_packaged_models.py "$app" "$bundle/onnxruntime.aar" >"$evidence/debug-package.json"
   sha256sum "$app" "$testapk" >"$evidence/debug-apk-sha256.txt"
   apksigner=$(find "$ANDROID_HOME/build-tools" -name apksigner -type f | sort -V | tail -1)
   [[ -x "$apksigner" ]]
   "$apksigner" verify --print-certs "$app" >"$evidence/debug-app-signer.txt"
   "$apksigner" verify --print-certs "$testapk" >"$evidence/debug-test-signer.txt"
   [[ "$(grep '^Signer #1 certificate SHA-256 digest:' "$evidence/debug-app-signer.txt")" == "$(grep '^Signer #1 certificate SHA-256 digest:' "$evidence/debug-test-signer.txt")" ]]
   grep -F 'CN=Android Debug' "$evidence/debug-app-signer.txt"
   ;;
 android)
   unset GH_TOKEN GITHUB_TOKEN
   mkdir -p "$evidence/device"
   bash scripts/verify_android17_device.sh "$evidence/device"
   adb shell wm size 1200x1800
   adb shell wm density 160
   adb shell input keyevent KEYCODE_WAKEUP
   adb shell wm dismiss-keyguard
   stock_home_diagnostic_preflight "$evidence/home-health.txt"
   sha256sum -c "$evidence/debug-apk-sha256.txt"
   status=0
   run_group() {
     local batch="$1" cases="$2" rc=0
     rm -rf app/build/outputs/androidTest-results/connected/debug app/build/outputs/connected_android_test_additional_output
     adb shell wm size 1200x1800
     adb shell wm density 160
     adb shell input keyevent KEYCODE_WAKEUP
     adb shell wm dismiss-keyguard
     adb shell input keyevent KEYCODE_HOME
     stock_home_diagnostic_preflight "$evidence/home-health.txt"
     local -a fixture_args=()
     if [[ "$batch" == vpn ]]; then
       fixture_args=(-Pandroid.testInstrumentationRunnerArguments.hiddenVpnConfig=/data/local/tmp/hidden-vpn1762.conf -Pandroid.testInstrumentationRunnerArguments.hiddenVpnOrigin=http://fixture.invalid -Pandroid.enableAdditionalTestOutput=true)
     fi
     ./gradlew :app:connectedDebugAndroidTest "${model_args[@]}" "-Pandroid.testInstrumentationRunnerArguments.class=$cases" -Pandroid.testInstrumentationRunnerArguments.novaosSecurityDisposableReminderFixture=true "${fixture_args[@]}" || rc=$?
     sha256sum -c "$evidence/debug-apk-sha256.txt" || return 1
     python3 -B - "$cases" "$evidence/batch-$batch.json" "$rc" <<'PYTEST' || status=1
import hashlib,json,sys,xml.etree.ElementTree as ET
from pathlib import Path
expected=sys.argv[1].split(","); found=[]; hashes={}
for p in sorted(Path("app/build/outputs/androidTest-results/connected/debug").rglob("TEST-*.xml")):
    raw=p.read_bytes()
    if b"<!DOCTYPE" in raw.upper() or b"<!ENTITY" in raw.upper(): raise ValueError("Unsafe result XML")
    hashes[p.name]=hashlib.sha256(raw).hexdigest()
    for c in ET.fromstring(raw).iter("testcase"):
        name=c.attrib["classname"]+"#"+c.attrib["name"]
        result="failed" if c.find("failure") is not None or c.find("error") is not None else "skipped" if c.find("skipped") is not None else "passed"
        found.append({"case":name,"result":result})
identities=[x["case"] for x in found]
result={"expected":sorted(expected),"observed":found,"gradle_exit":int(sys.argv[3]),"missing":sorted(set(expected)-set(identities)),"unexpected":sorted(set(identities)-set(expected)),"report_sha256":hashes}
Path(sys.argv[2]).write_text(json.dumps(result,sort_keys=True)+"\n")
if int(sys.argv[3]) or sorted(identities)!=sorted(expected) or any(x["result"]!="passed" for x in found): raise SystemExit(1)
PYTEST
   }
   run_group backup 'uk.co.traynor.privategallery.core.backup.BackupUi62Test#authenticatedPreviewDoesNotSurviveActualActivityRecreation,uk.co.traynor.privategallery.core.backup.BackupUi62Test#pendingPickerDoesNotSurviveActualActivityRecreation,uk.co.traynor.privategallery.core.backup.BackupUi62Test#recoveryInputDoesNotSurviveActualActivityRecreation'
   run_group widget 'uk.co.traynor.privategallery.launcher.NovaLauncherPlatform70Test#realResponsiveWidgetFixtureRetainsProviderTitleAndArtistAtFourByOneAndRebindsNoIdOnResize'
   run_group whatsup 'uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#localSelectionReviewKeepsExactSourceDateAndRetiresOnLock'
   # Prepare the existing isolated real WireGuard fixture only for the dedicated test.
   # Setup and cleanup both pass the exact authenticated context guard.
   sudo apt-get update -qq
   sudo apt-get install -y -qq wireguard-tools tcpdump iptables python3-cryptography tor
   fixture_cleanup() {
     local rc=$? cleanup_rc=0
     trap - EXIT
     adb shell rm -f /data/local/tmp/hidden-vpn1762.conf || cleanup_rc=1
     bash scripts/cleanup_hidden_vpn_fixture1762.sh || cleanup_rc=1
     printf '%s\n' "$cleanup_rc" > "$evidence/vpn-cleanup-status.txt"
     ((cleanup_rc==0)) || rc=1
     exit "$rc"
   }
   trap fixture_cleanup EXIT
   bash scripts/setup_hidden_vpn_fixture1762.sh
   adb push "$RUNNER_TEMP/private-gallery-vpn1762/client.conf" /data/local/tmp/hidden-vpn1762.conf
   adb shell chmod 600 /data/local/tmp/hidden-vpn1762.conf
   run_group vpn 'uk.co.traynor.privategallery.core.browser.hidden.HiddenPrivateAppsLive178Test#vpnCatalogueCrudLaunchAndRevocationUseAuthenticatedSeparateProcess'
   # Only the explicitly defined synthetic boolean/count diagnostics may leave the runner.
   python3 -B - "$evidence" <<'PYVPN'
import json,sys
from pathlib import Path
root=Path("app/build/outputs/connected_android_test_additional_output")
files=list(root.rglob("private-apps-new-session178-failure.json"))
if files:
    if len(files)!=1: raise ValueError("Ambiguous VPN diagnostic")
    p=files[0]
    if not p.is_file() or p.is_symlink() or p.stat().st_size>4096: raise ValueError("Invalid VPN diagnostic")
    data=json.loads(p.read_bytes())
    boolean_keys={"fresh_request","document_heading_visible","document_action_present","document_action_visible","controls_expand_visible","controls_collapse_visible","exit_visible","auth_visible","page_error_visible"}
    count_keys={"webview_count","webview_children"}
    if set(data)!=boolean_keys|count_keys or any(type(data[k]) is not bool for k in boolean_keys) or any(type(data[k]) is not int or not 0<=data[k]<=100000 for k in count_keys): raise ValueError("Unexpected VPN diagnostic")
    Path(sys.argv[1],"vpn-reopen-diagnostic.json").write_text(json.dumps(data,sort_keys=True)+"\n")
PYVPN
   [[ "$status" == 0 ]]
   ;;
 *) exit 2 ;;
esac
