"""Production-only adapter: preserve every historical V6 receipt assertion."""
from novaos_build100_intake import is_sha, require
from novaos_build106_rehearsal_receipt import (
    BASELINE_CODE, BASELINE_SHA256, CODE, PHASES, STAGE,
    verify_rehearsal_authority, verify_rehearsal_receipt,
)

PRODUCTION = "production-release"
REHEARSAL_RUN = 50442263401
REHEARSAL_ARTIFACT_ID = 17291253626
REHEARSAL_SHA256 = "40f5a1a89f8b982e7bdaea8f85a0a85a91cfb2f413fbfd98f93b19f61f67fae0"
REHEARSED_UNSIGNED_SHA256 = "5cf21b3ff6de1666d99faf30624801a7aca43f50922ec11d826cce3eb44a9c94"
REHEARSED_SIGNED_SHA256 = "b1ecf8c8bbab9a9cb3e9b5f3917bd8fa82ecf7d95863cc61f811c886dddacce9"
SECURITY_SHA256 = "1d2d58206686df661d46032330b15bcbad4a9f525b02ad4f69fb85f020804728"

def verify_production_authority(authority):
    witness = authority.get("rehearsal")
    require(authority.get("stage") == PRODUCTION and is_sha(authority.get("merge"))
            and is_sha(authority.get("ai_evidence_sha256"), 64)
            and authority.get("security_evidence_sha256") == SECURITY_SHA256
            and witness == {"run": REHEARSAL_RUN, "artifact": REHEARSAL_ARTIFACT_ID,
                            "archive_sha256": REHEARSAL_SHA256,
                            "candidate_sha256": REHEARSED_SIGNED_SHA256}
            and (authority.get("rehearsal_run"), authority.get("rehearsal_artifact"), authority.get("rehearsal_sha256"))
                == (REHEARSAL_RUN, REHEARSAL_ARTIFACT_ID, REHEARSAL_SHA256),
            "Production authority must bind exact historical rehearsal and authenticated AI evidence")
    verify_rehearsal_authority({**authority, "stage": STAGE, "rehearsal": None})

def verify_production_receipt(receipt, authority):
    verify_production_authority(authority)
    require(receipt.get("stage") == PRODUCTION and receipt.get("rehearsal") == authority["rehearsal"]
            and receipt.get("signing_inputs", {}).get("unsigned_apk_sha256") == REHEARSED_UNSIGNED_SHA256,
            "Production receipt does not bind the rehearsed unsigned APK and historical witness")
    return verify_rehearsal_receipt({**receipt, "stage": STAGE, "rehearsal": None},
                                    {**authority, "stage": STAGE, "rehearsal": None})
