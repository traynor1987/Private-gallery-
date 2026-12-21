#!/usr/bin/env bash
# Review recipe only. No APK assembly, signing, model runtime or paid provider.
set -euo pipefail
unset PYTHONOPTIMIZE
source=4dcf91b9a5e08fdc5f1ff21759a5b6e193ab6dfc
tree=fb5ec529be44b504d72b1f4c180fbf5bc70f0a17
parent=6f97eb53994339287e51e3f408729922fde52cb3
parent_tree=a4ed794bd51ee2c7de489de7283a234b86764f8f
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
branch=refs/heads/diagnostic/novaos107-v19-integrated-closure-compile-once
workflow=.github/workflows/novaos107-foundations-compile.yml
helper=.github/scripts/novaos107_foundations_compile.sh
inventory=.github/scripts/novaos107_foundations_compile_inventory.json
evidence=foundations-compile-evidence
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git show -s --format=%P HEAD)" == "$source" ]]
  [[ "$(git rev-parse "$source^{tree}")" == "$tree" && "$(git show -s --format=%P "$source")" == "$parent" && "$(git rev-parse "$parent^{tree}")" == "$parent_tree" ]]
  git merge-base --is-ancestor "$baseline" "$source"
  [[ -z "$(git status --porcelain --untracked-files=no)" ]]
  python3 - "$source" "$tree" "$parent" "$parent_tree" "$branch" "$helper" "$workflow" "$inventory" <<'PYGUARD'
import json, os, subprocess, sys
from pathlib import Path
source, tree, parent, parent_tree, branch, helper, workflow, inventory = sys.argv[1:]
e = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes())
assert e["before"] == source and e["ref"] == branch and e["after"] == os.environ["GITHUB_SHA"]
assert e["created"] is False and e["deleted"] is False and e["forced"] is False
assert str(e["repository"]["id"]) == "1374324372" and str(e["sender"]["id"]) == "16270479"
assert e["repository"]["private"] is False
def git(*args):
    return subprocess.check_output(["git",*args])
raw = git("diff","--name-only","--no-renames","-z",source,"HEAD")
assert raw.endswith(b"\0") and sorted(raw[:-1].decode().split("\0")) == sorted([helper,workflow,inventory])
inv = json.loads(Path(inventory).read_bytes())
assert (inv["schema"], inv["scope"],inv["source"],inv["tree"],inv["parent"],inv["parent_tree"]) == (1,"wave-e-three-track-compile-only",source,tree,parent,parent_tree)
def exact_delta(base,head):
    fields = git("diff","--raw","--no-abbrev","--no-renames","-z",base,head).split(b"\0")
    assert fields.pop() == b"" and len(fields) % 2 == 0
    entries = []
    for head,path in zip(fields[::2],fields[1::2],strict=True):
        oldmode,newmode,oldsha,newsha,status = head.decode().split()
        assert oldmode.startswith(":") and status in ("A","M")
        def blob(mode,sha):
            if mode == "000000":
                assert sha == "0"*40
                return None
            assert mode in ("100644","100755")
            return {"sha":sha,"mode":mode,"type":"blob"}
        entries.append({"path":path.decode(),"old":blob(oldmode[1:],oldsha),"new":blob(newmode,newsha)})
    return sorted(entries,key=lambda x:x["path"])
entries = exact_delta(parent,source)
assert entries == inv["delta"] and len(entries) == 21
v18_previous="cc1560b8ff46787f8f60632f7d9f688c79d1099b"
v18_previous_tree="b1298f9ad8a15ab14b3e8e74686c831300d79153"
assert (inv["v18_previous"],inv["v18_previous_tree"])==(v18_previous,v18_previous_tree)
assert git("show","-s","--format=%P",parent).decode().strip()==v18_previous
assert git("rev-parse",v18_previous+"^{tree}").decode().strip()==v18_previous_tree
assert exact_delta(v18_previous,parent)==inv["v18_delta"] and len(inv["v18_delta"])==22
parent=v18_previous
v17_previous="1b1ec1dbac0e34d0f671b91498d4aa7424e6a482"
v17_previous_tree="7a1b91812668dad105c48d1a49dc088571322ee0"
assert (inv["v17_previous"],inv["v17_previous_tree"])==(v17_previous,v17_previous_tree)
assert git("show","-s","--format=%P",parent).decode().strip()==v17_previous
assert git("rev-parse",v17_previous+"^{tree}").decode().strip()==v17_previous_tree
assert exact_delta(v17_previous,parent)==inv["v17_delta"] and len(inv["v17_delta"])==2
parent=v17_previous
v16_previous="9972e4d41829da0603516f6f04b05b6494449de0"
v16_previous_tree="ea71d43b0c58a979dcef818e467b2faf19248818"
assert (inv["v16_previous"],inv["v16_previous_tree"])==(v16_previous,v16_previous_tree)
assert git("show","-s","--format=%P",parent).decode().strip()==v16_previous
assert git("rev-parse",v16_previous+"^{tree}").decode().strip()==v16_previous_tree
assert exact_delta(v16_previous,parent)==inv["v16_delta"] and len(inv["v16_delta"])==18
parent=v16_previous
v15_previous="89a2c2c4b56d47ef4791b5b18cc3f2d3fe2f8c26"
v15_previous_tree="11a832472656d38d6589701bae06c69def2a8136"
assert (inv["v15_previous"],inv["v15_previous_tree"])==(v15_previous,v15_previous_tree)
assert git("show","-s","--format=%P",parent).decode().strip()==v15_previous
assert git("rev-parse",v15_previous+"^{tree}").decode().strip()==v15_previous_tree
assert exact_delta(v15_previous,parent)==inv["v15_delta"] and len(inv["v15_delta"])==14
parent=v15_previous
v14_previous="385c637026c10726d0f95a52067e694e00ea49e8"
v14_previous_tree="ad1a57ea2c2da97c44e9dbae98acb51faad6fee9"
assert (inv["v14_previous"],inv["v14_previous_tree"])==(v14_previous,v14_previous_tree)
assert git("show","-s","--format=%P",parent).decode().strip()==v14_previous
assert git("rev-parse",v14_previous+"^{tree}").decode().strip()==v14_previous_tree
assert exact_delta(v14_previous,parent)==inv["v14_delta"] and len(inv["v14_delta"])==52
parent=v14_previous
prior={cls+"#"+name for cls,methods in inv["prior_jvm"].items() for name in methods}
focused={cls+"#"+name for cls,methods in inv["v15_focused_jvm"].items() for name in methods}
assert len(prior)==222 and len(focused)==34
assert focused-prior=={
    "uk.co.traynor.privategallery.core.photointelligence.PhotoIndexEnrollmentGateTest#hardQualificationGateDeniesWithoutCallingOwnerFactory",
    "uk.co.traynor.privategallery.core.photointelligence.PhotoIndexEnrollmentProbeTest#explicitCreationAndAuthenticatedReuseAreDistinctExclusiveScopes"}
assert inv["prior_compiler"]=={"run":50814483135,"job":156820783200,"artifact":17442794768,
    "artifact_sha256":"c132606c5d43095784bd4dc6b99883086eea9c8b4c705c4ac3b5b5147cf3916c",
    "scope":"V14 full 222 development JVM identities; V15 focused 34, not full rerun"}
v16={cls+"#"+name for cls,methods in inv["v16_focused_jvm"].items() for name in methods}
assert len(v16)==8
assert v16-(prior|focused)=={
    "uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicyTest#selectedNotificationRequiresFreshExplicitAuthorityBeforeReading",
    "uk.co.traynor.privategallery.core.photointelligence.PhotoDeviceIndexOriginalTest#exactReadableIdentityIncludesSourceAndBytes",
    "uk.co.traynor.privategallery.core.photointelligence.PhotoDeviceIndexOriginalTest#boundsAndMalformedProviderReadsFailClosed",
    "uk.co.traynor.privategallery.core.photointelligence.PhotoDeviceIndexOriginalTest#observedRevocationAndExactRowChangeRetireOriginal",
    "uk.co.traynor.privategallery.core.photointelligence.PhotoDeviceIndexQualificationGateTest#deviceQualificationRemainsIndependentAndDisabled"}
assert inv["v15_compiler"]=={"run":50816282103,"job":156826992046,"artifact":17445431312,"artifact_sha256":"f0d8506e7be7a967c8fbeafdd4b4818830e7a3b1419b3e6737b09625a9451191","scope":"V15 focused 34 development identities; V14 full 222 retained"}
assert inv["v16_compiler"]=={"run":50836539102,"job":156897238895,"artifact":17453601579,"artifact_sha256":"d7eb6fe825c5ce2ff99f1dc00d1443dc8d0fddf754615a0e16d787511e6e3f64","scope":"V16 focused 8; V14 full 222 and V15 focused 34 retained"}
current={cls+"#"+name for cls,methods in inv["v18_jvm"].items() for name in methods}
assert len(current)==12
assert current-(prior|focused|v16)=={"uk.co.traynor.privategallery.core.companion.CompanionIncomingSignalPolicyTest#defaultDeniedAndNoReplayOutsideExactVisibleLease",
    "uk.co.traynor.privategallery.core.companion.CompanionIncomingSignalPolicyTest#onlyNewDurableEligibleSourceAndOneGenericMarker",
    "uk.co.traynor.privategallery.core.companion.CompanionIncomingSignalPolicyTest#expirySourceRevocationAndProtectionRetireMarker",
    "uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#onlyRestrictiveEnrollmentThenExactExplicitAskAndRevoke",
    "uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#missingCorruptAndInterruptedStatesNeverReset",
    "uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#oneExactDispatchExpiresRevokesAndCannotSurviveRestart"}
assert current=={"uk.co.traynor.privategallery.core.companion.CompanionIncomingSignalPolicyTest#defaultDeniedAndNoReplayOutsideExactVisibleLease",
    "uk.co.traynor.privategallery.core.companion.CompanionIncomingSignalPolicyTest#onlyNewDurableEligibleSourceAndOneGenericMarker",
    "uk.co.traynor.privategallery.core.companion.CompanionIncomingSignalPolicyTest#expirySourceRevocationAndProtectionRetireMarker",
    "uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#onlyRestrictiveEnrollmentThenExactExplicitAskAndRevoke",
    "uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#missingCorruptAndInterruptedStatesNeverReset",
    "uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#oneExactDispatchExpiresRevokesAndCannotSurviveRestart",
    "uk.co.traynor.privategallery.core.photointelligence.PhotoIndexEnrollmentGateTest#hardQualificationGateDeniesWithoutCallingOwnerFactory",
    "uk.co.traynor.privategallery.core.photointelligence.PhotoIndexEnrollmentProbeTest#explicitCreationAndAuthenticatedReuseAreDistinctExclusiveScopes",
    "uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicyTest#explicitGatePrecedesMessageRead",
    "uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicyTest#literalBoundedSuggestionIsNotAParsedDueDate",
    "uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicyTest#ownerInputIsExplicitAndSeparatelyGated",
    "uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicyTest#selectedNotificationRequiresFreshExplicitAuthorityBeforeReading"}
assert inv["v18_compiler"]=={"run":50864774928,"job":156995783691,"artifact":17466605782,"artifact_sha256":"630f240b86d6c827d547e157d2748991cbcf815fe868e09f1768c0b6583ecf98","scope":"V18 focused 12; earlier development receipts retained"}
v19_focused={cls+"#"+name for cls,methods in inv["jvm"].items() for name in methods}
assert len(v19_focused)==13 and v19_focused==set(["uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#currentIndependentMarkerRetiresReplayedAndMissingAppFilesAcrossFreshObjects","uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#crashWindowsQuarantineInsteadOfRevivingAnOlderApproval","uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#explicitPendingRetryReceiptAndTerminalMetadataSurviveReopen","uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#exactRouteBindingSurvivesReopenAcknowledgementAndRevocation","uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest#legacyUnboundOutboxCannotAcquireNewRouteIdentity","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#onlyRestrictiveEnrollmentThenExactExplicitAskAndRevoke","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#missingCorruptAndInterruptedStatesNeverReset","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#oneExactDispatchExpiresRevokesAndCannotSurviveRestart","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#hourGrantExactScopeClockExpiryAndReplayFailClosed","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest#alwaysGrantRequiresFreshExplicitChoiceAndRevocationWitness","uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest#excerptsAreVerbatimAndNoMoreThanThree","uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest#boundsPreserveUnicodeAndRejectOversizedBodies","uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest#whitespaceAndEmptyNoteDoNotCreateContent"])
v13_previous="56f6631dabb3e15b032d89dc00cb15e27c8e12c3"
v13_previous_tree="476d837ad08cce973487f070e31a72a4e754f349"
assert (inv["v13_previous"],inv["v13_previous_tree"])==(v13_previous,v13_previous_tree)
assert git("show","-s","--format=%P",parent).decode().strip()==v13_previous
assert git("rev-parse",v13_previous+"^{tree}").decode().strip()==v13_previous_tree
assert exact_delta(v13_previous,parent)==inv["v13_delta"] and len(inv["v13_delta"])==33
parent=v13_previous
v12_previous = "31d53a66942d0d8f12d5ee8947cfe0ea92b42a3e"
v12_previous_tree = "1da0a93f7d91451a07a258a81dbd1bd5d67e173d"
assert (inv["v12_previous"], inv["v12_previous_tree"]) == (v12_previous, v12_previous_tree)
assert git("show","-s","--format=%P",parent).decode().strip() == v12_previous
assert git("rev-parse",v12_previous+"^{tree}").decode().strip() == v12_previous_tree
assert exact_delta(v12_previous,parent) == inv["v12_delta"] and len(inv["v12_delta"]) == 41
parent = v12_previous
v11_previous = "e8c08924b8eff2ed9e096093d38fd1b24ae13719"
v11_previous_tree = "0eb6e721ba2a2c121922f61352191d8e67b4aed8"
assert (inv["v11_previous"], inv["v11_previous_tree"]) == (v11_previous, v11_previous_tree)
assert git("show","-s","--format=%P",parent).decode().strip() == v11_previous
assert git("rev-parse",v11_previous+"^{tree}").decode().strip() == v11_previous_tree
assert exact_delta(v11_previous,parent) == inv["v11_delta"] and len(inv["v11_delta"]) == 23
parent = v11_previous
predecessor = "a7af9afadd63e3de2a7ac8e5b1152199722e8b0f"
predecessor_tree = "739f6e151fe7c023c37fcb9e38aaac10bb820aef"
assert (inv["predecessor"], inv["predecessor_tree"]) == (predecessor, predecessor_tree)
assert git("show","-s","--format=%P",parent).decode().strip() == predecessor
assert git("rev-parse",predecessor+"^{tree}").decode().strip() == predecessor_tree
previous = exact_delta(predecessor,parent)
assert previous == inv["predecessor_delta"] and len(previous) == 92
earliest = "afee67b02b931e20f25c2037612ac1bfc2dc384f"
earliest_tree = "d97ed3557958ddcd717762fac1aeed7eac757f57"
assert (inv["earliest"], inv["earliest_tree"]) == (earliest, earliest_tree)
assert git("show","-s","--format=%P",predecessor).decode().strip() == earliest
assert git("rev-parse",earliest+"^{tree}").decode().strip() == earliest_tree
initial = exact_delta(earliest,predecessor)
assert initial == inv["earliest_delta"] and len(initial) == 79
retained = "3693d0b94a002b00ea74d37ad9fcff9451b72470"
retained_tree = "7e806808f208126cee0835c4b6ba39b9d7234338"
assert (inv["retained_ancestor"], inv["retained_ancestor_tree"]) == (retained, retained_tree)
assert git("show","-s","--format=%P",earliest).decode().strip() == retained
assert git("rev-parse",retained+"^{tree}").decode().strip() == retained_tree
assert exact_delta(retained,earliest) == inv["retained_ancestor_delta"] and len(inv["retained_ancestor_delta"]) == 49
# Canonical admission is qualification-only approved. This lane still stages no model bytes.
import hashlib
sys.path.insert(0,str(Path("scripts/photointelligence").resolve()))
sys.path.insert(0,str(Path("scripts").resolve()))
from stage_packaged_models import admission_pins,NOTICE_NAMES
from verify_novaos107_owned_runtime import gate as owned_runtime_gate
from verify_packaged_models import AAR_SHA256,NATIVE_PINS
def hashed_regular(path,limit):
    assert path.is_file() and not path.is_symlink() and 0 < path.stat().st_size <= limit
    return hashlib.sha256(path.read_bytes()).hexdigest()
admission_path=Path("docs/novaos107/photo-model-release-admission.json")
pin_path=Path("docs/novaos107/owned-runtime-production-pins.json")
assert hashed_regular(admission_path,5_000_000)==inv["approved_admission_sha256"]
approval=json.loads(admission_path.read_bytes())
pins=admission_pins(approval)
assert len(pins)==33 and set(approval["required_notices"])==NOTICE_NAMES
assert set(approval["notice_candidate_paths"])==NOTICE_NAMES
assert approval["candidate_notice_digests"]==approval["required_notices"]
for name,path in approval["notice_candidate_paths"].items():
    expected=Path("docs/novaos107/photo-model-attribution-review/v8-staged-notice-candidate/notices")/name
    assert Path(path)==expected
    assert hashed_regular(expected,5_000_000)==approval["required_notices"][name]==pins["licenses/"+name][2]
record=approval["approval"]
assert record["owner_all_temporary_qualification_artifact_recipients_confirmed"] is True
assert record["source_commit"]=="385c637026c10726d0f95a52067e694e00ea49e8"
assert record["source_tree"]=="ad1a57ea2c2da97c44e9dbae98acb51faad6fee9"
review=Path("docs/novaos107/photo-model-attribution-review/final-qualification-notice-engineering-receipt.json")
assert Path(record["review_receipt"])==review
assert hashed_regular(review,5_000_000)==record["review_receipt_sha256"]==inv["approved_review_receipt_sha256"]
assert hashed_regular(pin_path,100_000)==inv["approved_runtime_pin_sha256"]
resolved=owned_runtime_gate()
assert resolved["aar_sha256"]==AAR_SHA256 and resolved["native_sha256"]==NATIVE_PINS
# Diagnostic and approved model inputs and production signing cannot be injected.
for key in ("novaPhotoModelApprovedAssets","novaPhotoOwnedRuntimeAar","novaPhotoModelDiagnostic","novaPhotoModelDiagnosticAssets","novaosSynthetic107","PRIVATE_GALLERY_STORE_FILE","PRIVATE_GALLERY_STORE_PASSWORD","PRIVATE_GALLERY_KEY_ALIAS","PRIVATE_GALLERY_KEY_PASSWORD"):
    assert key not in os.environ and ("ORG_GRADLE_PROJECT_"+key) not in os.environ
PYGUARD
}
guard
mkdir -p "$evidence"
gradle_args=(--init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --console=plain -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace)
case "${1:?}" in
  guard)
    printf 'run=%s\nattempt=%s\nwrapper=%s\nsource=%s\nsource_tree=%s\nscope=V19 FOCUSED MEMORY/TASKS/NOTES DEVELOPMENT COMPILE AND HOST ONLY; V14/V15/V16/V18 PASSING RECEIPTS RETAINED; V19 FOCUSED JVM 13\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$tree" > "$evidence/provenance.txt"
    sha256sum "$helper" "$workflow" "$inventory" >> "$evidence/provenance.txt"
    ;;
  prepare)
    bash scripts/prime_gradle95_ci.sh
    bash .github/scripts/prepare_build100_api37_sdk.sh
    PYTHONPATH=scripts python3 -B -c 'from novaos_security_shard_runtime import prepare_compose; prepare_compose()'
    bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle"
    python3 scripts/verify_android17_sdk.py "$ANDROID_HOME" "$evidence/android17-sdk.json"
    ;;
  compile)
    # Compile ordinary debug + instrumentation sources; no emulator or APK assembly.
    ./gradlew :app:compileDebugKotlin :app:compileDebugJavaWithJavac :app:compileDebugAndroidTestKotlin :app:compileDebugAndroidTestJavaWithJavac "${gradle_args[@]}"
    printf 'Debug and Android instrumentation source compilation passed; Android tests NOT executed.\n' > "$evidence/android-compile.txt"
    ;;
  host)
    work=$(mktemp -d "$RUNNER_TEMP/novaos107-foundations-host.XXXXXX")
    trap 'rm -rf "$work"' EXIT
    javac --release 17 -d "$work" \
      app/src/main/java/uk/co/traynor/privategallery/core/camera/CaptureInputGate.java \
      app/src/main/java/uk/co/traynor/privategallery/core/camera/CameraRevocationCleanup.java \
      app/src/test/java/uk/co/traynor/privategallery/core/camera/CameraRevocationCleanupChecks.java \
      app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexRecordCipher.java \
      scripts/tests/PhotoIndexRecordCipherChecks.java \
      app/src/main/java/uk/co/traynor/privategallery/core/hidden/HiddenRecordStore.java \
      app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexDurableWitness.java \
      app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexStore.java \
      scripts/tests/PhotoIndexStoreTest.java \
      app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexConsent.java \
      scripts/tests/PhotoIndexConsentChecks.java \
      app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoReviewPermissionScope.java \
      app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoReviewLifecyclePolicy.java \
      app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoReviewPolicy.java \
      scripts/tests/PhotoReviewPermissionScopeChecks.java \
      app/src/test/java/uk/co/traynor/privategallery/core/photointelligence/PhotoReviewLifecyclePolicyTest.java
    java -cp "$work" uk.co.traynor.privategallery.core.camera.CameraRevocationCleanupChecks | tee "$evidence/camera-host.txt"
    grep -Fx '10 camera revocation cleanup checks passed' "$evidence/camera-host.txt"
    java -cp "$work" PhotoIndexRecordCipherChecks | tee "$evidence/index-host.txt"
    grep -Fx 'PASS 36 encrypted index foundation assertions' "$evidence/index-host.txt"
    java -cp "$work" uk.co.traynor.privategallery.core.photointelligence.PhotoIndexStoreTest | tee "$evidence/catalogue-host.txt"
    grep -Fx 'PhotoIndexStoreTest: 69 assertions passed' "$evidence/catalogue-host.txt"
    java -cp "$work" uk.co.traynor.privategallery.core.photointelligence.PhotoIndexConsentChecks | tee "$evidence/index-consent-host.txt"
    grep -Fx 'PhotoIndexConsentChecks: 37 assertions passed' "$evidence/index-consent-host.txt"
    java -cp "$work" uk.co.traynor.privategallery.core.photointelligence.PhotoReviewPermissionScopeChecks | tee "$evidence/review-permission-host.txt"
    grep -Fx 'PhotoReviewPermissionScopeChecks: 28 assertions passed' "$evidence/review-permission-host.txt"
    java -cp "$work" uk.co.traynor.privategallery.core.photointelligence.PhotoReviewLifecyclePolicyTest | tee "$evidence/review-lifecycle-host.txt"
    grep -Fx '36 assertions passed' "$evidence/review-lifecycle-host.txt"
    bash scripts/no_secret_scan.sh 2>&1 | tee "$evidence/no-secret-scan.txt"
    # Canonical approval is verified, but the compile lane must remain model-free.
    PYTHONPATH=scripts/photointelligence:scripts python3 -B - <<'PYMODEL' | tee "$evidence/model-admission-host.txt"
import copy,json
from pathlib import Path
from stage_packaged_models import admission_pins
from verify_novaos107_owned_runtime import gate
path=Path("docs/novaos107/photo-model-release-admission.json")
raw=path.read_bytes()
canonical=json.loads(raw)
assert canonical["status"]=="approved" and len(admission_pins(canonical))==33
assert gate()["status"]=="reviewed"
def refuses(record,description):
    try:
        admission_pins(record)
    except ValueError:
        print(description+" rejected")
    else:
        raise AssertionError(description+" admitted")
pending=copy.deepcopy(canonical)
pending["status"]="pending"
pending["approval"]=None
refuses(pending,"Pending admission fixture")
bad=copy.deepcopy(canonical)
bad["model_sources"]["semantic"]["sha256"]="0"*64
refuses(bad,"Tampered exact model identity fixture")
bad=copy.deepcopy(canonical)
bad["required_notices"].pop(next(iter(bad["required_notices"])))
refuses(bad,"Missing required redistribution notice fixture")
bad=copy.deepcopy(canonical)
bad["required_notices"][next(iter(bad["required_notices"]))]=None
refuses(bad,"Unapproved redistribution notice digest fixture")
assert path.read_bytes()==raw
print("Approved canonical pins verified; no model asset or runtime bytes staged")
PYMODEL
    (cd scripts/photointelligence && python3 -B -m unittest -v stage_packaged_models_test verify_packaged_models_test) 2>&1 | tee "$evidence/model-package-fixtures.txt"
    if python3 scripts/photointelligence/verify_packaged_models.py "$RUNNER_TEMP/no-such.apk" "$RUNNER_TEMP/no-such.aar" > "$evidence/missing-runtime-refusal.txt" 2>&1; then
        exit 1
    fi
    grep -F 'Runtime AAR digest differs from approved diagnostic' "$evidence/missing-runtime-refusal.txt"
    # Synthetic localhost-only memory transport/deployment contract fixtures.
    (cd scripts/cloud_teacher && python3 -B -m unittest -q test_memory_deployment test_budget test_connection86 test_http_accounting test_memory_sync test_memory_sync_route test_protocol test_server) 2>&1 | tee "$evidence/cloud-memory-host.txt"
    grep -E '^Ran 63 tests? in ' "$evidence/cloud-memory-host.txt"
    grep -Fx 'OK' "$evidence/cloud-memory-host.txt"
    ;;
  jvm)
    mapfile -t classes < <(python3 - "$inventory" <<'PY'
import json,sys
print("\n".join(sorted(json.load(open(sys.argv[1]))["jvm"])))
PY
)
    filters=()
    for class in "${classes[@]}"; do filters+=(--tests "$class"); done
    [[ "${#classes[@]}" == 3 ]]
    ./gradlew :app:testDebugUnitTest "${filters[@]}" "${gradle_args[@]}"
    # Retain exact test case identity/result text only; no XML stdout payload or app data.
    PYTHONPATH=scripts python3 -B - "$inventory" <<'PYJVM'
import json,sys
from pathlib import Path
from verify_novaos99_full_evidence import xml_cases
wanted = json.load(open(sys.argv[1]))["jvm"]
expected = {f"{cls}#{name}" for cls,methods in wanted.items() for name in methods}
actual = xml_cases(Path("app/build/test-results/testDebugUnitTest"))
assert len(expected) == 13 and set(actual) == expected, (sorted(expected-set(actual)),sorted(set(actual)-expected))
Path("foundations-compile-evidence/jvm-inventory.txt").write_text("\n".join(sorted(actual))+"\n")
print("Exact passing V19 focused development JVM identities:", len(actual))
PYJVM
    ;;
  *) exit 2 ;;
esac
