"""Verify the body of an authenticated receipt-only Build 104 to 105 rehearsal."""

from novaos_build100_evidence import positive_int
from novaos_build100_intake import is_sha, require
from prepare_novaos_build105_rehearsal_fixture import (
    BASELINE_APK_SHA256 as BASELINE_SHA256, CANDIDATE, CANDIDATE_TREE, CERTIFICATE,
)

BASELINE_CODE = 104
CODE = 105
STAGE = "populated-rehearsal"
PRODUCTION = "production-release"
FIXTURE_TEST = "uk.co.traynor.privategallery.upgrade.UpgradeFixtureTest"
PHASES = {
    "seed": ("seed", BASELINE_CODE), "default_before": ("verifySelectedDefaultHome", BASELINE_CODE),
    "default_upgrade": ("verifySelectedDefaultHome", CODE), "default_restart": ("verifySelectedDefaultHome", CODE),
    "verify": ("verify", CODE), "after_restart": ("verify", CODE),
}


def verify_upgrade_authority(authority, *, stage):
    """Validate the data shape of authority authenticated by the protected caller."""
    require(stage in {STAGE, PRODUCTION} and isinstance(authority, dict) and authority.get("stage") == stage
            and authority.get("source") == authority.get("build_source") == CANDIDATE
            and authority.get("tree") == CANDIDATE_TREE and authority.get("owner_id") == 16270479
            and authority.get("pull_request") == 128 and authority.get("pull_request_id") == 5830777690
            and authority.get("release_version") == "2.4.0" and authority.get("version_code") == CODE
            and authority.get("previous_version_code") == BASELINE_CODE and "rehearsal" in authority
            and positive_int(authority.get("run_id"))
            and all(is_sha(authority.get(field)) for field in ("controls", "controls_tree", "owner_commit", "owner_tree"))
            and all(is_sha(authority.get(field), 64) for field in
                    ("intent_sha256", "technical_audit_sha256", "security_evidence_sha256"))
            and isinstance(authority.get("audit"), dict) and bool(authority["audit"])
            and authority["audit"].get("sha256") == authority["technical_audit_sha256"],
            "Expected authenticated Build 105 upgrade authority")
    witness = authority["rehearsal"]
    if stage == STAGE:
        require(witness is None, "Rehearsal authority must not include a production witness")
    else:
        require(is_sha(authority.get("merge")) and isinstance(witness, dict)
                and witness.keys() == {"run", "artifact", "archive_sha256", "candidate_sha256"}
                and positive_int(witness["run"]) and positive_int(witness["artifact"])
                and all(is_sha(witness[k], 64) for k in ("archive_sha256", "candidate_sha256"))
                and (witness["run"], witness["artifact"], witness["archive_sha256"])
                == (authority.get("rehearsal_run"), authority.get("rehearsal_artifact"), authority.get("rehearsal_sha256")),
                "Production authority must bind the exact authenticated rehearsal")


def verify_rehearsal_authority(authority):
    verify_upgrade_authority(authority, stage=STAGE)


def verify_rehearsal_receipt(receipt, authority, *, stage=STAGE):
    """Validate receipt contents only after hosted owner and artifact authentication."""
    verify_upgrade_authority(authority, stage=stage)
    run_id, source = authority["run_id"], CANDIDATE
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
            and receipt.get("audit") == authority["audit"] and receipt.get("rehearsal") == authority["rehearsal"]
            and receipt.get("baseline_sha256") == BASELINE_SHA256 and receipt.get("certificate_sha256") == CERTIFICATE,
            "Upgrade receipt differs from Build 105 authorization or original certificate")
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
    }, "Rehearsal must exercise the authentic Build 104 updater and the exact signed Build 105 APK")
    require(isinstance(receipt["phases"], dict) and set(receipt["phases"]) == set(PHASES), "Missing populated upgrade phases")
    for label, (method, code) in PHASES.items():
        phase = receipt["phases"][label]
        installed = {"app_sha256": BASELINE_SHA256 if code == BASELINE_CODE else apk,
                     "instrumentation_sha256": fixture, "version_code": code}
        require(isinstance(phase, dict) and phase.keys() == {"test", "before", "after", "transcript_sha256"} and phase.get("test") == f"{FIXTURE_TEST}#{method}"
                and phase.get("before") == phase.get("after") == installed
                and is_sha(phase.get("transcript_sha256"), 64), f"Wrong installed bytes or test witness in {label}")
    require(receipt.get("downgrade") == "INSTALL_FAILED_VERSION_DOWNGRADE"
            and receipt.get("after_downgrade") == {"app_sha256": apk, "instrumentation_sha256": fixture, "version_code": CODE},
            "Downgrade rejection did not retain the signed Build 105 installation")
    return apk
