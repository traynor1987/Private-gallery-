"""Host-only assertions for the exact Build 114 marker and rehearsal-only workflow."""
from pathlib import Path
import os
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from novaos_build114_rehearsal_admission import marker, MARKER, TEMPLATE, WORKFLOW

ROOT = Path(__file__).resolve().parents[2]

class ApprovalMarkerTests(unittest.TestCase):
    def setUp(self):
        self.temp = TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.repo = Path(self.temp.name)
        self.env = dict(os.environ, GIT_AUTHOR_NAME="Synthetic owner", GIT_AUTHOR_EMAIL="mock@example.invalid",
                        GIT_COMMITTER_NAME="Synthetic owner", GIT_COMMITTER_EMAIL="mock@example.invalid")
        self.git("init","-q")
        (self.repo/"README").write_text("Synthetic only\n")
        self.git("add",".")
        self.git("commit","-qm","base")
    def git(self,*args):
        return subprocess.check_output(["git","-C",str(self.repo),*args],env=self.env,text=True).strip()
    def write_marker(self,text,change=False):
        (self.repo/MARKER).write_text(text)
        if change:
            (self.repo/"README").write_text("changed")
        self.git("add",".")
        self.git("commit","-qm","marker")
        return self.git("rev-parse","HEAD")
    def test_only_exact_new_marker(self):
        head=self.write_marker("approve "+"a"*64+" "+"b"*40+"\n")
        parsed=marker(self.repo,head)
        self.assertEqual(parsed["owner_commit"],head)
        self.assertEqual(parsed["intent_sha256"],"a"*64)
        self.assertEqual(parsed["review_blob"],"b"*40)
    def test_marker_and_scope_change_rejected(self):
        head=self.write_marker("approve "+"a"*64+" "+"b"*40+"\n",change=True)
        with self.assertRaises(ValueError): marker(self.repo,head)
    def test_marker_does_not_authorize_changed_bytes(self):
        head=self.write_marker("approve "+"a"*64+" "+"b"*40+"\nmore")
        with self.assertRaises(ValueError): marker(self.repo,head)
    def test_marker_reuse_rejected(self):
        self.write_marker("approve "+"a"*64+" "+"b"*40+"\n")
        head=self.write_marker("approve "+"c"*64+" "+"b"*40+"\n")
        with self.assertRaises(ValueError): marker(self.repo,head)

class WorkflowScopeTests(unittest.TestCase):
    def test_workflow_is_receipt_only_and_matches_template(self):
        template=(ROOT/TEMPLATE).read_bytes()
        if os.environ.get("NOVAOS114_DRAFT_REVIEW") == "1":
            self.assertNotEqual((ROOT/WORKFLOW).read_bytes(),template)
        else:
            self.assertEqual((ROOT/WORKFLOW).read_bytes(),template)
        self.assertNotIn(b"contents: write",template)
        self.assertNotIn(b"gh release",template)
        self.assertEqual(template.count(b"environment: novaos-build100-original-key-rehearsal"),1)
        self.assertEqual(template.count(b"actions/upload-artifact@"),1)
        self.assertIn(b"/novaos114-intake/receipt.json",template)
        self.assertEqual(template.count(b"secrets.PRIVATE_GALLERY_SIGNING_"),4)
        self.assertIn(b'--recheck',template)
        self.assertIn(b'.novaos-build114-rehearsal-approval', template)
        self.assertNotIn(b'novaos-production-publication', template)
        self.assertNotIn(b'production-approval', template)
        self.assertIn(b"if: steps.authorize.outputs.authorized == 'true'", template)
        self.assertLess(template.index(b'--recheck'), template.index(b'secrets.PRIVATE_GALLERY_SIGNING_'))
        self.assertLess(template.index(b'secrets.PRIVATE_GALLERY_SIGNING_'), template.index(b'android-emulator-runner@'))
        self.assertIn(b'if: always()', template)

class ActivationTests(unittest.TestCase):
    @patch("novaos_build104_admission.check_single_push")
    @patch("novaos_build104_receipts.latest_job")
    @patch("novaos_build104_receipts.attempt_jobs")
    @patch("novaos_build104_receipts.verified_run")
    @patch("novaos_build104_receipts.paged_items")
    def test_requires_unique_successful_marker_free_preflight(self, pages, verified, jobs, latest, check):
        from novaos_build114_rehearsal_admission import activated_preflight
        from novaos_build100_manual_audit import timestamp
        pages.return_value = [{"id": 123}]
        verified.return_value = {"updated_at": "2027-01-02T09:00:00Z"}
        rows = [{"name":"Identify approval or verify live Build 114 controls","status":"completed","conclusion":"success"},
                {"name":"Authenticate the exact owner approval commit","status":"completed","conclusion":"skipped"},
                {"name":"Build 114 receipt-only populated rehearsal","status":"completed","conclusion":"skipped"}]
        jobs.return_value={1: rows}
        before=timestamp("2027-01-02T10:00:00Z","approval")
        activated_preflight(Mock(),"a"*40,"b"*40,before,1234)
        rows[2]["conclusion"]="success"
        with self.assertRaises(ValueError):
            activated_preflight(Mock(),"a"*40,"b"*40,before,1234)
        rows[2]["conclusion"]="skipped"
        pages.return_value=[]
        with self.assertRaises(ValueError):
            activated_preflight(Mock(),"a"*40,"b"*40,before,1234)
        pages.return_value=[{"id":123},{"id":124}]
        with self.assertRaises(ValueError):
            activated_preflight(Mock(),"a"*40,"b"*40,before,1234)
        pages.return_value=[{"id":123}]
        verified.return_value={"updated_at":"2027-01-02T11:00:00Z"}
        with self.assertRaises(ValueError):
            activated_preflight(Mock(),"a"*40,"b"*40,before,1234)

if __name__=="__main__":
    unittest.main()
