"""Validate authenticated Actions artifacts and populated Build 102 to 103 receipts."""

from novaos_build100_intake import is_sha, require
from novaos_build101_receipts import upgrade_phases
from novaos_build102_receipts import (
    RECEIPT, REHEARSAL_UPLOAD, PRODUCTION_UPLOAD, artifact, attempt_jobs, authenticated_archive,
    check_job, latest_job, page_items, paged_items, parse, verified_run,
)
from novaos_build103_release_assets import BASELINE_CODE, BASELINE_SHA256, CODE
from rehearse_in_app_update85 import CERTIFICATE, PACKAGE

PHASES = upgrade_phases(BASELINE_CODE, CODE)
REHEARSAL_JOB = "Build 103 receipt-only populated rehearsal"
PRODUCTION_JOB = "Build 103 signed upgrade"
SIGN_STEPS = {
    "Recheck the owner approval and exact unsigned inputs", "Sign with the original production certificate",
    "Authenticate and verify the exact unsigned preparation artifact",
    "Verify both signed payloads match the prepared bytes and original certificate",
    "Exercise populated Build 102 to 103 update", "Remove disposable key, APK and device files",
}
REHEARSAL_ARTIFACT = "novaos-build103-rehearsal-receipt"
PRODUCTION_ARTIFACT = "novaos-build103-verified-production"


def verify_upgrade(receipt, authority, *, run_id, source, stage):
    fields = {"schema", "result", "stage", "run_id", "source", "tree", "controls", "controls_tree", "owner_id",
              "intent_sha256", "owner_commit", "owner_tree", "technical_audit_sha256", "security_evidence_sha256", "audit", "baseline_sha256",
              "certificate_sha256", "candidate_sha256", "instrumentation_sha256", "compiled_fixture_sha256",
              "packaging", "updater", "phases", "downgrade", "after_downgrade", "rehearsal", "signing_inputs"}
    require(isinstance(receipt, dict) and receipt.keys() == fields and type(receipt.get("schema")) is int
            and receipt["schema"] == 1 and receipt.get("result") == "PASS" and receipt.get("stage") == stage
            and receipt.get("run_id") == run_id and receipt.get("source") == source
            and receipt.get("tree") == authority["tree"] and receipt.get("controls") == authority["controls"]
            and receipt.get("controls_tree") == authority["controls_tree"]
            and receipt.get("owner_id") == authority["owner_id"] and receipt.get("owner_commit") == authority["owner_commit"]
            and receipt.get("owner_tree") == authority["owner_tree"]
            and receipt.get("intent_sha256") == authority["intent_sha256"]
            and receipt.get("technical_audit_sha256") == authority["technical_audit_sha256"]
            and receipt.get("security_evidence_sha256") == authority["security_evidence_sha256"]
            and receipt.get("baseline_sha256") == BASELINE_SHA256 and receipt.get("certificate_sha256") == CERTIFICATE,
            "Upgrade receipt differs from Build 103 authorization or original certificate")
    apk, fixture = receipt["candidate_sha256"], receipt["instrumentation_sha256"]
    require(all(is_sha(receipt.get(key), 64) for key in (
        "candidate_sha256", "instrumentation_sha256", "compiled_fixture_sha256"))
        and len({apk, fixture, receipt["compiled_fixture_sha256"], BASELINE_SHA256}) == 4,
        "Missing or reused signed inputs")
    inputs = receipt["signing_inputs"]
    require(isinstance(inputs, dict)
            and inputs.keys() == {"unsigned_apk_sha256", "compiled_fixture_sha256", "signed_apk_sha256", "signed_fixture_sha256"}
            and is_sha(inputs["unsigned_apk_sha256"], 64) and inputs["unsigned_apk_sha256"] != apk
            and inputs["compiled_fixture_sha256"] == receipt["compiled_fixture_sha256"]
            and inputs["signed_apk_sha256"] == apk and inputs["signed_fixture_sha256"] == fixture,
            "Upgrade receipt does not bind the prepared unsigned and exact original-key signed APKs")
    require(receipt["packaging"] == {"tor": True, "ocr": True, "backup_exclusions": True},
            "Release packaging checks are incomplete")
    require(receipt.get("updater") == {
        "schema": 1, "baseline_code": BASELINE_CODE, "candidate_code": CODE, "installed_code": CODE,
        "result": "PASS", "source": source, "apk_sha256": apk, "transport": "controlled-loopback",
        "baseline_application": "authentic-unmodified", "discovery": "PASS", "download_and_verification": "PASS",
        "android_installer": "confirmed", "live_github_discovery": "requires_postpublication_confirmation",
    }, "Rehearsal must exercise the authentic Build 102 updater and the exact signed Build 103 APK")
    require(set(receipt["phases"]) == set(PHASES), "Missing populated upgrade phases")
    for label, (method, code) in PHASES.items():
        phase = receipt["phases"][label]
        installed = {"app_sha256": BASELINE_SHA256 if code == BASELINE_CODE else apk,
                     "instrumentation_sha256": fixture, "version_code": code}
        require(phase.keys() == {"test", "before", "after", "transcript_sha256"} and phase.get("test") == f"{PACKAGE}.upgrade.UpgradeFixtureTest#{method}"
                and phase.get("before") == phase.get("after") == installed
                and is_sha(phase.get("transcript_sha256"), 64), f"Wrong installed bytes or test witness in {label}")
    require(receipt.get("downgrade") == "INSTALL_FAILED_VERSION_DOWNGRADE"
            and receipt.get("after_downgrade") == {"app_sha256": apk, "instrumentation_sha256": fixture, "version_code": CODE},
            "Downgrade rejection did not retain the signed Build 103 installation")
    return apk
