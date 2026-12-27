"""Synthetic hosted collector route and retry-history checks; no network requests."""
import os
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock, patch

import collect_novaos_security_shards as actions
import novaos_security_shard_evidence as evidence
import novaos107_recipient_probe as probe


class Collector110Test(unittest.TestCase):
    def test_exact_branch_and_prepare_download_cap(self):
        self.assertEqual(evidence.SECURITY_BUILDS[evidence.BUILD110_BRANCH], 110)
        self.assertEqual(evidence.SECURITY_BUILDS[evidence.BUILD109_BRANCH], 109)
        run = {"head_branch": evidence.BUILD110_BRANCH}
        job = {"name": actions.PREPARE_JOB}
        args = (run, job, actions.PREPARE_ARTIFACT, actions.PREPARE_UPLOAD)
        self.assertEqual(actions.artifact_download_limit(*args), 320 << 20)
        self.assertEqual(actions.artifact_download_limit(run, job, "wrong", actions.PREPARE_UPLOAD), 256 << 20)
        self.assertEqual(actions.artifact_download_limit(run, {"name": "wrong"}, actions.PREPARE_ARTIFACT,
                                                         actions.PREPARE_UPLOAD), 256 << 20)

    def test_build110_prerequisite_does_not_fall_back_to_legacy_preview(self):
        api, run = Mock(), {"head_branch": evidence.BUILD110_BRANCH}
        scope, local, event = {"scope": 110}, {"local": 110}, {"event": "synthetic"}
        with patch.dict(os.environ, {"GITHUB_EVENT_PATH": "synthetic-event.json"}), \
                patch.object(actions, "read_json", return_value=event), \
                patch("novaos_build110_scope.authenticate_scope", return_value=(scope, local)) as scoped, \
                patch("novaos_build110_prerequisites.authenticate_precertification",
                      return_value={"full_security_prerequisite_satisfied": True}) as qualified, \
                patch.object(actions, "authenticate_scope", side_effect=AssertionError("historical scope")):
            self.assertEqual(actions.prerequisite(api, run, "a"*40, "b"*40, 110),
                             {"full_security_prerequisite_satisfied": True})
            scoped.assert_called_once_with(api, Path.cwd(), run, "a"*40, "b"*40, event)
            qualified.assert_called_once_with(api, actions, actions.owner, Path.cwd(), scope, local)

    def test_recipient_probe_artifact_and_exact_non_fixture_selection(self):
        self.assertEqual(probe.artifact_name(evidence.BUILD109_BRANCH), "novaos109-recipient-probe-attempt-1")
        self.assertEqual(probe.artifact_name(evidence.BUILD110_BRANCH), "novaos110-recipient-probe-attempt-1")
        with self.assertRaises(ValueError):
            probe.artifact_name("refs/heads/main")
        unaffected = "zzz.ExampleTest#someSimpleProbe"
        cases = sorted(probe.BUILD110_SHARD_ONLY) + [unaffected]
        work = [{"fixture": None, "cases": [case], "selections": [case]} for case in cases]
        plan = {"product_source": probe.BUILD110_PRODUCT, "shards": [{"work": work}]}
        self.assertEqual(probe.choice(plan), (unaffected, [unaffected]))
        # The previous chooser remains unchanged on historical products.
        old = {**plan, "product_source": "a"*40}
        self.assertEqual(probe.choice(old), (cases[0], [cases[0]]))
        work.pop()
        with self.assertRaises(ValueError):
            probe.choice(plan)

    def test_receive_prepare_requires_build110_exact_steps_and_reauthenticates(self):
        api = Mock()
        run = {"head_branch": evidence.BUILD110_BRANCH, "id": 110}
        plan = {k: k for k in actions.BINDINGS}
        receipt = {"schema": 1, "decision": "PASS", "attempt": 1, **plan}
        job, pin, expected_preview = Mock(), Mock(), {"exact": 110}
        with TemporaryDirectory() as tmp:
            stage = Path(tmp) / "inputs"
            with patch.object(actions, "STAGE", stage), \
                    patch.object(actions, "successful", return_value=job) as succeeded, \
                    patch.object(actions, "artifact_for", return_value={}), \
                    patch.object(actions, "authenticate_artifact", return_value=(b"", pin)), \
                    patch.object(evidence, "read_archive", return_value=receipt), \
                    patch.object(actions, "read_json", side_effect=[expected_preview, plan]), \
                    patch.object(actions, "prerequisite", return_value=expected_preview) as qualified, \
                    patch.object(actions, "verify_apk_metadata"), patch.object(actions, "verify_compose_seed"), \
                    patch.object(actions, "plan_directory", return_value=plan), \
                    patch.object(actions, "verify_input_hashes"):
                self.assertEqual(actions.receive_prepare(api, run, "a"*40, "b"*40, {"jobs": []},
                                                         {"artifacts": []}), (plan, job, pin))
                steps = succeeded.call_args.args[-1]
                self.assertTrue(actions.PREPARE_STEPS <= steps)
                self.assertTrue({"Verify retained exact Build 110 case and fixture inventory",
                                 "Verify the exact Build 110 protected scope",
                                 "Verify the pinned Tesseract model before compilation",
                                 "Prepare exact admitted model and runtime inputs"} <= steps)
                qualified.assert_called_once_with(api, run, "a"*40, "b"*40, 110)


class History110Test(unittest.TestCase):
    def setUp(self):
        self.run = dict(id=110, run_attempt=2, head_sha="a"*40, head_branch=evidence.BUILD110_BRANCH)
        self.name = "Build 101 prepared API 37 comparison"
        self.old = dict(id=1, run_id=110, run_attempt=1, head_sha=self.run["head_sha"],
                        head_branch=self.run["head_branch"], name=self.name,
                        status="completed", conclusion="skipped", steps=[],
                        started_at="2026-12-26T13:31:11Z", completed_at="2026-12-26T13:31:10Z",
                        created_at="2026-12-26T13:31:11Z", runner_id=None, runner_name=None,
                        runner_group_id=None, runner_group_name=None, labels=["ubuntu-24.04"])
        self.new = dict(self.old, id=2, run_attempt=2, started_at="2026-12-26T14:26:50Z",
                        created_at="2026-12-26T14:26:50Z")

    def history(self, old=None, new=None):
        return {1: {"jobs": [old or self.old], "total_count": 1},
                2: {"jobs": [new or self.new], "total_count": 1}}

    def test_relisted_never_executed_legacy_placeholder_only(self):
        pages = evidence.original_attempt_jobs(self.run, self.history())
        self.assertEqual(pages[1]["jobs"], [self.old])
        self.assertFalse(pages[2]["jobs"])
        for change in ({"steps": [{"name": "run"}]}, {"runner_id": 11},
                       {"conclusion": "success"}, {"labels": ["different"]},
                       {"completed_at": "2026-12-26T13:31:09Z"}):
            with self.subTest(change=change), self.assertRaises(ValueError):
                evidence.original_attempt_jobs(self.run, self.history(new={**self.new, **change}))
        mandatory = {"name": evidence.job_name(2)}
        with self.assertRaises(ValueError):
            evidence.original_attempt_jobs(self.run, self.history({**self.old, **mandatory}, {**self.new, **mandatory}))

    def test_preserves_seven_real_passes_when_one_failed_shard_reruns(self):
        first = [dict(id=100+i, run_id=110, run_attempt=1, head_sha=self.run["head_sha"],
                      head_branch=self.run["head_branch"], name=evidence.job_name(i),
                      status="completed", conclusion="failure" if i == 2 else "success",
                      started_at="2026-12-26T13:45:00Z", completed_at="2026-12-26T14:00:00Z",
                      steps=[{"name": "Verify shard results", "conclusion": "success"}])
                 for i in range(1, 9)]
        second = [dict(job, id=job["id"]+10, run_attempt=2) for job in first]
        second[1].update(started_at="2026-12-26T14:40:00Z", completed_at="2026-12-26T15:00:00Z",
                         conclusion="success")
        attempts = {1: {"jobs": first+[self.old], "total_count": 9},
                    2: {"jobs": second+[self.new], "total_count": 9}}
        latest = evidence.latest_jobs(self.run, attempts)
        self.assertEqual(latest[evidence.job_name(2)], (2, second[1]))
        for i in (1, 3, 4, 5, 6, 7, 8):
            self.assertEqual(latest[evidence.job_name(i)], (1, first[i-1]))
        # Successful jobs cannot masquerade as an allowed rerun.
        second[0].update(started_at="2026-12-26T14:50:00Z", completed_at="2026-12-26T15:10:00Z")
        with self.assertRaises(ValueError):
            evidence.latest_jobs(self.run, attempts)


if __name__ == "__main__":
    unittest.main()
