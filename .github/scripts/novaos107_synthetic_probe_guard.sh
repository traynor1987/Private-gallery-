#!/usr/bin/env bash
set -euo pipefail
unset PYTHONOPTIMIZE
source_sha=16c3136dc3dc8f90708a4eb3cbc657b6f2570ea1
source_tree=b1a3b51b5fe3cefd11aa591ef38b74589a02c7f2
integrated=aa51b3ae8709ebbb1d8a100d296e1c18a390d39a
integrated_tree=9ef0e27af040aaec84fa1bfaa14caed56abd32de
branch=refs/heads/diagnostic/novaos107-v20-notes-summary-once
helper=.github/scripts/novaos107_synthetic_probe_guard.sh
workflow=.github/workflows/novaos107-synthetic-probe.yml
[[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 && "${GITHUB_ACTOR_ID:?}" == 16270479 ]]
[[ "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" && "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${RUNNER_ENVIRONMENT:?}" == github-hosted && "${GITHUB_JOB:?}" == synthetic ]]
[[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git show -s --format=%P HEAD)" == "$source_sha" && "$(git show -s --format=%P "$source_sha")" == "$integrated" && "$(git rev-parse "$source_sha^{tree}")" == "$source_tree" && "$(git rev-parse "$integrated^{tree}")" == "$integrated_tree" ]]
[[ "$(git diff --name-status "$source_sha" HEAD)" == "$(printf 'A\t%s\n' "$helper" "$workflow" | sort)" ]]
[[ -z "$(git status --porcelain=v1 --untracked-files=all)" && -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
grep -Fq -- "$branch" scripts/prepare_novaos107_synthetic_probe.sh
bash -n scripts/prepare_novaos107_synthetic_probe.sh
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
expected=["app/build.gradle.kts","app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/AndroidPhotoOnnxEngine.java","app/src/main/java/uk/co/traynor/privategallery/home2/NovaAndroidCalendar.kt","app/src/synthetic107Journey/AndroidManifest.xml","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/brain/PrimaryMemoryDurableOutboxAndroidTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/brain/PrimaryMemoryLocalStoreTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/brain/PrimaryMemorySyncJourneyAndroidTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/brain/PrimaryMemorySyncTransportTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/guardian/CompanionReminderSource107Test.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/home2/NovaNotesPresentation107Test.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexDurableStoreAndroidTest.java","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/photointelligence/PhotoPrimaryDestinationUiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/CompanionReminder107UiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaAndroidCalendarRange107Test.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaCalendarConsent107UiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaCalendarDurableConsentAndroidTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaCalendarSyntheticIsolationTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaTaskReminderRestart107Test.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/launcher/CompanionReminderReview107UiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/launcher/GuardianAdaptiveActionUiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/HealthConnectRead107Test.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/NovaContactReview107UiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/NovaContactsDurableConsentAndroidTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/NovaUsageReview107UiTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/OwnerEvidencePdf107AndroidTest.kt","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/ui/CameraWaveE107UiTest.kt","app/src/syntheticProbe/AndroidManifest.xml","docs/novaos107/SYNTHETIC_INSTRUMENTATION_DIAGNOSTIC_V10.md","scripts/prepare_novaos107_synthetic_probe.sh","scripts/run_novaos107_synthetic_probe.py","scripts/run_novaos107_synthetic_probe_test.py"]
assert sorted(actual)==sorted(expected)
copies=[p for p in Path("app/src/synthetic107Journey/java").rglob("*") if p.is_file()]
assert all(p.suffix in (".kt",".java") for p in copies)
# Every ordinary test is an exact byte-copy from the reviewed V20 Notes authority source.
# The one standalone synthetic-only negative control is pinned by exact blob.
negative=Path("app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaCalendarSyntheticIsolationTest.kt")
assert negative in copies
assert subprocess.check_output(["git","hash-object",str(negative)]).decode().strip()=="ab13a00cdff59faec8261e3ef379a7001026658d"
for copy in copies:
    if copy==negative: continue
    original=Path(str(copy).replace("synthetic107Journey","androidTest"))
    assert copy.read_bytes()==original.read_bytes(), str(copy)
assert len(copies)==22
# Confirm the only Calendar source change is this injected-source-specific diagnostic exception.
calendar=Path("app/src/main/java/uk/co/traynor/privategallery/home2/NovaAndroidCalendar.kt")
original_calendar=subprocess.check_output(["git","show",integrated+":"+str(calendar)])
before="    if (BuildConfig.NOVAOS_TEST_EDITION || space.spaceId != \"primary\")\n        return AndroidCalendarPresentation(NovaAndroidCalendarRangePolicy.Availability.HIDDEN)".encode()
after="    // Synthetic-probe derivative only: injected fixture source has no real provider access.\n    // The real production-source path remains hidden in Test Edition and its own provider guard stays intact.\n    if ((BuildConfig.NOVAOS_TEST_EDITION && source === AndroidNovaCalendarReadSource) || space.spaceId != \"primary\")\n        return AndroidCalendarPresentation(NovaAndroidCalendarRangePolicy.Availability.HIDDEN)".encode()
assert original_calendar.count(before)==1
assert calendar.read_bytes()==original_calendar.replace(before,after)
# Derivative full blob inventory matches the independently reviewed exact source.
expected_blobs={"app/build.gradle.kts":"2c3f94e564d746ce9bfc1c85c99c6bcdc40bbef5","app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/AndroidPhotoOnnxEngine.java":"7e644e70290a684bfb4e40d56ef696586bcfc0f4","app/src/main/java/uk/co/traynor/privategallery/home2/NovaAndroidCalendar.kt":"cd7fe11b7d9dd0664a46c8a28342faa1c9a21daa","app/src/synthetic107Journey/AndroidManifest.xml":"b503c95458d0fcb7a3748bb0c490b775fc8b67a5","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/brain/PrimaryMemoryDurableOutboxAndroidTest.kt":"179759fe274a35658195403f8dfcc679ad604d22","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/brain/PrimaryMemoryLocalStoreTest.kt":"1916d4fefae357aac8080f3830f2390ae61c9927","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/brain/PrimaryMemorySyncJourneyAndroidTest.kt":"e8e2a735837a585cedb928dab43594e47cfb7f32","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/brain/PrimaryMemorySyncTransportTest.kt":"f5ed67319d3b87d33a7a57b02010ce7dca9d4406","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/guardian/CompanionReminderSource107Test.kt":"311823b3e55d435271944f6c34ad9f3ad8ae0d71","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexDurableStoreAndroidTest.java":"76927def8998e9cff1e974e7dc0fb0a1e8d2c4ca","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/photointelligence/PhotoPrimaryDestinationUiTest.kt":"2fc17082fa1dea4bdeb8111527df762d09c5a96e","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/CompanionReminder107UiTest.kt":"0e04a89ce3f358d479b5b4fb1329db22ca12a42e","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaAndroidCalendarRange107Test.kt":"0e94dbaf62331536aaa32025bb5396413948e82f","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaCalendarConsent107UiTest.kt":"dc3b8c852ddff920587cbe5387e773c3c491c6e5","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaCalendarDurableConsentAndroidTest.kt":"1dc447af278d1d2891beb9d7522bef92f3c42437","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaCalendarSyntheticIsolationTest.kt":"ab13a00cdff59faec8261e3ef379a7001026658d","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/home2/NovaTaskReminderRestart107Test.kt":"032dd9fe2381b274544e034754163a0478da86c8","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/launcher/CompanionReminderReview107UiTest.kt":"0819240a6c7ec46724bfce834f80b12503cbb4b2","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/launcher/GuardianAdaptiveActionUiTest.kt":"f6f1fd3a23d11dcb28e48fe9f7f2f7cd3c2ece3d","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/HealthConnectRead107Test.kt":"6ab3db273514486567ef383fe56b40d9f01778f9","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/NovaContactReview107UiTest.kt":"0a92e1997a54086de48cd70fe5c9edd3793f2fa8","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/NovaContactsDurableConsentAndroidTest.kt":"3d09186be99df718e3cf12c3ced86d62fdced1f0","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/NovaUsageReview107UiTest.kt":"d9703e28d146f674dbf53aa4ac340ec94143660c","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/novaos2/OwnerEvidencePdf107AndroidTest.kt":"2d6b142dd4b16c80b0af9bc8954caa54b0d23365","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/ui/CameraWaveE107UiTest.kt":"eb9e8b4fcb7bc0c09af61bc63872a19ab179e4cf","app/src/syntheticProbe/AndroidManifest.xml":"a988b92e0f1b5856b10aa28fc77264bf34c5ed3b","docs/novaos107/SYNTHETIC_INSTRUMENTATION_DIAGNOSTIC_V10.md":"69d32fcfb99afeb212087c6348128c62102516e8","scripts/prepare_novaos107_synthetic_probe.sh":"f9e1028e7638f82eea79a4a2edf0a919ad554c0b","scripts/run_novaos107_synthetic_probe.py":"872549cc5453464859504e0eb97ca93c67fb8e5c","scripts/run_novaos107_synthetic_probe_test.py":"a88aec6390f2c32881852690a37b10320f1cf141","app/src/synthetic107Journey/java/uk/co/traynor/privategallery/core/home2/NovaNotesPresentation107Test.kt":"80e518e49f5b4140c466c5113642580ebff7dbb3"}
for path,sha in expected_blobs.items():
    assert subprocess.check_output(["git","hash-object",path]).decode().strip()==sha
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
