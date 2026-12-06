from copy import deepcopy
from hashlib import sha256
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import novaos_build100_admission as admission
import novaos_build100_baseline as baseline
from novaos_build100_intake import ENGINEERING_EVIDENCE_IDS, verify_evidence_identities


SOURCE = "a" * 40
TREE = "b" * 40
CONTROL_HEAD = "c" * 40
CONTROL_TREE = "d" * 40
CONTROL_PARENT = "e" * 40
CONTROL_PATH = "scripts/novaos_build100_admission.py"
CONTROL_CONTENT = b"reviewed local controls"
CONTROL_BLOB = "f" * 40


def github_account(user_id, login):
    return {"id": user_id, "login": login, "type": "User"}


def pr_record(number, head, branch, merged, author, reviewer):
    repo = {"id": admission.REPO_ID, "full_name": baseline.REPOSITORY}
    url = f"{admission.API}/pulls/{number}"
    return {
        "number": number,
        "snapshot": {"number": number, "url": url, "user": author, "merged": merged,
                     "state": "closed" if merged else "open", "merge_commit_sha": CONTROL_PARENT if merged else None,
                     "head": {"sha": head, "ref": branch, "repo": repo},
                     "base": {"sha": CONTROL_PARENT, "ref": "main", "repo": repo}},
        "review": {"id": 100 + number, "state": "APPROVED", "commit_id": head, "user": reviewer,
                   "pull_request_url": url, "submitted_at": "2026-12-06T07:30:00Z"},
    }


class AdmissionBundleTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.bundle = self.root / "bundle.json"
        self.authority_file = self.root / "trusted-authority.json"
        self.tools = self.root / "tools"
        self.archives = self.root / "archives"
        self.archives.mkdir()
        (self.root / "baseline").mkdir()

        pins, ci = {}, {}
        for index, lane in enumerate(admission.LANES):
            data = f"synthetic archive for {lane}".encode()
            digest = sha256(data).hexdigest()
            (self.archives / f"{digest}.zip").write_bytes(data)
            pins[lane] = {"source": SOURCE, "tree": TREE, "run": 410 + (lane != "focused"), "attempt": 1,
                          "job": 420 + index, "artifact": 430 + index, "sha256": digest}
            ci[lane] = {"run": {"id": pins[lane]["run"]}, "job": {"id": 420 + index},
                        "artifact": {"id": 430 + index, "size_in_bytes": len(data)}, "upload_log": f"{lane} upload"}
        ci.update(latest_full={"id": 411}, effective_jobs={"total_count": 3}, prerequisite_job_id=450,
                  effective_debug_job_id=451, prerequisite_log="focused prerequisite witness",
                  effective_debug_upload_log="effective debug upgrade witness")
        self.record = {
            "schema": 1,
            "intake": {"control_head": CONTROL_HEAD, "control_tree": CONTROL_TREE, "control_parent": CONTROL_PARENT,
                       "candidate": SOURCE, "candidate_tree": TREE, "evidence": pins},
            "pull_requests": {
                "control": pr_record(105, CONTROL_HEAD, "review/build100-control", True,
                                     github_account(10, "control-author"), github_account(20, "control-reviewer")),
                "production": pr_record(107, SOURCE, admission.BRANCH, False,
                                        github_account(11, "production-author"), github_account(21, "production-reviewer")),
            },
            "ci": ci,
            "baseline": {"release": {}, "tag_ref": {}, "candidate_tag_refs": []},
        }
        controls = [{"path": CONTROL_PATH, "mode": "100644", "sha256": sha256(CONTROL_CONTENT).hexdigest()}]
        control_digest = sha256(json.dumps(controls, sort_keys=True, separators=(",", ":")).encode()).hexdigest()
        self.authority = {
            "schema": 1,
            "bundle_sha256": "",
            "control": {"pr": 105, "head": CONTROL_HEAD, "tree": CONTROL_TREE, "review": 205,
                        "reviewer_id": 20, "controls_sha256": control_digest},
            "production": {"pr": 107, "head": SOURCE, "tree": TREE, "review": 207, "reviewer_id": 21},
            "ci_pins": deepcopy(pins),
        }
        self.plan = self.use_patch(admission, "plan_intake", side_effect=self.synthetic_intake)
        self.use_patch(admission, "tree_entries", return_value={CONTROL_PATH: f"100644 blob {CONTROL_BLOB}"})
        self.git = self.use_patch(admission, "git", return_value=CONTROL_CONTENT)
        self.ci = self.use_patch(admission, "verify_candidate_evidence", return_value={"full": {"android_cases": 1335}})
        self.runtime = self.use_patch(admission, "verify_runtime_evidence", return_value={"decision": "PASS"})
        self.baseline_metadata = self.use_patch(admission.baseline, "verify_baseline_release")
        self.baseline_files = self.use_patch(admission.baseline, "verify_baseline_assets", return_value=baseline.BASELINE_SHA256)

    def use_patch(self, module, name, **kwargs):
        patcher = patch.object(module, name, **kwargs)
        self.addCleanup(patcher.stop)
        return patcher.start()

    def synthetic_intake(self, repo, manifest):
        verify_evidence_identities(manifest["evidence"], manifest["candidate"], manifest["candidate_tree"])
        return {key: manifest[key] for key in ("candidate", "candidate_tree", "control_head", "control_tree", "control_parent")} | {
            "decision": "local_intake_plan_only", "control_paths": [CONTROL_PATH], "evidence_identities": manifest["evidence"],
        }

    @staticmethod
    def write(path, value):
        data = json.dumps(value, indent=2).encode()
        path.write_bytes(data)
        return sha256(data).hexdigest()

    def verify(self, *, unpinned_bundle=False, unpinned_authority=False):
        bundle_digest = self.write(self.bundle, self.record)
        self.authority["bundle_sha256"] = bundle_digest
        authority_digest = self.write(self.authority_file, self.authority)
        return admission.verify_admission(self.root, self.bundle, "0" * 64 if unpinned_bundle else bundle_digest,
                                          self.tools, self.authority_file, "0" * 64 if unpinned_authority else authority_digest)

    def test_binds_provenance_runtime_review_authority_and_baseline(self):
        result = self.verify()
        self.assertEqual(result["decision"], "offline_admission_review_only")
        self.assertEqual(result["review_custody"], "independent_authentication_still_required")
        self.assertEqual(result["release_authority"], "separate_owner_authorization_required")
        self.assertEqual(result["supplied_review_witnesses"]["production"]["pr"], 107)
        self.plan.assert_called_once_with(self.root, self.record["intake"])
        self.git.assert_called_once_with(self.root, "cat-file", "blob", CONTROL_BLOB)
        source, tree = self.ci.call_args.args
        self.assertEqual((source, tree), (SOURCE, TREE))
        full = self.ci.call_args.kwargs["full"]
        self.assertEqual(full.pin.artifact, self.record["intake"]["evidence"]["full"]["artifact"])
        self.assertEqual(self.ci.call_args.kwargs["effective_debug_upload_log"], "effective debug upgrade witness")
        self.runtime.assert_called_once_with(self.root, full.archive, SOURCE, TREE, full.pin.sha256)
        self.baseline_metadata.assert_called_once_with({}, {})
        self.baseline_files.assert_called_once_with(self.root / "baseline", self.tools)

    def test_rejects_mismatched_pins_and_self_asserted_authority(self):
        with self.assertRaisesRegex(ValueError, "Review bundle SHA-256"):
            self.verify(unpinned_bundle=True)
        with self.assertRaisesRegex(ValueError, "Review authority SHA-256"):
            self.verify(unpinned_authority=True)
        digest = self.write(self.bundle, self.record)
        with self.assertRaisesRegex(ValueError, "requires its own file"):
            admission.verify_admission(self.root, self.bundle, digest, self.tools, self.bundle, digest)

    def test_rejects_unapproved_reviewer_and_wrong_controls_digest(self):
        self.authority["production"]["reviewer_id"] = 999
        with self.assertRaisesRegex(ValueError, "exact production reviewer"):
            self.verify()
        self.authority["production"]["reviewer_id"] = 21
        self.authority["control"]["controls_sha256"] = "0" * 64
        with self.assertRaisesRegex(ValueError, "exact control reviewer or control bytes"):
            self.verify()
        self.ci.assert_not_called()

    def test_rejects_reviewer_matching_either_author_or_owner(self):
        review = self.record["pull_requests"]["production"]["review"]
        for user in (github_account(20, admission.OWNER_LOGIN.upper()), github_account(11, "alias"),
                     github_account(21, "control-author"), github_account(admission.OWNER_ID, "alias")):
            with self.subTest(user=user):
                review["user"] = user
                with self.assertRaisesRegex(ValueError, "separate from both PR authors and the release owner"):
                    self.verify()

    def test_rejects_wrong_pr_head_base_and_review_commit(self):
        production = deepcopy(self.record["pull_requests"]["production"])
        for field, key, bad, error in (("head", "sha", CONTROL_HEAD, "exact reviewed head"),
                                       ("base", "ref", "foundation", "same-repository main"),
                                       ("base", "sha", CONTROL_HEAD, "exact control parent"),
                                       ("head", "repo", {"id": 7, "full_name": "someone/fork"}, "same-repository main")):
            with self.subTest(field=field, key=key):
                self.record["pull_requests"]["production"] = deepcopy(production)
                self.record["pull_requests"]["production"]["snapshot"][field][key] = bad
                with self.assertRaisesRegex(ValueError, error):
                    self.verify()
        self.record["pull_requests"]["production"] = production
        production["review"]["commit_id"] = CONTROL_HEAD
        with self.assertRaisesRegex(ValueError, "approval of the exact PR head"):
            self.verify()

    def test_rejects_engineering_archive_even_if_restamped_to_candidate(self):
        self.record["intake"]["evidence"]["full"]["artifact"] = next(iter(ENGINEERING_EVIDENCE_IDS["artifact"]))
        with self.assertRaisesRegex(ValueError, "reuses an engineering-only"):
            self.verify()
        self.ci.assert_not_called()

    def test_rejects_different_ci_pin_and_requires_runtime_result(self):
        self.authority["ci_pins"]["full"]["attempt"] = 2
        with self.assertRaisesRegex(ValueError, "does not pin the exact CI evidence"):
            self.verify()
        self.authority["ci_pins"]["full"]["attempt"] = 1
        self.runtime.side_effect = ValueError("missing raw runtime evidence")
        with self.assertRaisesRegex(ValueError, "missing raw runtime evidence"):
            self.verify()
        self.baseline_files.assert_not_called()

    def test_rejects_unavailable_tag_and_missing_or_linked_archives(self):
        self.record["baseline"]["candidate_tag_refs"] = [{"ref": "refs/tags/v2.1.0"}]
        with self.assertRaisesRegex(ValueError, "exact release tag is unused"):
            self.verify()
        self.baseline_files.assert_not_called()
        digest = self.record["intake"]["evidence"]["focused"]["sha256"]
        path = self.archives / f"{digest}.zip"
        actual = self.archives / "redirected.zip"
        path.rename(actual)
        path.symlink_to(actual)
        with self.assertRaisesRegex(ValueError, "Missing or wrong-sized local focused archive"):
            self.verify()


if __name__ == "__main__":
    unittest.main()
