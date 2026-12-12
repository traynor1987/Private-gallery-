from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
import unittest
from unittest.mock import Mock, patch
from zipfile import ZipFile

import novaos_build103_certification as certification
import test_novaos_security_shard_wiring as preview_fixtures
from collect_novaos_security_shards import BUILD103_SCOPE_STEP
from collect_novaos_build103_preview import FUNCTIONAL_TESTS as BUILD103_FUNCTIONAL_TESTS
from novaos_build100_admission import REPO_ID
from novaos_build103_release_assets import PUBLISHED_ASSETS, PUBLISHED_RELEASE, PUBLISHED_SOURCE, TAG
from novaos_build101_release_assets import url
from novaos_build100_evidence import ArtifactPin, upload_success_message
from novaos_build101_admission import PREPARE, PREPARE_STEPS
from novaos_release_dispatch import OWNER_ID, OWNER_LOGIN
from novaos_security_shard_evidence import MANDATORY_STEPS, artifact_name, job_name

SOURCE = "a" * 40
TREE = "b" * 40
SCOPE = b"exact scope bytes"
SCOPE_SHA = sha256(SCOPE).hexdigest()
OWNER = {"id": OWNER_ID, "type": "User", "login": OWNER_LOGIN}
REPO = "traynor1987/Private-gallery-"


def release_response():
    return {"id": PUBLISHED_RELEASE, "tag_name": TAG, "draft": False, "prerelease": False, "assets": [
        {"name": name, "id": identity, "size": size, "digest": f"sha256:{digest}", "state": "uploaded",
         "browser_download_url": url(TAG, name)} for name, (identity, size, digest) in PUBLISHED_ASSETS.items()
    ]}


class Build103CertificationTests(unittest.TestCase):
    def setUp(self):
        focused = {"workflow_id": 301, "workflow_sha256": "a" * 64, "run": 401, "attempt": 1,
                   "job": 501, "id": 601, "sha256": "b" * 64}
        shards = {**focused, "workflow_id": 302, "run": 402, "job": 502, "id": 602}
        self.enterContext(patch.multiple(certification, SOURCE=SOURCE, TREE=TREE,
                                         PREVIEW_PIN=(401, 501, 601, "sha256:" + focused["sha256"])))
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

    def test_refuses_substituted_debug_source_and_preview_even_with_updated_plan_digest(self):
        for key in ("source", "tree"):
            with self.subTest(key), patch.object(certification, key.upper(), "e" * 40):
                raw, digest = self.plan_input()
                with self.assertRaisesRegex(ValueError, "populated debug upgrade source and preview"):
                    certification.verify_certification(Mock(), Path.cwd(), source=SOURCE, tree=TREE,
                                                       evidence_bytes=raw, evidence_sha256=digest)
        self.plan["focused"]["sha256"] = "f" * 64
        raw, digest = self.plan_input()
        with self.assertRaisesRegex(ValueError, "populated debug upgrade source and preview"):
            certification.verify_certification(Mock(), Path.cwd(), source=SOURCE, tree=TREE,
                                               evidence_bytes=raw, evidence_sha256=digest)

    def test_current_stable_build_102_requires_the_exact_tag_and_full_asset_inventory(self):
        api = Mock()
        tag = {"ref": f"refs/tags/{TAG}", "object": {"type": "commit", "sha": PUBLISHED_SOURCE}}
        api.get.side_effect = [release_response(), tag]
        certification.verify_baseline(api)
        self.assertEqual([call.args[0] for call in api.get.call_args_list], ["releases/latest", f"git/ref/tags/{TAG}"])
        changed = release_response()
        changed["assets"][1]["digest"] = "sha256:" + "f" * 64
        api.get.side_effect = [changed, tag]
        with self.assertRaisesRegex(ValueError, "Published Build 102"):
            certification.verify_baseline(api)
        api.get.side_effect = [release_response(), {**tag, "object": {"type": "commit", "sha": SOURCE}}]
        with self.assertRaisesRegex(ValueError, "tag differs"):
            certification.verify_baseline(api)

    def test_actions_provenance_rejects_a_superseded_aggregate_or_different_workflow(self):
        api, repo = Mock(), Path.cwd()
        workflow = b"checked workflow content"
        pin = {**self.plan["security_shards"], "workflow_sha256": sha256(workflow).hexdigest()}
        args = (api, repo, pin, SOURCE, TREE, certification.WORKFLOW_PATH, certification.BUILD103_BRANCH,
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

    def test_certification_requires_build103_preview_and_aggregate_then_rechecks_baseline(self):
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
                         (certification.BUILD103_PREVIEW_WORKFLOW, certification.BUILD103_PREVIEW_BRANCH, "preview"))
        self.assertEqual(job.call_args_list[1].args[5:8],
                         (certification.WORKFLOW_PATH, certification.BUILD103_BRANCH, certification.AGGREGATE_JOB))
        self.assertEqual(archives.call_args_list[0].kwargs["validate_archive"].keywords["build"], 103)
        shard_check.assert_called_once_with(api, shard_run, report, focused, scope_sha256=SCOPE_SHA, build=103)

    def test_build103_shard_receipt_must_match_the_reviewed_scope(self):
        report = {f"{field}_sha256": "d" * 64 for field in ("plan", "baseline", "discovery", "app", "instrumentation", "toolchain")}
        report.update(source=SOURCE, tree=TREE, jvm_cases=836, shards=[{"shard": i} for i in range(1, 9)])
        with patch("novaos_build101_admission.paged_items"), patch("novaos_build101_admission.attempt_jobs"):
            with self.assertRaisesRegex(ValueError, "different protected-scope digest"):
                certification.check_shards(Mock(), {"id": 402}, report, self.plan["focused"], scope_sha256=SCOPE_SHA, build=103)


class Build103EvidenceRenderingTests(unittest.TestCase):
    def fixture(self, *, wrong_tree=False, android=170, jvm=836, scope_step=BUILD103_SCOPE_STEP):
        api, pages, payloads = Mock(), {}, {}
        api.get.side_effect = lambda endpoint, **query: pages[endpoint]
        api.download.side_effect = lambda endpoint, **limits: payloads[endpoint]
        pages["releases/latest"] = release_response()
        pages[f"git/ref/tags/{TAG}"] = {"ref": f"refs/tags/{TAG}", "object": {"type": "commit", "sha": PUBLISHED_SOURCE}}
        identity = {"id": REPO_ID, "full_name": REPO}
        recorded_at = "2026-12-11T20:00:00Z"

        def inventory(items, field):
            return {"total_count": len(items), field: items}

        def lane(run, workflow_id, workflow, branch):
            row = {"id": run, "workflow_id": workflow_id, "path": workflow, "head_sha": SOURCE,
                   "head_commit": {"tree_id": TREE}, "head_branch": branch, "event": "push", "run_attempt": 1,
                   "repository": identity, "head_repository": identity, "actor": OWNER, "triggering_actor": OWNER,
                   "status": "completed", "conclusion": "success"}
            jobs, artifacts = [], []
            pages[f"actions/runs/{run}"] = row
            pages[f"actions/workflows/{workflow_id}"] = {"id": workflow_id, "state": "active", "path": workflow}
            pages[f"actions/workflows/{workflow_id}/runs"] = inventory([row], "workflow_runs")
            return jobs, artifacts

        def uploaded(run, jobs, artifacts, pin, name, steps, output, upload_step, data):
            job = {"id": pin + 100, "run_id": run, "run_attempt": 1,
                   "head_sha": SOURCE, "head_branch": pages[f"actions/runs/{run}"]["head_branch"],
                   "started_at": recorded_at, "completed_at": recorded_at, "status": "completed", "conclusion": "success",
                   "name": name, "steps": [{"name": step, "status": "completed", "conclusion": "success",
                                            "started_at": recorded_at, "completed_at": recorded_at} for step in steps]}
            jobs.append(job)
            pages[f"actions/runs/{run}/attempts/1/jobs"] = inventory(jobs, "jobs")
            digest = sha256(data).hexdigest()
            meta = {"id": pin, "name": output, "expired": False, "digest": f"sha256:{digest}", "size_in_bytes": len(data),
                    "workflow_run": {"id": run, "head_sha": SOURCE, "head_branch": job["head_branch"],
                                     "repository_id": REPO_ID, "head_repository_id": REPO_ID}}
            artifacts.append(meta)
            pages[f"actions/runs/{run}/artifacts"] = inventory(artifacts, "artifacts")
            pages[f"actions/artifacts/{pin}"] = meta
            payloads[f"actions/artifacts/{pin}/zip"] = data
            if upload_step:
                self.assertIn(upload_step, steps)
                messages = [f"SHA256 digest of uploaded artifact zip is {digest}",
                            upload_success_message(output, ArtifactPin(run, 1, job["id"], pin, digest), len(data)),
                            f"Artifact download URL: https://github.com/{REPO}/actions/runs/{run}/artifacts/{pin}"]
                payloads[f"actions/jobs/{job['id']}/logs"] = "\n".join(f"{recorded_at} {message}" for message in messages).encode()
            return {"job_id": job["id"], "artifact_id": pin, "artifact_digest": meta["digest"], "attempt": 1}

        focused = 401
        preview = preview_fixtures.PreviewArchiveTests().archive(build=103)
        preview_jobs, preview_artifacts = lane(focused, 301, certification.BUILD103_PREVIEW_WORKFLOW,
                                               certification.BUILD103_PREVIEW_BRANCH)
        preview_upload = uploaded(focused, preview_jobs, preview_artifacts, 501, "preview", certification.BUILD103_PREVIEW_STEPS,
                                  certification.BUILD103_PREVIEW_ARTIFACT, certification.BUILD103_PREVIEW_UPLOAD, preview)
        self.enterContext(patch.multiple(certification, SOURCE=SOURCE, TREE=TREE,
                                         PREVIEW_PIN=(401, 601, 501, preview_upload["artifact_digest"])))
        security = 402
        jobs, artifacts = lane(security, 302, certification.WORKFLOW_PATH, certification.BUILD103_BRANCH)
        prep = uploaded(security, jobs, artifacts, 502, PREPARE, PREPARE_STEPS | {scope_step},
                        "novaos-security-inputs-attempt-1", None, b"prepare")
        shards = [dict(shard=i, android_cases=android, **uploaded(security, jobs, artifacts, 503 + i, job_name(i), MANDATORY_STEPS,
                                                            artifact_name(i, 1), None, f"shard {i}".encode()))
                  for i in range(1, 9)]
        report = {f"{field}_sha256": "d" * 64 for field in ("plan", "baseline", "discovery", "app", "instrumentation", "toolchain")}
        report.update(schema=1, decision="PASS", source=SOURCE, tree=SOURCE if wrong_tree else TREE, run_id=security, attempt=1,
                      scope_sha256=SCOPE_SHA, prepare=prep, shards=shards, jvm_cases=jvm, android_cases=android * 8,
                      focused_preview={"source": SOURCE, "tree": TREE, "run_id": focused,
                                       "screenshots": sorted(certification.BUILD103_PREVIEW_SHOTS),
                                       "protected_scope": {"sha256": SCOPE_SHA, "source": SOURCE, "tree": TREE},
                                       **{k: v for k, v in preview_upload.items() if k != "attempt"}})
        with BytesIO() as payload:
            with ZipFile(payload, "w") as archive:
                archive.writestr(certification.RECEIPT, json.dumps(report))
            uploaded(security, jobs, artifacts, 512, certification.AGGREGATE_JOB, certification.AGGREGATE_STEPS,
                     certification.AGGREGATE_ARTIFACT.format(attempt=1), certification.AGGREGATE_UPLOAD, payload.getvalue())
        return api

    def test_generates_exact_canonical_pins_after_full_receipt_verification(self):
        repo, api = Path.cwd(), self.fixture()
        with patch.object(certification, "commit_tree", return_value=TREE), patch.object(certification, "git", return_value=SCOPE):
            raw = certification.render_plan(api, repo, source=SOURCE, tree=TREE, focused_run=401, security_run=402)
        plan = certification.load_plan(raw, sha256(raw).hexdigest(), SOURCE, TREE)
        self.assertEqual(raw, certification.canonical_json(plan))
        self.assertEqual(plan["scope_sha256"], SCOPE_SHA)
        self.assertEqual((plan["focused"]["id"], plan["security_shards"]["id"]), (501, 512))
        self.assertEqual(plan["focused"]["workflow_sha256"], sha256(SCOPE).hexdigest())
        self.assertLessEqual({f"uk.co.traynor.privategallery.launcher.NovaLauncher72GesturesTest#{method}" for method in
                              ("holdAndMoveReordersDirectlyOnHomeAndSurvivesStoreReopen", "rightToLeftInsertionFollowsTheDisplayedOrder")},
                             BUILD103_FUNCTIONAL_TESTS)

    def test_lower_counts_and_prior_scope_step_are_rejected(self):
        with patch.object(certification, "commit_tree", return_value=TREE), patch.object(certification, "git", return_value=SCOPE):
            for arguments, reason in (({"android": 169}, "Android case inventory"), ({"jvm": 835}, "JVM case inventory"),
                                      ({"scope_step": "Verify the exact Build 102 protected scope"}, "Build 103 protected scope")):
                with self.subTest(arguments), self.assertRaisesRegex(ValueError, reason):
                    certification.render_plan(self.fixture(**arguments), Path.cwd(), source=SOURCE, tree=TREE,
                                              focused_run=401, security_run=402)

    def test_changed_aggregate_receipt_blocks_emission_even_with_a_valid_upload(self):
        api = self.fixture(wrong_tree=True)
        with patch.object(certification, "commit_tree", return_value=TREE), patch.object(certification, "git", return_value=SCOPE):
            with self.assertRaisesRegex(ValueError, "aggregate receipt differs from the exact successful attempt"):
                certification.render_plan(api, Path.cwd(), source=SOURCE, tree=TREE, focused_run=401, security_run=402)


if __name__ == "__main__":
    unittest.main()
