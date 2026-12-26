import copy
import unittest

import novaos_security_shard_evidence as evidence


class SkippedHistoryTest(unittest.TestCase):
    def setUp(self):
        self.run = dict(id=1, run_attempt=2, head_sha="a"*40, head_branch=evidence.BUILD109_BRANCH)
        self.name = "Build 101 prepared API 37 comparison"
        self.old = dict(id=1, run_id=1, run_attempt=1, head_sha=self.run["head_sha"],
                        head_branch=self.run["head_branch"], name=self.name,
                        status="completed", conclusion="skipped", steps=[],
                        started_at="2026-12-26T13:31:11Z", completed_at="2026-12-26T13:31:10Z",
                        created_at="2026-12-26T13:31:11Z", runner_id=None, runner_name=None,
                        runner_group_id=None, runner_group_name=None, labels=["ubuntu-24.04"])
        self.new = dict(self.old, id=2, run_attempt=2, started_at="2026-12-26T14:26:50Z",
                        created_at="2026-12-26T14:26:50Z")

    def history(self):
        return {i: dict(total_count=1, jobs=[j]) for i,j in ((1,self.old),(2,self.new))}

    def test_relisted_unexecuted_legacy_placeholder_is_not_new_execution(self):
        pages = evidence.original_attempt_jobs(self.run, self.history())
        self.assertEqual(pages[1]["jobs"], [self.old])
        self.assertEqual(pages[2]["jobs"], [])

    def test_executed_job_cannot_use_placeholder_exception(self):
        for changes in (dict(steps=[{"name":"run"}]), dict(runner_id=123), dict(conclusion="success"),
                        dict(completed_at="2026-12-26T13:31:09Z"), dict(labels=["different"])):
            with self.subTest(changes=changes):
                original = self.new
                self.new = dict(original, **changes)
                try:
                    with self.assertRaises(ValueError):
                        evidence.original_attempt_jobs(self.run, self.history())
                finally:
                    self.new = original

    def test_mandatory_shard_never_uses_placeholder_exception(self):
        self.new["name"] = self.old["name"] = "Android 17 security shard 2"
        with self.assertRaises(ValueError):
            evidence.original_attempt_jobs(self.run, self.history())
