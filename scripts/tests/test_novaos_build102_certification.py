from hashlib import sha256
import json
from pathlib import Path
import unittest
from unittest.mock import Mock, patch

import novaos_build102_certification as certification
from novaos_build101_release_assets import PUBLISHED_ASSETS, PUBLISHED_RELEASE, PUBLISHED_SOURCE, TAG, url
from novaos_build100_evidence import ArtifactPin
from novaos_release_dispatch import OWNER_ID, OWNER_LOGIN

SOURCE = "a" * 40
TREE = "b" * 40
SCOPE = b"exact scope bytes"
SCOPE_SHA = sha256(SCOPE).hexdigest()
OWNER = {"id": OWNER_ID, "type": "User", "login": OWNER_LOGIN}


def release_response():
    return {"id": PUBLISHED_RELEASE, "tag_name": TAG, "draft": False, "prerelease": False, "assets": [
        {"name": name, "id": identity, "size": size, "digest": f"sha256:{digest}", "state": "uploaded",
         "browser_download_url": url(TAG, name)} for name, (identity, size, digest) in PUBLISHED_ASSETS.items()
    ]}


class Build102CertificationTests(unittest.TestCase):
    def setUp(self):
        focused = {"workflow_id": 301, "workflow_sha256": "a" * 64, "run": 401, "attempt": 1,
                   "job": 501, "id": 601, "sha256": "b" * 64}
        shards = {**focused, "workflow_id": 302, "run": 402, "job": 502, "id": 602}
        self.plan = {"schema": 1, "source": SOURCE, "tree": TREE, "scope_sha256": SCOPE_SHA,
                     "focused": focused, "security_shards": shards}

    def plan_input(self):
        raw = json.dumps(self.plan).encode()
        return raw, sha256(raw).hexdigest()

    def test_exact_reviewed_evidence_plan_rejects_reused_pins_or_different_candidate(self):
        raw, digest = self.plan_input()
        self.assertEqual(certification.load_plan(raw, digest, SOURCE, TREE), self.plan)
        with self.assertRaisesRegex(ValueError, "different candidate"):
            certification.load_plan(raw, digest, TREE, SOURCE)
        with self.assertRaisesRegex(ValueError, "Missing or changed"):
            certification.load_plan(raw + b" ", digest, SOURCE, TREE)
        self.plan["focused"]["job"] = self.plan["security_shards"]["job"]
        with self.assertRaisesRegex(ValueError, "separate Actions identities"):
            certification.load_plan(*self.plan_input(), SOURCE, TREE)

    def test_current_stable_build_101_requires_the_exact_tag_and_full_asset_inventory(self):
        api = Mock()
        tag = {"ref": f"refs/tags/{TAG}", "object": {"type": "commit", "sha": PUBLISHED_SOURCE}}
        api.get.side_effect = [release_response(), tag]
        certification.verify_baseline(api)
        self.assertEqual([call.args[0] for call in api.get.call_args_list], ["releases/latest", f"git/ref/tags/{TAG}"])
        changed = release_response()
        changed["assets"][1]["digest"] = "sha256:" + "f" * 64
        api.get.side_effect = [changed, tag]
        with self.assertRaisesRegex(ValueError, "Published Build 101"):
            certification.verify_baseline(api)
        api.get.side_effect = [release_response(), {**tag, "object": {"type": "commit", "sha": SOURCE}}]
        with self.assertRaisesRegex(ValueError, "tag differs"):
            certification.verify_baseline(api)

    def test_actions_provenance_rejects_a_superseded_aggregate_or_different_workflow(self):
        api, repo = Mock(), Path.cwd()
        workflow = b"checked workflow content"
        pin = {**self.plan["security_shards"], "workflow_sha256": sha256(workflow).hexdigest()}
        args = (api, repo, pin, SOURCE, TREE, certification.WORKFLOW_PATH, certification.BUILD102_BRANCH,
                certification.AGGREGATE_JOB, certification.AGGREGATE_STEPS)
        with patch.object(certification, "git", return_value=b"modified workflow"):
            with self.assertRaisesRegex(ValueError, "workflow bytes differ"):
                certification.checked_job(*args)
        with patch.object(certification, "git", return_value=workflow), \
                patch.object(certification, "verified_run", return_value={"id": pin["run"], "run_attempt": 2}), \
                patch.object(certification, "paged_items", return_value=[{"id": pin["run"]}]), \
                patch.object(certification, "latest_job", return_value={"id": pin["job"], "run_attempt": 1}):
            with self.assertRaisesRegex(ValueError, "current exact job and attempt"):
                certification.checked_job(*args)

    def test_certification_requires_build102_preview_and_aggregate_then_rechecks_baseline(self):
        raw, digest = self.plan_input()
        focused, shards = self.plan["focused"], self.plan["security_shards"]
        focused_run = {"id": focused["run"]}
        shard_run = {"id": shards["run"], "actor": OWNER, "triggering_actor": OWNER}
        certification_jobs = [
            (run, {"id": pin["job"]}, ArtifactPin(pin["run"], pin["attempt"], pin["job"], pin["id"], pin["sha256"]))
            for run, pin in ((focused_run, focused), (shard_run, shards))
        ]
        report = {"schema": 1, "decision": "PASS", "source": SOURCE, "tree": TREE,
                  "run_id": shard_run["id"], "attempt": 1}
        api = Mock()
        api.get.side_effect = [shard_run, focused_run]
        with patch.object(certification, "git", return_value=SCOPE), patch.object(certification, "commit_tree", return_value=TREE), \
                patch.object(certification, "verify_baseline") as baseline, \
                patch.object(certification, "checked_job", side_effect=certification_jobs) as job, \
                patch.object(certification, "artifact", side_effect=[{}, {"receipt.json": json.dumps(report).encode()}]) as archives, \
                patch.object(certification, "check_shards") as shard_check:
            result = certification.verify_certification(api, Path.cwd(), source=SOURCE, tree=TREE,
                                                       evidence_bytes=raw, evidence_sha256=digest)
        self.assertEqual(result["baseline_release"], PUBLISHED_RELEASE)
        self.assertEqual(result["certification_sha256"], digest)
        self.assertEqual(baseline.call_count, 2)
        self.assertEqual(job.call_args_list[0].args[5:8],
                         (certification.BUILD102_PREVIEW_WORKFLOW, certification.BUILD102_PREVIEW_BRANCH, "preview"))
        self.assertEqual(job.call_args_list[1].args[5:8],
                         (certification.WORKFLOW_PATH, certification.BUILD102_BRANCH, certification.AGGREGATE_JOB))
        self.assertEqual(archives.call_args_list[0].kwargs["validate_archive"].keywords["build"], 102)
        shard_check.assert_called_once_with(api, shard_run, report, focused, scope_sha256=SCOPE_SHA)

    def test_build102_shard_receipt_must_match_the_reviewed_scope(self):
        report = {f"{field}_sha256": "d" * 64 for field in ("plan", "baseline", "discovery", "app", "instrumentation", "toolchain")}
        report.update(source=SOURCE, tree=TREE, jvm_cases=806, shards=[{"shard": i} for i in range(1, 9)])
        with patch("novaos_build101_admission.paged_items"), patch("novaos_build101_admission.attempt_jobs"):
            with self.assertRaisesRegex(ValueError, "different protected-scope digest"):
                certification.check_shards(Mock(), {"id": 402}, report, self.plan["focused"], scope_sha256=SCOPE_SHA)


if __name__ == "__main__":
    unittest.main()
