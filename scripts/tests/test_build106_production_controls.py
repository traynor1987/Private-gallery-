"""Credential-free rejection tests. Synthetic authority is never an approval."""
import copy
from hashlib import sha256
import json
from pathlib import Path
import sys
import unittest
from datetime import datetime, timezone

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from novaos_build106_production_receipt import (
    PRODUCTION, REHEARSED_SIGNED_SHA256, REHEARSED_UNSIGNED_SHA256, REHEARSAL_RUN,
    REHEARSAL_ARTIFACT_ID, REHEARSAL_SHA256, SECURITY_SHA256,
    verify_production_authority, verify_production_receipt,
)
from novaos_build106_production_admission import (verify_ai_evidence, production_ai, production_audit_checks,
    OPTION2_PATH, OPTION2_SHA256, OPTION2_STATUS, AUDIT_CHECKS)
from novaos_build106_rehearsal_receipt import verify_rehearsal_receipt
from prepare_novaos_build106_rehearsal_fixture import CANDIDATE, CANDIDATE_TREE

FIXTURE = Path(__file__).with_name("build106-production-historical-receipt.fixture.json")
CHECKS = {"authentication", "consent_rejection", "two_turn_conversation", "selected_message_analysis",
          "reply_draft", "allowance_accounting", "android_ask_nova", "android_whats_up", "android_guardian"}

def scenario():
    receipt = json.loads(FIXTURE.read_text())
    authority = {**receipt, "build_source": CANDIDATE, "pull_request": 131,
                 "pull_request_id": 5914413349, "release_version": "2.5.0", "version_code": 106,
                 "previous_version_code": 105}
    return receipt, authority

def production():
    receipt, authority = scenario()
    witness = {"run": REHEARSAL_RUN, "artifact": REHEARSAL_ARTIFACT_ID,
               "archive_sha256": REHEARSAL_SHA256, "candidate_sha256": REHEARSED_SIGNED_SHA256}
    authority.update(stage=PRODUCTION, merge="a"*40, ai_evidence_sha256="b"*64, rehearsal=witness,
                     rehearsal_run=REHEARSAL_RUN, rehearsal_artifact=REHEARSAL_ARTIFACT_ID,
                     rehearsal_sha256=REHEARSAL_SHA256)
    receipt.update(stage=PRODUCTION, rehearsal=witness)
    return receipt, authority

def ai():
    evidence = {"schema": 1, "source": CANDIDATE, "completed_at": "2026-12-19T04:50:00Z",
            "synthetic_only": True, "local_only": "PASS", "provider_switch_isolation": "PASS", "providers": {}}
    blobs = {}
    for name, char in (("nova_brain","b"),("openai_worker","c")):
        receipt = {"schema":1,"source":CANDIDATE,"provider":name,"endpoint":f"https://{name.replace('_','-')}.example.invalid",
                   "synthetic_only":True,"checks":{check:{"result":"PASS","observed_at":"2026-12-19T04:40:00Z",
                   "request_id":check,"observation":"SYNTHETIC TEST FIXTURE ONLY, never real evidence"} for check in CHECKS}}
        raw = json.dumps(receipt).encode()
        blobs[char*40] = raw
        evidence["providers"][name] = {"receipt_blob":char*40,"receipt_sha256":sha256(raw).hexdigest()}
    return evidence, blobs

class ProductionControls(unittest.TestCase):
    def test_actual_historical_receipt(self):
        receipt, authority = scenario()
        self.assertEqual(verify_rehearsal_receipt(receipt, authority), REHEARSED_SIGNED_SHA256)
        self.assertEqual(receipt["signing_inputs"]["unsigned_apk_sha256"], REHEARSED_UNSIGNED_SHA256)
        self.assertEqual(receipt["security_evidence_sha256"], SECURITY_SHA256)
        with self.assertRaises(ValueError):
            verify_production_authority(authority)

    def test_production_adapter_and_every_phase(self):
        receipt, authority = production()
        self.assertEqual(verify_production_receipt(receipt, authority), REHEARSED_SIGNED_SHA256)
        for phase in receipt["phases"]:
            broken = copy.deepcopy(receipt)
            del broken["phases"][phase]
            with self.subTest(phase=phase), self.assertRaises(ValueError):
                verify_production_receipt(broken, authority)

    def test_reject_missing_or_wrong_prod_binding(self):
        for field, value in (("merge", None), ("source", "b"*40), ("tree", "b"*40),
                             ("security_evidence_sha256", "b"*64), ("ai_evidence_sha256", ""),
                             ("rehearsal_run", 1), ("rehearsal_artifact", 1),
                             ("rehearsal_sha256", "c"*64), ("rehearsal", None)):
            receipt, authority = production()
            authority[field] = value
            with self.subTest(field=field), self.assertRaises(ValueError):
                verify_production_receipt(receipt, authority)

    def test_wrong_unsigned_certificate_or_downgrade_fails(self):
        for field, value in (("certificate_sha256","a"*64),("downgrade","SUCCESS"),("stage","populated-rehearsal")):
            receipt, authority = production()
            receipt[field] = value
            with self.subTest(field=field), self.assertRaises(ValueError):
                verify_production_receipt(receipt, authority)
        receipt, authority = production()
        receipt["signing_inputs"]["unsigned_apk_sha256"] = "d"*64
        with self.assertRaises(ValueError):
            verify_production_receipt(receipt, authority)

    def test_owner_bound_option2_is_exact_and_never_a_pass(self):
        raw = (Path(__file__).resolve().parents[2] / OPTION2_PATH).read_bytes()
        before = datetime(2026,12,19,7,0,tzinfo=timezone.utc)
        self.assertEqual(production_ai(raw, CANDIDATE, before, {}.__getitem__),
                         (OPTION2_SHA256, OPTION2_STATUS))
        checks = production_audit_checks(OPTION2_STATUS)
        self.assertEqual(checks["production_ai_connectivity"], OPTION2_STATUS)
        self.assertEqual({k for k,v in checks.items() if v == "PASS"},
                         AUDIT_CHECKS - {"production_ai_connectivity"})
        self.assertEqual(production_audit_checks("PASS"), dict.fromkeys(AUDIT_CHECKS, "PASS"))
        for bad, source, time in [(raw+b" ", CANDIDATE, before), (raw, "a"*40, before),
            (raw, CANDIDATE, datetime(2026,12,19,6,0,tzinfo=timezone.utc))]:
            with self.assertRaises(ValueError):
                production_ai(bad, source, time, {}.__getitem__)
        record = json.loads(raw)
        for field in record:
            changed = copy.deepcopy(record)
            changed[field] = None
            with self.subTest(field=field), self.assertRaises(ValueError):
                production_ai(json.dumps(changed).encode(), CANDIDATE, before, {}.__getitem__)
        ev, blobs = ai()
        self.assertEqual(production_ai(json.dumps(ev).encode(), CANDIDATE, before, blobs.__getitem__)[1], "PASS")

    def test_ai_full_gate_and_rejections(self):
        before = datetime(2026,12,19,5,0,tzinfo=timezone.utc)
        def verify(e, blobs): return verify_ai_evidence(json.dumps(e).encode(), CANDIDATE, before, blobs.__getitem__)
        self.assertEqual(len(verify(*ai())),64)
        for key,value in (("source","a"*40),("local_only","FAIL"),("synthetic_only",False),
                          ("provider_switch_isolation","FAIL"),("completed_at","2026-12-20T00:00:00Z")):
            e, blobs=ai(); e[key]=value
            with self.subTest(key=key), self.assertRaises(ValueError): verify(e,blobs)
        for provider in ai()[0]["providers"]:
            for check in CHECKS:
                e, blobs=ai(); pin=e["providers"][provider]; r=json.loads(blobs[pin["receipt_blob"]])
                r["checks"][check]["result"]="PENDING"
                raw=json.dumps(r).encode(); blobs[pin["receipt_blob"]]=raw; pin["receipt_sha256"]=sha256(raw).hexdigest()
                with self.subTest(provider=provider,check=check), self.assertRaises(ValueError): verify(e,blobs)
        e, blobs=ai(); del e["providers"]["openai_worker"]
        with self.assertRaises(ValueError): verify(e,blobs)
        e, blobs=ai(); e["providers"]["openai_worker"]["receipt_sha256"]="b"*64
        with self.assertRaises(ValueError): verify(e,blobs)
        e, blobs=ai(); e["providers"]["openai_worker"]=e["providers"]["nova_brain"]
        with self.assertRaises(ValueError): verify(e,blobs)

if __name__ == "__main__":
    unittest.main()
