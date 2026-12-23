"""Host-only regressions for exact Build 107 input evidence and unchanged runtime phases."""
import json
from pathlib import Path
import sys
import unittest

sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from novaos_build107_rehearsal_inputs import verify_app_receipt, verify_fixture_receipt
from novaos_build107_rehearsal_pins import APP_SHA256, FIXTURE_SHA256
from novaos_build107_rehearsal_receipt import PHASES

ROOT=Path(__file__).resolve().parents[2]
EVIDENCE=ROOT/"docs/novaos2/release-controls/build107-preparation"

class ProtectedPreparation(unittest.TestCase):
    def test_app_receipt_matches_actual_preparation(self):
        r=verify_app_receipt((EVIDENCE/"unsigned-package-receipt.json").read_bytes(),(EVIDENCE/"producer-reuse.json").read_bytes())
        self.assertEqual(r["identity"]["sha256"],APP_SHA256)
    def test_fixture_receipt_matches_actual_compilation(self):
        self.assertEqual(verify_fixture_receipt((EVIDENCE/"fixture-inputs.json").read_bytes())["instrumentation_sha256"],FIXTURE_SHA256)
    def test_altered_app_receipt_rejected(self):
        with self.assertRaises(ValueError):
            verify_app_receipt((EVIDENCE/"unsigned-package-receipt.json").read_bytes().replace(b'107',b'108'),(EVIDENCE/"producer-reuse.json").read_bytes())
    def test_altered_fixture_receipt_rejected(self):
        with self.assertRaises(ValueError):
            verify_fixture_receipt((EVIDENCE/"fixture-inputs.json").read_bytes().replace(b'COMPILED',b'PASSED!!'))
    def test_producer_receipt_change_rejected(self):
        with self.assertRaises(ValueError):
            verify_app_receipt((EVIDENCE/"unsigned-package-receipt.json").read_bytes(),(EVIDENCE/"producer-reuse.json").read_bytes()+b' ')
    def test_all_six_populated_phases_retained(self):
        self.assertEqual(PHASES,{"seed":("seed",106),"default_before":("verifySelectedDefaultHome",106),
            "default_upgrade":("verifySelectedDefaultHome",107),"default_restart":("verifySelectedDefaultHome",107),
            "verify":("verify",107),"after_restart":("verify",107)})
    def test_workflow_matches_reviewed_template(self):
        workflow=(ROOT/".github/workflows/novaos-release-approval.yml").read_bytes()
        self.assertEqual(workflow,(ROOT/"docs/novaos2/release-controls/build107-rehearsal.template.yml").read_bytes())
        self.assertNotIn(b"contents: write",workflow)
        self.assertNotIn(b"publication_environment",workflow)
        self.assertNotIn(b"assembleRelease",workflow)
if __name__=="__main__":unittest.main()
