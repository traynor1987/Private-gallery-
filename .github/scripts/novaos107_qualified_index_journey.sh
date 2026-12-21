#!/usr/bin/env bash
# Bounded, model-equipped debug-derivative evidence for F03 only.
set -euo pipefail
umask 077
unset PYTHONOPTIMIZE
source=aa51b3ae8709ebbb1d8a100d296e1c18a390d39a
tree=9ef0e27af040aaec84fa1bfaa14caed56abd32de
branch=refs/heads/diagnostic/novaos107-v20-qualified-index-journey-witness-fix-once
workflow=.github/workflows/novaos107-qualified-index-journey.yml
helper=.github/scripts/novaos107_qualified_index_journey.sh
consumer=scripts/qualification_producer_receipt.py
transport=scripts/qualification_input_bundle.py
pin=scripts/qualification-producer-pin.json
fixture=app/src/photoIndexQualificationAndroidTest/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexQualifiedEnrollmentJourneyTest.kt
target=app/src/androidTest/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexQualifiedEnrollmentJourneyTest.kt
gate=app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexEnrollment.kt
device_gate=app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoDeviceScanSource.kt
root=$(realpath -e "${RUNNER_TEMP:?}")
[[ "$root" == "$RUNNER_TEMP" && "$root" != / && "$root" == /* ]]
evidence="$root/nova107-qualified-index-evidence"
bundle="$root/nova107-qualified-index-inputs"
work="$root/nova107-qualified-index-worktree"
verify() { [[ -f "$1" && ! -L "$1" && $(sha256sum -- "$1" | cut -d' ' -f1) == "$2" ]]; }
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == index && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git show -s --format=%P HEAD)" == "$source" ]]
  [[ "$(git rev-parse "$source^{tree}")" == "$tree" ]]
  [[ -z "$(git status --porcelain=v1 --untracked-files=all)" && -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
  python3 -B - "$source" "$branch" "$workflow" "$helper" "$consumer" "$transport" "$fixture" "$pin" <<'PYGUARD'
import json,os,subprocess,sys
from pathlib import Path
source,branch,*paths=sys.argv[1:]
event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes())
def need(ok,msg):
    if not ok: raise ValueError(msg)
need(event["before"]==source and event["after"]==os.environ["GITHUB_SHA"] and event["ref"]==branch,"Wrong source push")
need(all(event[k] is False for k in ("created","deleted","forced")),"Not a normal one-shot activation")
need(str(event["repository"]["id"])=="1374324372" and str(event["sender"]["id"])=="16270479" and event["repository"]["private"] is False,"Wrong owner/repository")
actual=subprocess.check_output(["git","diff","--name-status","--no-renames",source,"HEAD"]).decode().splitlines()
need(sorted(actual)==sorted("A\t"+p for p in paths),"Unexpected source delta")
need(json.loads(Path(paths[-1]).read_bytes()).get("status")=="INDEPENDENTLY_REVIEWED_EXACT_PRODUCER","Producer receipt remains unbound")
keys=("PRIVATE_GALLERY_STORE_FILE","PRIVATE_GALLERY_STORE_PASSWORD","PRIVATE_GALLERY_KEY_ALIAS","PRIVATE_GALLERY_KEY_PASSWORD","novaPhotoModelApprovedAssets","novaPhotoOwnedRuntimeAar","novaPhotoModelDiagnostic","novaPhotoModelDiagnosticAssets")
for key in keys:
    need(key not in os.environ and "ORG_GRADLE_PROJECT_"+key not in os.environ,"External signing/model configuration prohibited")
for p in (Path.home()/".gradle/gradle.properties",Path("gradle.properties")):
    if p.is_file():
        need(not any(line.strip().split("=",1)[0].strip() in keys for line in p.read_text().splitlines()),"Unapproved model or signing property")
PYGUARD
  [[ "$(git hash-object "$consumer")" == 60520492b9e5bde1b34ac40a09e61fbd9077c644 ]]
  [[ "$(git hash-object "$transport")" == 072b3e3d3d9207a8be8f3df943dd6fcd9f6425a2 ]]
  [[ "$(git hash-object docs/novaos107/photo-model-release-admission.json)" == c965943d2a5e46272079469dbc28c6a0a7557946 ]]
  [[ "$(git hash-object docs/novaos107/owned-runtime-production-pins.json)" == 54cb6417971eb46305e040e6945818623c58499a ]]
  verify "$gate" 29f5100158055c56ced56a5300ad11db2d35b091fe0085be876a369baa444d55
  verify "$fixture" 13e170b1caf56b489a35e24e34a72b11792c34fc3740da0f2337c3598ab5471a
  [[ ! -e "$target" && ! -L "$target" ]]
  grep -Fq 'fun ready():Boolean=false' "$device_gate"
  python3 -B scripts/verify_novaos107_owned_runtime.py gate >/dev/null
}
case "${1:?}" in
 guard)
   guard
   [[ ! -e "$bundle" && ! -L "$bundle" && ! -e "$work" && ! -L "$work" && ! -e "$evidence" && ! -L "$evidence" ]]
   mkdir -m 700 "$evidence"
   printf 'scope=DISPOSABLE_MODEL_EQUIPPED_DEBUG_INDEX_QUALIFICATION_NOT_CERTIFICATION\nrun=%s\nattempt=%s\nwrapper=%s\nsource=%s\nsource_tree=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$tree" >"$evidence/provenance.txt"
   sha256sum "$workflow" "$helper" "$consumer" "$transport" "$fixture" "$pin" "$gate" "$device_gate" >>"$evidence/provenance.txt"
   ;;
 toolchain)
   guard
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
   guard
   PYTHONPATH=scripts python3 -B "$consumer" "$bundle" "$evidence" "$pin"
   ;;
 android)
   guard
   unset GH_TOKEN GITHUB_TOKEN
   [[ -e "$bundle/onnxruntime.aar" && -d "$bundle/assets" && ! -e "$work" && ! -L "$work" ]]
   verify "$bundle/assets/photointelligence/semantic-uint8.onnx" 6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9
   verify "$bundle/assets/photointelligence/sensitive.onnx" 8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507
   verify "$bundle/assets/photointelligence/tokenizer.json" 6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35
   verify "$bundle/onnxruntime.aar" 8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e
   [[ $(wc -c < "$bundle/onnxruntime.aar") == 41165668 ]]
   mkdir "$evidence/device"
   bash scripts/verify_android17_device.sh "$evidence/device"
   mapfile -t devices < <(adb devices | tail -n +2 | awk 'NF{print $1 ":" $2}')
   [[ ${#devices[@]} == 1 && ${devices[0]} =~ ^emulator-[0-9]+:device$ ]]
   export ANDROID_SERIAL=${devices[0]%:device}
   [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 && "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" == 37 ]]
   packages=(uk.co.traynor.privategallery.hiddenprototype uk.co.traynor.privategallery.hiddenprototype.test)
   for package in "${packages[@]}"; do [[ -z "$(adb shell pm path "$package" | tr -d '\r')" ]]; done
   repo=$(git rev-parse --show-toplevel)
   clean_work() {
     for package in "${packages[@]}"; do adb uninstall "$package" >/dev/null 2>&1 || true; done
     if [[ -e "$work" ]]; then git -C "$repo" worktree remove --force "$work"; fi
   }
   trap 'clean_work' EXIT
   git worktree add --detach "$work" "$GITHUB_SHA"
   python3 - "$work/$gate" <<'PYGATE'
from pathlib import Path
import sys
p=Path(sys.argv[1]); data=p.read_bytes()
before=b"internal object PhotoIndexQualification {\n    fun ready():Boolean=false\n}"
after=b"internal object PhotoIndexQualification {\n    fun ready():Boolean=uk.co.traynor.privategallery.BuildConfig.DEBUG\n}"
if data.count(before)!=1: raise ValueError("Exact inactive gate not found")
p.write_bytes(data.replace(before,after))
PYGATE
   cp -- "$work/$fixture" "$work/$target"
   [[ "$(git -C "$work" diff --name-only)" == "$gate" && "$(git -C "$work" ls-files --others --exclude-standard)" == "$target" ]]
   cmp "$work/$device_gate" "$repo/$device_gate"
   cd "$work"
   args=(--init-script "$root/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --no-build-cache --console=plain -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace "-PnovaPhotoOwnedRuntimeAar=$bundle/onnxruntime.aar" "-PnovaPhotoModelApprovedAssets=$bundle/assets")
   app=app/build/outputs/apk/debug/app-debug.apk
   testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
   ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest "${args[@]}"
   [[ -f "$app" && ! -L "$app" && -f "$testapk" && ! -L "$testapk" ]]
   python3 -B scripts/photointelligence/verify_packaged_models.py "$app" "$bundle/onnxruntime.aar" >"$evidence/debug-package.json"
   apksigner=$(find "$ANDROID_HOME/build-tools" -name apksigner -type f | sort -V | tail -1)
   [[ -x "$apksigner" ]]
   "$apksigner" verify --print-certs "$app" >"$evidence/debug-app-signer.txt"
   "$apksigner" verify --print-certs "$testapk" >"$evidence/debug-test-signer.txt"
   [[ "$(grep '^Signer #1 certificate SHA-256 digest:' "$evidence/debug-app-signer.txt")" == "$(grep '^Signer #1 certificate SHA-256 digest:' "$evidence/debug-test-signer.txt")" ]]
   grep -F 'CN=Android Debug' "$evidence/debug-app-signer.txt"
   sha256sum "$app" "$testapk" >"$evidence/debug-apk-sha256.txt"
   case_name=uk.co.traynor.privategallery.core.photointelligence.PhotoIndexQualifiedEnrollmentJourneyTest#realHiddenControllerCreateReuseClearAndLock
   ./gradlew :app:connectedDebugAndroidTest "${args[@]}" "-Pandroid.testInstrumentationRunnerArguments.class=$case_name"
   sha256sum -c "$evidence/debug-apk-sha256.txt"
   python3 -B - "$case_name" "$source" "$tree" "$gate" "$target" "$evidence/index-proof.json" <<'PYTEST'
import hashlib,json,os,sys,xml.etree.ElementTree as E
from pathlib import Path
case,source,tree,gate,target,output=sys.argv[1:]
found=[]
for p in Path("app/build/outputs/androidTest-results/connected/debug").rglob("TEST-*.xml"):
    for c in E.parse(p).getroot().iter("testcase"):
        name=c.attrib["classname"]+"#"+c.attrib["name"]
        if any(x.tag in ("failure","error","skipped") for x in c):raise ValueError("Nonpassing index test")
        found.append(name)
if found!=[case]:raise ValueError("Wrong exact index qualification test identity")
d=lambda p:hashlib.sha256(Path(p).read_bytes()).hexdigest()
receipt={"scope":"DISPOSABLE_MODEL_EQUIPPED_DEBUG_INDEX_QUALIFICATION_NOT_CERTIFICATION","source":source,"tree":tree,"wrapper":os.environ["GITHUB_SHA"],"case":case,"decision":"PASS","gate_derivative_sha256":d(gate),"fixture_sha256":d(target)}
with Path(output).open("x") as f:json.dump(receipt,f,sort_keys=True)
PYTEST
   cd "$repo"
   clean_work
   trap - EXIT
   [[ ! -e "$work" && -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
   for package in "${packages[@]}"; do [[ -z "$(adb shell pm path "$package" | tr -d '\r')" ]]; done
   printf 'disposable app and test packages removed; exact committed production gate still disabled\n' >"$evidence/emulator-cleanup.txt"
   ;;
 cleanup)
   [[ -d "$evidence" && ! -L "$evidence" ]]
   if [[ -e "$work" ]]; then git worktree remove --force "$work"; fi
   rm -rf -- "$bundle"
   [[ ! -e "$bundle" && ! -e "$work" ]]
   printf 'runner-local admitted inputs and debug binaries disposed\n' >"$evidence/cleanup.txt"
   ;;
 *) exit 2 ;;
esac
