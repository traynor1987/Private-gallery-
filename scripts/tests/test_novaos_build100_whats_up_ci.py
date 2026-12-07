from copy import deepcopy
from pathlib import Path
import unittest

import verify_novaos_whats_up_prerequisite as gate


class PrerequisiteTest(unittest.TestCase):
    source = "a" * 40
    tree = "b" * 40
    workflow = 20

    def setUp(self):
        repo = {"id": gate.REPO_ID, "full_name": gate.REPO}
        self.run = {"id": 21, "workflow_id": self.workflow, "run_attempt": 1,
                    "head_sha": self.source, "head_commit": {"tree_id": self.tree},
                    "head_branch": gate.BRANCH, "event": "push", "path": gate.WORKFLOW,
                    "repository": repo, "head_repository": repo,
                    "status": "completed", "conclusion": "success"}
        job = {"id": 22, "run_id": 21, "run_attempt": 1, "head_sha": self.source,
               "name": "verify", "status": "completed", "conclusion": "success",
               "steps": [{"name": name, "conclusion": "success"} for name in sorted(gate.REQUIRED)]}
        self.jobs = {"total_count": 1, "jobs": [job]}
        archive = {"id": 23, "name": gate.ARTIFACT, "expired": False, "size_in_bytes": 500,
                   "digest": "sha256:" + "d" * 64,
                   "workflow_run": {"id": 21, "head_sha": self.source, "head_branch": gate.BRANCH,
                                    "repository_id": gate.REPO_ID, "head_repository_id": gate.REPO_ID}}
        self.archives = {"total_count": 1, "artifacts": [archive]}

    def check(self):
        return gate.receipt(self.run, self.jobs, self.archives, self.source, self.tree, self.workflow)

    def test_exact_prerequisite(self):
        self.assertEqual(self.check(), {"source": self.source, "tree": self.tree, "run": 21,
                                       "attempt": 1, "job": 22, "artifact": 23,
                                       "digest": "sha256:" + "d" * 64})

    def test_reject_different_ref_workflow_attempt_and_tree(self):
        for field, bad in (("head_branch", "feature/novaos2-wave-b"), ("workflow_id", 21),
                           ("run_attempt", 2), ("head_commit", {"tree_id": "c" * 40})):
            with self.subTest(field=field):
                old = self.run[field]
                self.run[field] = bad
                with self.assertRaisesRegex(ValueError, "Wrong focused run"):
                    self.check()
                self.run[field] = old

    def test_reject_wrong_job_or_attempt_and_missing_step(self):
        job = self.jobs["jobs"][0]
        for field, bad in (("name", "another job"), ("run_id", 100), ("run_attempt", 2)):
            with self.subTest(field=field):
                old = job[field]
                job[field] = bad
                with self.assertRaisesRegex(ValueError, "Wrong focused job"):
                    self.check()
                job[field] = old
        job["steps"].pop()
        with self.assertRaisesRegex(ValueError, "focused job steps"):
            self.check()

    def test_reject_incomplete_archive_inventory_or_substitution(self):
        self.archives["total_count"] = 2
        with self.assertRaisesRegex(ValueError, "focused artifacts"):
            self.check()
        self.archives["total_count"] = 1
        self.archives["artifacts"][0]["workflow_run"]["head_sha"] = "c" * 40
        with self.assertRaisesRegex(ValueError, "Wrong focused artifact"):
            self.check()

    def test_reject_multiple_eligible_runs(self):
        with self.assertRaisesRegex(ValueError, "focused workflow_runs"):
            gate.only({"total_count": 2, "workflow_runs": [self.run, deepcopy(self.run)]},
                      "workflow_runs", allow_empty=True)

    def test_focused_step_names_match_exact_verification_workflow(self):
        contents = (Path(__file__).parents[2] / ".github/workflows" / gate.FILENAME).read_text()
        for step in gate.REQUIRED - {"Run actions/upload-artifact@v4"}:
            self.assertIn(f"- name: {step}\n", contents)
        self.assertIn("  push:\n    branches: [review/novaos100-whats-up-pr-first-checks-v3]\n", contents)
        self.assertIn("github.ref == 'refs/heads/review/novaos100-whats-up-pr-first-checks-v3'", contents)
        self.assertIn("github.run_attempt == '1'", contents)
        self.assertNotIn("workflow_dispatch:", contents)


class VerificationMergeTest(unittest.TestCase):
    def test_exact_pr93_successor_and_unchanged_product(self):
        from unittest.mock import patch
        import novaos_build100_whats_up as source

        head, merged, candidate = ("a" * 40, "b" * 40, "c" * 40)
        control_tree, product_tree = "d" * 40, "e" * 40
        commits = {source.ANCHOR: source.ANCHOR_TREE, source.INERT_HEAD: source.INERT_TREE,
                   source.INERT_MERGE: source.INERT_TREE, head: control_tree,
                   merged: control_tree, candidate: product_tree}
        ancestry = {source.INERT_HEAD: [source.ANCHOR], source.INERT_MERGE: [source.ANCHOR, source.INERT_HEAD],
                    head: [source.INERT_MERGE], merged: [source.INERT_MERGE, head], candidate: [merged]}
        inert = {path: "old" for path in source.VERIFICATION_PATHS}
        proposal = {path: "new" for path in source.VERIFICATION_PATHS}
        with patch.object(source, "commit_tree", side_effect=lambda _, sha: commits[sha]), \
                patch.object(source, "parents", side_effect=lambda _, sha: ancestry[sha]), \
                patch.object(source, "tree_entries", side_effect=lambda _, sha: (
                    inert if sha == source.INERT_TREE else proposal)), \
                patch.object(source, "verify_overlay", return_value=["product"]) as overlay:
            result = source.verify_verification_source(Path("."), head, merged, candidate, control_tree)
            self.assertEqual(result["inert_merge"], source.INERT_MERGE)
            self.assertEqual(result["tree"], product_tree)
            overlay.assert_called_once_with(Path("."), control_tree, product_tree)
            proposal["unreviewed file"] = "new"
            with self.assertRaisesRegex(ValueError, "outside their exact allowance"):
                source.verify_verification_source(Path("."), head, merged, candidate, control_tree)
            del proposal["unreviewed file"]
            ancestry[head] = [source.ANCHOR]
            with self.assertRaisesRegex(ValueError, "over PR #93"):
                source.verify_verification_source(Path("."), head, merged, candidate, control_tree)
            ancestry[head] = [source.INERT_MERGE]
            ancestry[source.INERT_MERGE] = [source.INERT_HEAD, source.ANCHOR]
            with self.assertRaisesRegex(ValueError, "inert PR #93"):
                source.verify_verification_source(Path("."), head, merged, candidate, control_tree)
