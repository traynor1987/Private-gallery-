from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
from struct import pack
import subprocess
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

import yaml

import novaos_security_companions as companions

import collect_novaos_security_shards as actions
import novaos_security_shard_evidence as aggregate
from novaos_security_shard_runtime import BOM_PINS, REPO, compose_seed
from novaos_security_shards import baseline, required_regressions

SOURCE = "a" * 40
TREE = "b" * 40


class WorkflowWiringTests(unittest.TestCase):
    def test_partial_retry_keeps_original_successful_execution(self):
        run = {"id": 100, "run_attempt": 2, "head_sha": SOURCE, "head_branch": aggregate.BRANCH}
        first = [
            {"id": 1000 + i, "run_id": run["id"], "run_attempt": 1, "head_sha": SOURCE,
             "head_branch": aggregate.BRANCH, "name": aggregate.job_name(i), "status": "completed",
             "conclusion": "failure" if i == 2 else "success",
             "started_at": "2026-12-10T11:10:41Z", "completed_at": "2026-12-10T11:25:02Z",
             "steps": [{"name": "Verify shard results", "status": "completed"}]}
            for i in range(1, 9)
        ]
        second = [dict(row, id=row["id"] + 10, run_attempt=2) for row in first]
        second[1].update(conclusion="success", started_at="2026-12-10T12:08:22Z", completed_at="2026-12-10T12:26:10Z")
        attempts = {1: {"jobs": first, "total_count": 8}, 2: {"jobs": second, "total_count": 8}}
        effective = aggregate.latest_jobs(run, attempts)
        self.assertEqual(effective[aggregate.job_name(1)], (1, first[0]))
        self.assertEqual(effective[aggregate.job_name(2)], (2, second[1]))
        second[0]["steps"] = [{"name": "Unverified step", "status": "completed"}]
        with self.assertRaisesRegex(ValueError, "differs from its original execution"):
            aggregate.latest_jobs(run, attempts)

    def test_seed_requires_exact_dependency_metadata(self):
        seed = compose_seed()
        primary = b"original plugin metadata"
        extra = b"extra BOM metadata"
        seed.PINS = {"plugin.pom": sha256(primary).hexdigest()}
        bom = next(iter(BOM_PINS))
        extra_pins = {bom: sha256(extra).hexdigest()}
        with TemporaryDirectory() as directory:
            root = Path(directory)
            plugin = root / seed.RELATIVE / "plugin.pom"
            plugin.parent.mkdir(parents=True)
            plugin.write_bytes(primary)
            seed.verify(root)
            with self.assertRaisesRegex(ValueError, "Unexpected Compose seed paths"):
                seed.verify(root, extra_pins)
            metadata = root / bom
            metadata.parent.mkdir(parents=True)
            metadata.write_bytes(extra)
            seed.verify(root, extra_pins)
            with self.assertRaisesRegex(ValueError, "Unexpected Compose seed paths"):
                seed.verify(root)
            metadata.write_bytes(b"tampered")
            with self.assertRaisesRegex(ValueError, "SHA-256 mismatch"):
                seed.verify(root, extra_pins)

    def test_workflow_requires_the_pinned_source_and_preview(self):
        path = REPO / aggregate.WORKFLOW_PATH
        workflow = yaml.load(path.read_text(), Loader=yaml.BaseLoader)
        self.assertEqual(workflow["on"], {"push": {"branches": [aggregate.BRANCH]}})
        self.assertEqual(workflow["permissions"], {"contents": "read"})
        jobs = workflow["jobs"]
        self.assertEqual(set(jobs), {"prepare", "shard", "aggregate", *companions.JOBS})
        for job in jobs.values():
            self.assertIn("github.sha == vars.NOVAOS_BUILD101_SOURCE", job["if"])
            self.assertEqual(job["permissions"], {"contents": "read", "actions": "read"})
        prepare = jobs["prepare"]
        self.assertIn("github.run_attempt == '1'", prepare["if"])
        self.assertIn("vars.NOVAOS_BUILD101_PREVIEW_SHA256 != ''", prepare["if"])
        shard = jobs["shard"]
        self.assertEqual(shard["strategy"], {
            "fail-fast": "false", "matrix": {"shard": [str(i) for i in range(1, 9)]},
        })
        self.assertEqual(jobs["aggregate"]["needs"], ["prepare", "shard"])
        self.assertEqual(jobs["focused_comparison"]["needs"], ["prepare", "final_four"])
        self.assertEqual(jobs["final_four"]["needs"], "prepare")
        self.assertEqual(jobs["focused_api37"]["needs"], "prepare")
        for job, required in ((prepare, actions.PREPARE_STEPS), (shard, aggregate.MANDATORY_STEPS)):
            self.assertLessEqual(required, {step.get("name") for step in job["steps"]})

    def test_repository_and_attempt_guard(self):
        source, tree = subprocess.check_output(["git", "rev-parse", "HEAD", "HEAD^{tree}"],
                                               cwd=REPO, text=True).splitlines()
        branch = "refs/heads/" + aggregate.BRANCH
        repo = "traynor1987/Private-gallery-"
        env = {"PATH": "/usr/bin:/bin", "GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted",
               "GITHUB_REPOSITORY": repo, "GITHUB_REPOSITORY_ID": "1374324372",
               "GITHUB_EVENT_NAME": "push", "GITHUB_REF": branch,
               "GITHUB_WORKFLOW_REF": f"{repo}/{aggregate.WORKFLOW_PATH}@{branch}",
               "GITHUB_SHA": source, "GITHUB_WORKFLOW_SHA": source, "NOVAOS_BUILD101_SOURCE": source,
               "NOVAOS_BUILD101_TREE": tree, "GITHUB_RUN_ID": "123",
               "GITHUB_RUN_ATTEMPT": "2", "GITHUB_JOB": "shard", "NOVAOS_SECURITY_SHARD": "8"}

        def guard(action, **changes):
            return subprocess.run(["bash", "scripts/verify_novaos_security_context.sh", action],
                                  env={**env, **changes}, cwd=REPO, capture_output=True).returncode

        self.assertEqual(0, guard("shard"))
        self.assertNotEqual(0, guard("shard", GITHUB_WORKFLOW_SHA=SOURCE))
        self.assertNotEqual(0, guard("shard", GITHUB_REPOSITORY_ID="1"))
        self.assertNotEqual(0, guard("shard", GITHUB_REF="refs/heads/main"))
        self.assertNotEqual(0, guard("shard", NOVAOS_SECURITY_SHARD="9"))
        self.assertNotEqual(0, guard("prepare", GITHUB_JOB="prepare"))
        self.assertEqual(0, guard("prepare", GITHUB_JOB="prepare", GITHUB_RUN_ATTEMPT="1"))

    def test_final_four_preserves_the_wide_and_fresh_group_assignments(self):
        cases = companions.group_table("run_build99_final_four.sh")
        self.assertEqual(set(cases), {
            "gallery", "screenshot", "hidden-settings", "toolbar", "together", "editor-then-recreation",
            "privacy-lifecycle", "gallery-storage", "hidden-privacy", "browser-behavior", "launcher-guardian",
            "cover", "inner",
        })
        four = ",".join(cases[name] for name in ("gallery", "screenshot", "hidden-settings", "toolbar"))
        for mode in ("together", "cover", "inner"):
            self.assertEqual(cases[mode], four)
        compare = companions.group_table("run_build99_focus_comparison.sh")
        self.assertEqual(len(compare), 17)
        self.assertEqual(compare["screenshot_recreation"], cases["screenshot"])
        self.assertIn("nativeConfirmDialogCompletesWithoutReplacingParentPage", compare["notices"])

    def test_regressions_explicitly_add_cases_to_both_inventories(self):
        history = baseline()
        for platform, cases in required_regressions().items():
            self.assertFalse(set(cases).intersection(history[platform]))


class PreviewArchiveTests(unittest.TestCase):
    def archive(self, *, changed=None, lost_test=False):
        pngs = {name: b"\x89PNG\r\n\x1a\n" + b"\0" * 8
                + pack(">II", 790 if name.startswith("inner") else 398, 880) + b"\0" * 8192 + name.encode()
                for name in actions.PREVIEW_SHOTS}
        receipt = {"schema": 1, "source": SOURCE, "tree": TREE, "result": "PASS",
                   "screenshots": {name: sha256(data).hexdigest() for name, data in pngs.items()}}
        tests = sorted(actions.PREVIEW_TESTS)[1 if lost_test else 0:]
        payload = BytesIO()
        with ZipFile(payload, "w") as archive:
            archive.writestr("receipt.json", json.dumps(receipt))
            for name, data in pngs.items():
                archive.writestr(name, data if name != changed else data[:-1])
            cases = "".join(f'<testcase classname="{cls}" name="{method}"/>'
                            for cls, method in (test.split("#") for test in tests))
            archive.writestr("android-1.xml", f'<testsuite tests="{len(tests)}">{cases}</testsuite>')
        return payload.getvalue()

    def test_five_screenshots_backed_by_both_exact_cases(self):
        self.assertEqual(set(actions.read_preview(self.archive(), SOURCE, TREE)), actions.PREVIEW_SHOTS)

    def test_preview_rejects_stale_source_changed_png_or_missing_test(self):
        with self.assertRaisesRegex(ValueError, "exact passing focused preview"):
            actions.read_preview(self.archive(), TREE, SOURCE)
        with self.assertRaisesRegex(ValueError, "screenshot bytes"):
            actions.read_preview(self.archive(changed="inner-dark.png"), SOURCE, TREE)
        with self.assertRaisesRegex(ValueError, "Focused preview Android tests"):
            actions.read_preview(self.archive(lost_test=True), SOURCE, TREE)


if __name__ == "__main__":
    unittest.main()
