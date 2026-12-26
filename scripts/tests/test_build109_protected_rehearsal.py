"""Host-only regressions for exact Build 109 input evidence and unchanged runtime phases."""
import json
from pathlib import Path
import sys
import unittest

sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from novaos_build109_rehearsal_inputs import verify_app_receipt, verify_fixture_receipt, verify_combined_review
from novaos_build109_rehearsal_pins import APP_SHA256, FIXTURE_SHA256
from novaos_build109_rehearsal_receipt import PHASES
from novaos107_rehearsal_artifact import verify_upload_log
from novaos_build100_evidence import ArtifactPin

ROOT=Path(__file__).resolve().parents[2]
EVIDENCE=ROOT/"docs/novaos2/release-controls/build109-preparation"

class ProtectedPreparation(unittest.TestCase):
    def test_app_receipt_matches_actual_preparation(self):
        r=verify_app_receipt((EVIDENCE/"unsigned-package-receipt.json").read_bytes(),(EVIDENCE/"producer-reuse.json").read_bytes())
        self.assertEqual(r["identity"]["sha256"],APP_SHA256)
    def test_fixture_receipt_matches_actual_compilation(self):
        self.assertEqual(verify_fixture_receipt((EVIDENCE/"fixture-inputs.json").read_bytes())["instrumentation_sha256"],FIXTURE_SHA256)
    def test_altered_app_receipt_rejected(self):
        with self.assertRaises(ValueError):
            verify_app_receipt((EVIDENCE/"unsigned-package-receipt.json").read_bytes().replace(b'109',b'110'),(EVIDENCE/"producer-reuse.json").read_bytes())
    def test_altered_fixture_receipt_rejected(self):
        with self.assertRaises(ValueError):
            verify_fixture_receipt((EVIDENCE/"fixture-inputs.json").read_bytes().replace(b'COMPILED',b'PASSED!!'))
    def test_producer_receipt_change_rejected(self):
        with self.assertRaises(ValueError):
            verify_app_receipt((EVIDENCE/"unsigned-package-receipt.json").read_bytes(),(EVIDENCE/"producer-reuse.json").read_bytes()+b' ')
    def test_all_six_populated_phases_retained(self):
        self.assertEqual(PHASES,{"seed":("seed",108),"default_before":("verifySelectedDefaultHome",108),
            "default_upgrade":("verifySelectedDefaultHome",109),"default_restart":("verifySelectedDefaultHome",109),
            "verify":("verify",109),"after_restart":("verify",109)})
    def test_independent_combined_recovery(self):
        review=(EVIDENCE/"independent-combined-review.json").read_bytes()
        recovery=(EVIDENCE/"recovery-review.json").read_bytes()
        self.assertEqual(verify_combined_review(review,recovery)["independent_full_receipt"]["android_cases"],1668)
        for bad_review,bad_recovery in ((review+b" ", recovery),(review,recovery+b" ")):
            with self.assertRaises(ValueError):
                verify_combined_review(bad_review,bad_recovery)
    def test_same_second_uploads_are_exactly_delimited(self):
        name="new"; digest="a"*64
        pin=ArtifactPin(1,1,2,3,digest)
        job={"id":2,"started_at":"2026-12-23T23:06:30Z","completed_at":"2026-12-23T23:06:39Z",
             "steps":[{"name":"new upload","status":"completed","conclusion":"success",
                       "started_at":"2026-12-23T23:06:37Z","completed_at":"2026-12-23T23:06:38Z"}]}
        group="##[group]Run actions/upload-artifact@ea165f8d65b6e75b540449e92b4886f43607fa02"
        messages=[
          ("31.1",group),("31.2","  name: old"),("31.3","##[endgroup]"),
          ("37.1","SHA256 digest of uploaded artifact zip is "+"b"*64),
          ("37.2","Artifact old has been successfully uploaded! Final size is 17 bytes. Artifact ID is 4"),
          ("37.3","Artifact download URL: https://github.com/traynor1987/Private-gallery-/actions/runs/1/artifacts/4"),
          ("37.4",group),("37.5","  name: new"),("37.6","##[endgroup]"),
          ("38.1","SHA256 digest of uploaded artifact zip is "+digest),
          ("38.2","Artifact new has been successfully uploaded! Final size is 19 bytes. Artifact ID is 3"),
          ("38.3","Artifact download URL: https://github.com/traynor1987/Private-gallery-/actions/runs/1/artifacts/3")]
        log="\n".join(f"2026-12-23T23:06:{stamp}Z {message}" for stamp,message in messages)
        verify_upload_log(job,log,"new upload",name,pin,19)
        for bad in [log.replace("name: new","name: wrong"),log.replace(digest,"c"*64),
                    log.replace("38.3Z","39.3Z"),log+"\n"+log.splitlines()[-1]]:
            with self.assertRaises(ValueError):
                verify_upload_log(job,bad,"new upload",name,pin,19)
    def test_populated_failure_diagnostic_preserves_exact_location_not_payload(self):
        from novaos_build109_rehearsal_runtime import phase_failure_details
        from novaos_build100_whats_up import passing_transcript
        name="uk.co.traynor.privategallery.upgrade.UpgradeFixtureTest#verify"
        log=("INSTRUMENTATION_STATUS: class=uk.co.traynor.privategallery.upgrade.UpgradeFixtureTest\n"
             "INSTRUMENTATION_STATUS: test=verify\nINSTRUMENTATION_STATUS_CODE: 1\n"
             "INSTRUMENTATION_STATUS: stack=java.lang.AssertionError: sensitive synthetic value\n"
             " at uk.co.traynor.privategallery.upgrade.UpgradeFixtureTest.verify(UpgradeFixtureTest.kt:1448)\n"
             "INSTRUMENTATION_STATUS_CODE: -2\nFAILURES!!!\n")
        with self.assertRaises(ValueError):passing_transcript(log,{name})
        result=phase_failure_details(log,name)
        self.assertEqual(result["status_codes"],[1,-2])
        self.assertEqual(result["exceptions"],["java.lang.AssertionError"])
        self.assertEqual(result["source_frames"][0]["source"],"UpgradeFixtureTest.kt:1448")
        self.assertTrue(result["explicit_failure"])
        self.assertNotIn("sensitive synthetic value",json.dumps(result))
    def test_workflow_matches_reviewed_template(self):
        workflow=(ROOT/".github/workflows/novaos-release-approval.yml").read_bytes()
        self.assertEqual(workflow,(ROOT/"docs/novaos2/release-controls/build109-rehearsal.template.yml").read_bytes())
        self.assertNotIn(b"contents: write",workflow)
        self.assertNotIn(b"publication_environment",workflow)
        self.assertNotIn(b"assembleRelease",workflow)
if __name__=="__main__":unittest.main()
