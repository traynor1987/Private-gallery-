#!/usr/bin/env bash
# Admission-first temporary focused qualification, not full security certification.
set -euo pipefail
umask 077
unset PYTHONOPTIMIZE
source=6035995aec007c5409b880e6d288274bbe933dfc
tree=4f5339266b7a8fd6a5b1f39be138b304d2e827ee
branch=refs/heads/diagnostic/novaos112-model-v1
workflow=.github/workflows/novaos112-admitted-model-preview.yml
helper=.github/scripts/novaos112_admitted_model_preview.sh
consumer=scripts/qualification_producer_receipt.py
transport=scripts/qualification_input_bundle.py
pin=scripts/qualification-producer-pin.json
producer_source=cc1560b8ff46787f8f60632f7d9f688c79d1099b
root=$(realpath -e "${RUNNER_TEMP:?}")
[[ "$root" == "$RUNNER_TEMP" && "$root" != / && "$root" == /* ]]
evidence="$root/nova112-focused-preview-evidence"
bundle="$root/nova112-focused-preview-inputs"
runtime="$root/nova107-reviewed-runtime.aar"
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == preview && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" && "${GITHUB_WORKFLOW_SHA:?}" == "${GITHUB_SHA:?}" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git show -s --format=%P HEAD)" == "$source" ]]
  [[ "$(git rev-parse "$source^{tree}")" == "$tree" ]]
  [[ -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
  [[ -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
  python3 -B - "$source" "$branch" ".github/workflows/novaos112-admitted-model-preview.yml" ".github/scripts/novaos112_admitted_model_preview.sh" "docs/novaos112/qualification/verify_source_boundary.py" "docs/novaos112/qualification/source-review-6035995e.json" "docs/novaos112/qualification/verify_test_edition.py" "scripts/qualification_producer_receipt.py" "scripts/qualification_input_bundle.py" "scripts/qualification-producer-pin.json" <<'PYGUARD'
import hashlib,json,os,subprocess,sys
from pathlib import Path
source,branch,*paths=sys.argv[1:]
event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes())
def need(v,m):
    if not v: raise ValueError(m)
need(event["ref"]==branch and event["after"]==os.environ["GITHUB_SHA"],"Wrong event identity")
need((event["created"] is True and event["before"]=="0"*40) or (event["created"] is False and event["before"]==source),"Wrong initial owner push")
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
  [[ "$(git hash-object docs/novaos112/qualification/source-review-6035995e.json)" == 8fd3f430ca019820eef5b1114e622c68443085f7 ]]
  [[ "$(git hash-object docs/novaos112/qualification/verify_source_boundary.py)" == 7ac11f2efb1acc6e6a2ed559447dec6ad19aa087 ]]
  [[ "$(git hash-object docs/novaos112/qualification/verify_test_edition.py)" == 5f4c1e6982fd75b83548080fa30949aaf5ec5cbd ]]
  python3 -B docs/novaos112/qualification/verify_source_boundary.py
  [[ "$(git hash-object "$consumer")" == a5e05490fb3d11a5b23fee22f4140bad6081a19e ]]
  [[ "$(git hash-object "$transport")" == 072b3e3d3d9207a8be8f3df943dd6fcd9f6425a2 ]]
  [[ "$(git hash-object "$pin")" == c92a9751e018ff4d7a261a27463d63e3701e2bcc ]]
  [[ "$(git hash-object docs/novaos107/photo-model-release-admission.json)" == c965943d2a5e46272079469dbc28c6a0a7557946 ]]
  [[ "$(git hash-object docs/novaos107/owned-runtime-production-pins.json)" == 54cb6417971eb46305e040e6945818623c58499a ]]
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
 guard)
   [[ ! -e "$evidence" && ! -L "$evidence" && ! -e "$bundle" && ! -L "$bundle" ]]
   mkdir -m 700 "$evidence"
   printf 'scope=TEMPORARY_BUILD112_MODEL_EQUIPPED_QUALIFICATION_PREVIEW_ONLY\nrun=%s\nattempt=%s\nwrapper=%s\nsource=%s\nsource_tree=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$tree" >"$evidence/provenance.txt"
   sha256sum "$workflow" "$helper" "$consumer" "$transport" "docs/novaos112/qualification/verify_source_boundary.py" "docs/novaos112/qualification/source-review-6035995e.json" "docs/novaos112/qualification/verify_test_edition.py" "$pin" docs/novaos107/photo-model-release-admission.json docs/novaos107/owned-runtime-production-pins.json >> "$evidence/provenance.txt"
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
   unset GH_TOKEN GITHUB_TOKEN OPENAI_API_KEY
   (cd scripts/photointelligence && python3 -B -m unittest -v stage_packaged_models_test verify_packaged_models_test && python3 -B -O -m unittest -v stage_packaged_models_test verify_packaged_models_test) >"$evidence/model-host.txt" 2>&1
   bash scripts/no_secret_scan.sh >"$evidence/no-secret-scan.txt" 2>&1
   ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest "${model_args[@]}"
   # Exact selected JVM coverage only; the independent normal prepare still runs full testDebugUnitTest.
   [[ ! -e app/build/test-results/testDebugUnitTest ]]
   ./gradlew :app:testDebugUnitTest --tests 'uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest' --tests 'uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest' --tests 'uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest' "${model_args[@]}"
   python3 -B - "$evidence" <<'PYJVM'
import hashlib,json,sys,xml.etree.ElementTree as ET
from pathlib import Path
expected=["uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#crashWindowsQuarantineInsteadOfRevivingAnOlderApproval","uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#currentIndependentMarkerRetiresReplayedAndMissingAppFilesAcrossFreshObjects","uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#exactRouteBindingSurvivesReopenAcknowledgementAndRevocation","uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#explicitPendingRetryReceiptAndTerminalMetadataSurviveReopen","uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#legacyUnboundOutboxCannotAcquireNewRouteIdentity","uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest#boundsPreserveUnicodeAndRejectOversizedBodies","uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest#excerptsAreVerbatimAndNoMoreThanThree","uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest#whitespaceAndEmptyNoteDoNotCreateContent","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#alwaysGrantRequiresFreshExplicitChoiceAndRevocationWitness","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#hourGrantExactScopeClockExpiryAndReplayFailClosed","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#missingCorruptAndInterruptedStatesNeverReset","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#oneExactDispatchExpiresRevokesAndCannotSurviveRestart","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#onlyRestrictiveEnrollmentThenExactExplicitAskAndRevoke"]
classes=sorted({c.split("#")[0] for c in expected})
root=Path("app/build/test-results/testDebugUnitTest")
out=Path(sys.argv[1])
reports=sorted(root.glob("TEST-*.xml"))
if [p.name for p in reports]!=["TEST-"+cls+".xml" for cls in classes]:
    raise ValueError("Unexpected focused JVM report inventory")
found=[]; hashes={}
for p,cls in zip(reports,classes):
    if p.is_symlink() or not p.is_file() or not 0<p.stat().st_size<=500000:
        raise ValueError("Unsafe JVM report")
    b=p.read_bytes()
    if b"<!DOCTYPE" in b.upper() or b"<!ENTITY" in b.upper():
        raise ValueError("Forbidden XML construct")
    suite=ET.fromstring(b)
    rows=suite.findall("testcase")
    if suite.tag!="testsuite" or suite.get("name")!=cls or suite.get("tests")!=str(len(rows)) or any(suite.get(k)!="0" for k in ("failures","errors","skipped")):
        raise ValueError("Nonpassing JVM suite")
    if any(x.tag in ("failure","error","skipped") for x in suite.iter()):
        raise ValueError("Nonpassing JVM case")
    if any((x.text or "").strip() for tag in ("system-out","system-err") for x in suite.iter(tag)):
        raise ValueError("Unexpected JVM output; no raw logs retained")
    for row in rows:
        if row.get("classname")!=cls or not row.get("name"):
            raise ValueError("Invalid JVM case identity")
        found.append(cls+"#"+row.get("name"))
    name="jvm-"+p.name
    with (out/name).open("xb") as stream: stream.write(b)
    hashes[name]=hashlib.sha256(b).hexdigest()
if len(expected)!=13 or sorted(found)!=sorted(expected):
    raise ValueError("Wrong exact focused JVM identities")
with (out/"jvm-inventory.json").open("x") as stream:
    stream.write(json.dumps({"count":len(found),"cases":sorted(found),"failures":0,"errors":0,"skipped":0,"report_sha256":hashes},sort_keys=True)+"\n")
PYJVM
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
   group="${2:?}"
   [[ "$group" == whats-up || "$group" == other ]]
   unset GH_TOKEN GITHUB_TOKEN OPENAI_API_KEY
   mkdir -p "$evidence/device-$group"
   bash scripts/verify_android17_device.sh "$evidence/device-$group"
   stock_home_diagnostic_preflight "$evidence/home-health-$group.txt"
   adb shell cmd connectivity airplane-mode enable
   adb shell svc wifi disable
   adb shell svc data disable
   [[ "$(adb shell settings get global airplane_mode_on | tr -d '\r')" == 1 ]]
   printf 'fresh emulated device; airplane-mode on; wifi/data off; no API credentials\n' > "$evidence/network-scope-$group.txt"
   if [[ "$group" == other ]]; then
     cp -a "$evidence/device-other" "$evidence/device"
     cp "$evidence/home-health-other.txt" "$evidence/home-health.txt"
     cp "$evidence/network-scope-other.txt" "$evidence/network-scope.txt"
   fi
   sha256sum -c "$evidence/debug-apk-sha256.txt"
   if [[ "$group" == whats-up ]]; then
     cases="uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#activityCloudWizardIsReachableAndRefusesUnconfiguredProvider,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#launcherOpensSecureLocalConversationsAndWithholdsHeldText,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#localSelectionReviewKeepsExactSourceDateAndRetiresOnLock,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#openingAConversationClearsOnlyItsLocalBadge,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#webLinkConsentNeverOpensHiddenOrCoolingMessage"
     count=5
   else
     cases="uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#exactModelIndexedScopeRetirementInvalidatesRetainedReview,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#exactModelIndexedHiddenReviewRejectsTamperedOriginalOnReuse,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#hiddenOriginalIsReadOnlyAndOldEpochCannotReviewAfterUnlock,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#primaryReviewRequiresSeparateCurrentAuthentication,uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#realModelReviewedPrimarySelectionMovesOnlyVerifiedEncryptedCopy,uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#measuredPopulatedFullRestorePreservesOriginalsAndReportsOnlyRealWork,uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#retirementDuringMeasuredDestinationWriteNeverPublishesVerification,uk.co.traynor.privategallery.ExternalEditingLifecycle176Test#actualMatchedActivityResultIsRequiredAndFreshAuthenticationCannotRenewOldPrompt,uk.co.traynor.privategallery.ExternalEditingLifecycle176Test#hiddenResultNeverFallsBackToPrimaryAndRejectedBytesAreWiped,uk.co.traynor.privategallery.launcher.CompanionReminderReview107UiTest#incomingVisibleBodyWaitsForExactPersistedReadThenOffersWithoutRetoggle,uk.co.traynor.privategallery.home2.TaskLocalRead107AndroidTest#restrictiveMigrationExactReadReopenRevokeAndReplay,uk.co.traynor.privategallery.core.photointelligence.PhotoIndexEnrollmentOwnerAndroidTest#wrongOwnerAndDeviceFactoryAreDeniedBeforeIndexAccess,uk.co.traynor.privategallery.core.companion.CompanionOutsideAdmissionTest#incomingSignalPreferenceIsSeparateAndDefaultsOff,uk.co.traynor.privategallery.home2.TaskLocalRead107AndroidTest#durableHourAndAlwaysRequireForegroundExactReadsAndRevokeAcrossReopen,uk.co.traynor.privategallery.core.brain.PrimaryMemorySyncJourneyAndroidTest#individuallyReviewedMemoryQueuesSendsReadsAndRevokesAcrossFreshSpaces,uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryRequiresExactSavedOrdinarySourceAndNoDraftOrReplay,uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDialogIsExplicitAndKeepsSavedNoteAndTasksUnchanged,uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenSavedSourceChangesWhileVisible,uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenNotebookProtectionChangesWhileVisible,uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenDraftAppearsWhileVisible,uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenSpaceRetiresWhileVisible,uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#defaultsOffAndPermissionLossDestroysExpandedState,uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#dragUsesBothAxesWithoutLaunchingAnyDestination,uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#inwardSwipeMovesOnceWithoutRoutingAndTapStillOpens,uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#primaryAssistantActionsRemainVisibleWhileSecondaryToolsStartCollapsed,uk.co.traynor.privategallery.launcher.RemoteMessageWizard108UiTest#futureConsentDoesNotSendHistoryAndHistoryRequiresSeparateConfirmation,uk.co.traynor.privategallery.launcher.RemoteMessageWizard108UiTest#retryDoesNotAdvanceProgressUntilCaptureIsActuallyProcessed"
     count=27
   fi
   rm -rf app/build/outputs/androidTest-results/connected/debug
   trap 'status=$?; if [[ $status != 0 ]]; then adb shell dumpsys window displays | grep -E "mCurrentFocus=|mFocusedApp=" || true; adb shell dumpsys power | grep -m1 mWakefulness || true; fi; exit "$status"' EXIT
   ./gradlew :app:connectedDebugAndroidTest "${model_args[@]}" "-Pandroid.testInstrumentationRunnerArguments.class=$cases"
   sha256sum -c "$evidence/debug-apk-sha256.txt"
   python3 -B - "$cases" "$evidence/android-$group.json" "$count" <<'PYTEST'
import json,sys,xml.etree.ElementTree as ET
from pathlib import Path
expected=sys.argv[1].split(",")
found=[]
for p in Path("app/build/outputs/androidTest-results/connected/debug").rglob("TEST-*.xml"):
    for c in ET.parse(p).getroot().iter("testcase"):
        name=c.attrib["classname"]+"#"+c.attrib["name"]
        if any(x.tag in ("failure","error","skipped") for x in c): raise ValueError("Nonpassing "+name)
        found.append(name)
if len(expected)!=int(sys.argv[3]) or sorted(found)!=sorted(expected): raise ValueError("Wrong exact Android test identities")
Path(sys.argv[2]).write_text(json.dumps({"count":len(found),"cases":sorted(found),"failures":0,"errors":0,"skipped":0},sort_keys=True)+"\n")
PYTEST
   ;;
 merge-android)
   python3 -B - "$evidence" <<'PYMERGE'
import json,sys
from pathlib import Path
p=Path(sys.argv[1])
expected=["uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#exactModelIndexedScopeRetirementInvalidatesRetainedReview","uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#exactModelIndexedHiddenReviewRejectsTamperedOriginalOnReuse","uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#hiddenOriginalIsReadOnlyAndOldEpochCannotReviewAfterUnlock","uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#primaryReviewRequiresSeparateCurrentAuthentication","uk.co.traynor.privategallery.core.photointelligence.PhotoVaultScanSourceTest#realModelReviewedPrimarySelectionMovesOnlyVerifiedEncryptedCopy","uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#measuredPopulatedFullRestorePreservesOriginalsAndReportsOnlyRealWork","uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#retirementDuringMeasuredDestinationWriteNeverPublishesVerification","uk.co.traynor.privategallery.ExternalEditingLifecycle176Test#actualMatchedActivityResultIsRequiredAndFreshAuthenticationCannotRenewOldPrompt","uk.co.traynor.privategallery.ExternalEditingLifecycle176Test#hiddenResultNeverFallsBackToPrimaryAndRejectedBytesAreWiped","uk.co.traynor.privategallery.launcher.CompanionReminderReview107UiTest#incomingVisibleBodyWaitsForExactPersistedReadThenOffersWithoutRetoggle","uk.co.traynor.privategallery.home2.TaskLocalRead107AndroidTest#restrictiveMigrationExactReadReopenRevokeAndReplay","uk.co.traynor.privategallery.core.photointelligence.PhotoIndexEnrollmentOwnerAndroidTest#wrongOwnerAndDeviceFactoryAreDeniedBeforeIndexAccess","uk.co.traynor.privategallery.core.companion.CompanionOutsideAdmissionTest#incomingSignalPreferenceIsSeparateAndDefaultsOff","uk.co.traynor.privategallery.home2.TaskLocalRead107AndroidTest#durableHourAndAlwaysRequireForegroundExactReadsAndRevokeAcrossReopen","uk.co.traynor.privategallery.core.brain.PrimaryMemorySyncJourneyAndroidTest#individuallyReviewedMemoryQueuesSendsReadsAndRevokesAcrossFreshSpaces","uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryRequiresExactSavedOrdinarySourceAndNoDraftOrReplay","uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDialogIsExplicitAndKeepsSavedNoteAndTasksUnchanged","uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenSavedSourceChangesWhileVisible","uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenNotebookProtectionChangesWhileVisible","uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenDraftAppearsWhileVisible","uk.co.traynor.privategallery.core.home2.NovaNotesPresentation107Test#localSummaryDismissesWhenSpaceRetiresWhileVisible","uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#defaultsOffAndPermissionLossDestroysExpandedState","uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#dragUsesBothAxesWithoutLaunchingAnyDestination","uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#inwardSwipeMovesOnceWithoutRoutingAndTapStillOpens","uk.co.traynor.privategallery.launcher.NovaCompanion107UiTest#primaryAssistantActionsRemainVisibleWhileSecondaryToolsStartCollapsed","uk.co.traynor.privategallery.launcher.RemoteMessageWizard108UiTest#futureConsentDoesNotSendHistoryAndHistoryRequiresSeparateConfirmation","uk.co.traynor.privategallery.launcher.RemoteMessageWizard108UiTest#retryDoesNotAdvanceProgressUntilCaptureIsActuallyProcessed","uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#activityCloudWizardIsReachableAndRefusesUnconfiguredProvider","uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#launcherOpensSecureLocalConversationsAndWithholdsHeldText","uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#localSelectionReviewKeepsExactSourceDateAndRetiresOnLock","uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#openingAConversationClearsOnlyItsLocalBadge","uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#webLinkConsentNeverOpensHiddenOrCoolingMessage"]
found=[]
for group,count in (("whats-up",5),("other",27)):
    r=json.loads((p/f"android-{group}.json").read_text())
    if r["count"]!=count or any(r[k]!=0 for k in ("failures","errors","skipped")) or len(r["cases"])!=count:
        raise ValueError("Nonpassing group "+group)
    if any((".WhatsUpLauncherTest#" in c)!=(group=="whats-up") for c in r["cases"]):
        raise ValueError("Wrong group "+group)
    found.extend(r["cases"])
if len(found)!=32 or sorted(found)!=sorted(expected):
    raise ValueError("Exact combined Android inventory mismatch")
(p/"android-inventory.json").write_text(json.dumps({"count":32,"cases":sorted(found),"failures":0,"errors":0,"skipped":0},sort_keys=True)+"\n")
PYMERGE
   ;;
 restricted)
   # The exact release task gate requires permanent credentials. Never invoke
   # those tasks, never use a fake release signer, never claim release validation.
   unset GH_TOKEN GITHUB_TOKEN OPENAI_API_KEY
   ./gradlew :app:assembleRehearsalEdition "${model_args[@]}"
   mapfile -t apks < <(find app/build/outputs/apk/rehearsalEdition -type f -name '*.apk' | sort)
   [[ "${#apks[@]}" == 1 && ! -L "${apks[0]}" ]]
   python3 -B scripts/photointelligence/verify_packaged_models.py "${apks[0]}" "$bundle/onnxruntime.aar" >"$evidence/rehearsal-package.json"
   apksigner=$(find "$ANDROID_HOME/build-tools" -name apksigner -type f | sort -V | tail -1)
   if "$apksigner" verify "${apks[0]}" >"$evidence/rehearsal-unsigned.txt" 2>&1; then exit 1; fi
   grep -Ei 'DOES NOT VERIFY|missing.*META-INF|no signatures' "$evidence/rehearsal-unsigned.txt"
   python3 -B - "${apks[0]}" <<'PYUNSIGNED' >>"$evidence/rehearsal-unsigned.txt"
import struct,sys,zipfile
from pathlib import Path
p=Path(sys.argv[1])
with zipfile.ZipFile(p) as z:
    if any(n.upper().startswith("META-INF/") and (n.upper().endswith((".RSA",".DSA",".EC",".SF")) or n.upper().rsplit("/",1)[-1].startswith("SIG-")) for n in z.namelist()): raise ValueError("V1 signature material")
with p.open("rb") as f:
    f.seek(max(0,p.stat().st_size-65557))
    tail=f.read()
    e=tail.rfind(b"PK\x05\x06")
    if e<0 or e+22>len(tail): raise ValueError("Missing EOCD")
    comment_len=struct.unpack_from("<H",tail,e+20)[0]
    if e+22+comment_len!=len(tail): raise ValueError("Invalid EOCD")
    off=struct.unpack_from("<I",tail,e+16)[0]
    if off<16 or off>=p.stat().st_size or off==0xffffffff: raise ValueError("Unsupported central directory")
    f.seek(off-16)
    if f.read(16)==b"APK Sig Block 42": raise ValueError("APK signing block present")
print("No V1 signature material or APK signing block")
PYUNSIGNED
   analyzer=$(find "$ANDROID_HOME/cmdline-tools" -name apkanalyzer -type f | sort -V | tail -1)
   [[ -x "$analyzer" ]]
   "$analyzer" manifest print "${apks[0]}" >"$evidence/rehearsal-effective-manifest.xml"
   python3 -B docs/novaos112/qualification/verify_test_edition.py "$evidence/rehearsal-effective-manifest.xml" >"$evidence/rehearsal-manifest-check.txt"
   python3 -B - "$evidence/rehearsal-effective-manifest.xml" <<'PYMANIFEST'
import sys
from xml.etree import ElementTree as E
a="{http://schemas.android.com/apk/res/android}"
root=E.parse(sys.argv[1]).getroot()
app=root.find("application")
if app is None: raise ValueError("No APK application")
exports={}
names=set()
for c in app:
    if c.tag not in ("activity","activity-alias","receiver","service","provider"): continue
    name=c.get(a+"name")
    if not name or name in names: raise ValueError("Duplicate/unnamed component")
    names.add(name)
    exp=c.get(a+"exported")
    if exp not in ("true","false"): raise ValueError("Implicit component export")
    if exp=="true": exports[name]=c
launcher="uk.co.traynor.privategallery.TestEditionLauncherActivity"
profile="androidx.profileinstaller.ProfileInstallReceiver"
if set(exports)!={launcher,profile}: raise ValueError("Unexpected effective exported component "+repr(set(exports)))
if exports[profile].tag!="receiver" or exports[profile].get(a+"permission")!="android.permission.DUMP": raise ValueError("Profile receiver changed")
if exports[launcher].tag!="activity": raise ValueError("Launcher changed")
def filters(c):
    return sorted(tuple(sorted((x.tag,x.get(a+"name")) for x in f)) for f in c.findall("intent-filter"))
if filters(exports[launcher])!=[(("action","android.intent.action.MAIN"),("category","android.intent.category.LAUNCHER"))]: raise ValueError("Launcher filter mismatch")
if filters(exports[profile])!=sorted((("action","androidx.profileinstaller.action."+x),) for x in ("INSTALL_PROFILE","SKIP_FILE","SAVE_PROFILE","BENCHMARK_OPERATION")): raise ValueError("Profile receiver filter mismatch")
if exports[profile].get(a+"directBootAware")!="false" or exports[profile].get(a+"enabled")!="true": raise ValueError("Profile receiver flags changed")
print("Exact effective component export inventory verified")
PYMANIFEST
   # Both app variants are real local builds; allow only the existing explicitly
   # reviewed restricted lint policy, never expand its allowlist.
   ./gradlew :app:lintDebug "${model_args[@]}"
   lint_status=0
   ./gradlew :app:assembleRehearsalEdition :app:lintRehearsalEdition "${model_args[@]}" >"$root/nova107-preview-restricted-lint.txt" 2>&1 || lint_status=$?
   python3 -B docs/novaos112/qualification/verify_test_edition.py --lint app/build/reports/lint-results-rehearsalEdition.xml "$root/nova107-preview-restricted-lint.txt" "$lint_status" >"$evidence/rehearsal-lint-check.txt"
   printf 'debug_lint=PASS\nrehearsal_lint=PASS_EXISTING_STRICT_POLICY\nactual_release_lint=NOT_RUN_EXISTING_CREDENTIAL_GATE\n' >"$evidence/lint-scope.txt"
   ;;
 *) exit 2 ;;
esac

