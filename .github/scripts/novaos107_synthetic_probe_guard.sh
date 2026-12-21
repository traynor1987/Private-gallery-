#!/usr/bin/env bash
set -euo pipefail
unset PYTHONOPTIMIZE
source_sha=a372b39f229f4f29a981203ceccd6dbb8db44435
source_tree=d244bee76540f0a82de0f78277388c1aea19eac4
integrated=89a2c2c4b56d47ef4791b5b18cc3f2d3fe2f8c26
integrated_tree=11a832472656d38d6589701bae06c69def2a8136
branch=refs/heads/diagnostic/novaos107-v14-approved-model-free-runtime-once
helper=.github/scripts/novaos107_synthetic_probe_guard.sh
workflow=.github/workflows/novaos107-synthetic-probe.yml
[[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 && "${GITHUB_ACTOR_ID:?}" == 16270479 ]]
[[ "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" && "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${RUNNER_ENVIRONMENT:?}" == github-hosted && "${GITHUB_JOB:?}" == synthetic ]]
[[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git show -s --format=%P HEAD)" == "$source_sha" && "$(git show -s --format=%P "$source_sha")" == "$integrated" && "$(git rev-parse "$source_sha^{tree}")" == "$source_tree" && "$(git rev-parse "$integrated^{tree}")" == "$integrated_tree" ]]
[[ "$(git diff --name-status "$source_sha" HEAD)" == "$(printf 'A\t%s\n' "$helper" "$workflow" | sort)" ]]
[[ -z "$(git status --porcelain=v1 --untracked-files=all)" && -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
python3 -B - "$source_sha" "$integrated" "$branch" <<'PY'
import json,os,subprocess,sys
from pathlib import Path
source,integrated,branch=sys.argv[1:]
e=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes())
assert e["before"]==source and e["after"]==os.environ["GITHUB_SHA"] and e["ref"]==branch
assert not e["created"] and not e["deleted"] and not e["forced"]
assert str(e["repository"]["id"])=="1374324372" and str(e["sender"]["id"])=="16270479"
assert e["repository"]["private"] is False
actual=subprocess.check_output(["git","diff","--name-only","-z","--no-renames",integrated,source]).decode().strip("\0").split("\0")
expected=["app/build.gradle.kts","app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/AndroidPhotoOnnxEngine.java","app/src/synthetic107Journey/AndroidManifest.xml","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/brain/PrimaryMemoryDurableOutboxAndroidTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/brain/PrimaryMemoryLocalStoreTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/brain/PrimaryMemorySyncJourneyAndroidTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/brain/PrimaryMemorySyncTransportTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexDurableStoreAndroidTest.java","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/photointelligence/PhotoPrimaryDestinationUiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/CompanionReminder107UiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaAndroidCalendarRange107Test.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaCalendarConsent107UiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaCalendarDurableConsentAndroidTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaTaskReminderRestart107Test.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/launcher/CompanionReminderReview107UiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/launcher/GuardianAdaptiveActionUiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/HealthConnectRead107Test.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/NovaContactReview107UiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/NovaUsageReview107UiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/OwnerEvidencePdf107AndroidTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/ui/CameraWaveE107UiTest.kt","app/src/syntheticProbe/AndroidManifest.xml","docs/novaos107/SYNTHETIC_INSTRUMENTATION_DIAGNOSTIC_V10.md","scripts/prepare_novaos107_synthetic_probe.sh","scripts/run_novaos107_synthetic_probe.py","scripts/run_novaos107_synthetic_probe_test.py","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/NovaContactsDurableConsentAndroidTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/guardian/CompanionReminderSource107Test.kt"]
assert sorted(actual)==sorted(expected)
copies=[p for p in Path("app/src/synthetic107Journey/java").rglob("*") if p.is_file()]
assert all(p.suffix in (".kt",".java") for p in copies)
for copy in copies:
    original=Path(str(copy).replace("synthetic107Journey","androidTest"))
    assert copy.read_bytes()==original.read_bytes(), str(copy)
assert len(copies)==20
# Qualification-only approval is pinned data, never permission to load models here.
import hashlib
sys.path.insert(0,str(Path("scripts/photointelligence").resolve()))
sys.path.insert(0,str(Path("scripts").resolve()))
from stage_packaged_models import admission_pins,NOTICE_NAMES
from verify_novaos107_owned_runtime import gate
from verify_packaged_models import AAR_SHA256,NATIVE_PINS
def digest(path,cap):
    assert path.is_file() and not path.is_symlink() and 0 < path.stat().st_size <= cap
    return hashlib.sha256(path.read_bytes()).hexdigest()
admission=Path("docs/novaos107/photo-model-release-admission.json")
assert digest(admission,5_000_000)=="86b4c7c60d1f0cdbe25285f7f8b225d20fe296f7c52fc3180e125465d8b00d94"
a=json.loads(admission.read_bytes())
assert a["status"]=="approved" and len(admission_pins(a))==33
assert a["approval"]["owner_all_temporary_qualification_artifact_recipients_confirmed"] is True
assert set(a["required_notices"])==set(a["notice_candidate_paths"])==NOTICE_NAMES
assert a["required_notices"]==a["candidate_notice_digests"]
for name,path in a["notice_candidate_paths"].items():
    expected=Path("docs/novaos107/photo-model-attribution-review/v8-staged-notice-candidate/notices")/name
    assert Path(path)==expected and digest(expected,5_000_000)==a["required_notices"][name]
receipt=Path("docs/novaos107/photo-model-attribution-review/final-qualification-notice-engineering-receipt.json")
assert Path(a["approval"]["review_receipt"])==receipt
assert digest(receipt,5_000_000)==a["approval"]["review_receipt_sha256"]=="a93a9a09ef1e929f0295a1cbd940b84538cbbf83128df6ea43195a7be7dd9399"
assert digest(Path("docs/novaos107/owned-runtime-production-pins.json"),100_000)=="c83d587d07f37a072b6edcbb8344ede8fa3713fc779dcab52116d6dbeb65ed07"
pin=gate()
assert pin["aar_sha256"]==AAR_SHA256 and pin["native_sha256"]==NATIVE_PINS
for key in ("novaPhotoModelApprovedAssets","novaPhotoOwnedRuntimeAar","novaPhotoModelDiagnostic","novaPhotoModelDiagnosticAssets","PRIVATE_GALLERY_STORE_FILE","PRIVATE_GALLERY_STORE_PASSWORD","PRIVATE_GALLERY_KEY_ALIAS","PRIVATE_GALLERY_KEY_PASSWORD"):
    assert key not in os.environ and ("ORG_GRADLE_PROJECT_"+key) not in os.environ
assert os.environ.get("ORG_GRADLE_PROJECT_novaosSynthetic107")=="true"
PY
