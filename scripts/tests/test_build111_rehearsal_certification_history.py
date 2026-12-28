"""Regression tests for the certified skipped-placeholder normalization."""
from pathlib import Path
import sys
import unittest
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from novaos_build111_certification_history import certification_attempt_jobs
from novaos_build111_rehearsal_pins import CERT_RUN, CERT_BRANCH, CERT_SOURCE

class History(unittest.TestCase):
    def setUp(self):
        self.run = dict(id=CERT_RUN, head_sha=CERT_SOURCE, head_branch=CERT_BRANCH, run_attempt=3)
        def job(attempt, identity, name, start, end, skipped=False):
            return dict(id=identity, run_id=CERT_RUN, run_attempt=attempt, head_sha=CERT_SOURCE,
                        head_branch=CERT_BRANCH, name=name, status="completed",
                        conclusion="skipped" if skipped else "success",
                        created_at=start, started_at=start, completed_at=end,
                        steps=[] if skipped else [{"name":"test"}], labels=[],
                        runner_id=None if skipped else 2, runner_name=None if skipped else "runner",
                        runner_group_id=None if skipped else 1, runner_group_name=None if skipped else "group")
        stamps=[f"2026-12-28T00:00:0{i}Z" for i in range(9)]
        self.pages={}
        for a in (1,2,3):
            j=job(a,a,"Build 101 focused API 37 companion",stamps[0] if a == 1 else stamps[a+2],stamps[0],True)
            real=job(a,a+10,"Android 17 security shard 1",stamps[1],stamps[2])
            self.pages[a]={"total_count":2,"jobs":[j,real]}
    def read(self):
        obj=self
        class API:
            def get(self, endpoint, **kw):
                return obj.pages[int(endpoint.split("/")[-2])]
        return certification_attempt_jobs(API(),self.run)
    def test_exact_inverted_skipped_placeholder_retained_once(self):
        result=self.read()
        self.assertEqual([len(result[x]) for x in (1,2,3)],[2,1,0])
        self.assertEqual([x["id"] for x in result[1]],[1,11])
    def test_real_overlap_rejected(self):
        self.pages[2]["jobs"][1].update(started_at="2026-12-28T00:00:01.500000Z")
        with self.assertRaises(ValueError): self.read()
    def test_placeholder_cannot_be_successful(self):
        self.pages[3]["jobs"][0]["conclusion"]="success"
        with self.assertRaises(ValueError): self.read()
    def test_placeholder_wrong_name_rejected(self):
        for a in (1,2,3): self.pages[a]["jobs"][0]["name"]="Unrelated job"
        with self.assertRaises(ValueError): self.read()
    def test_placeholder_with_runner_rejected(self):
        self.pages[3]["jobs"][0]["runner_id"]=3
        with self.assertRaises(ValueError): self.read()
    def test_placeholder_changed_completion_rejected(self):
        self.pages[3]["jobs"][0]["completed_at"]="2026-12-28T00:00:01Z"
        with self.assertRaises(ValueError): self.read()
    def test_wrong_source_rejected(self):
        self.run["head_sha"]="0"*40
        with self.assertRaises(ValueError): self.read()
    def test_missing_attempt_or_duplicate_rejected(self):
        self.pages[2]["jobs"][1]["id"]=11
        with self.assertRaises(ValueError): self.read()
if __name__=="__main__": unittest.main()
