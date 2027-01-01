from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
from struct import pack
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock, patch
from zipfile import ZipFile

import yaml

import novaos_security_companions as companions

import collect_novaos_security_shards as actions
import novaos_build102_scope as scope
import novaos_security_shard_evidence as aggregate
from novaos_security_shard_runtime import BOM_PINS, REPO, compose_seed, verify_build103_cases
from novaos_security_shards import baseline, plan, required_regressions
from novaos_security_sms_role import SMS_CASES
from novaos_release_dispatch import OWNER_ID

SOURCE = "a" * 40
TREE = "b" * 40


class WorkflowWiringTests(unittest.TestCase):
    def test_sms_role_is_kept_in_its_own_ordered_fixture(self):
        history = baseline()
        android = set(history["android"]) | SMS_CASES
        jvm = set(history["jvm"])
        shards = plan(android, jvm, history)
        tasks = [task for shard in shards for task in shard["work"] if SMS_CASES.intersection(task["cases"])]
        self.assertEqual(len(tasks), 1)
        self.assertEqual(tasks[0]["fixture"], "sms-role")
        self.assertEqual(set(tasks[0]["cases"]), SMS_CASES)
        self.assertFalse(tasks[0]["selections"])
        with self.assertRaisesRegex(ValueError, "Incomplete Android SMS role discovery"):
            plan(android - {min(SMS_CASES)}, jvm, history)

    def test_build111_state_changing_cases_are_isolated(self):
        from novaos_security_shards import FRESH, BUILD111_FRESH
        history = baseline()
        android = set(history["android"]) | SMS_CASES | BUILD111_FRESH
        jvm = set(history["jvm"])
        shards = plan(android, jvm, history, fresh=FRESH | BUILD111_FRESH)
        for case in BUILD111_FRESH:
            tasks = [task for shard in shards for task in shard["work"] if case in task["cases"]]
            self.assertEqual(len(tasks), 1)
            self.assertIsNone(tasks[0]["fixture"])
            self.assertEqual(tasks[0]["cases"], [case])
            self.assertEqual(tasks[0]["selections"], [case])
        with self.assertRaisesRegex(ValueError, "Required fixture missing"):
            plan(android - {min(BUILD111_FRESH)}, jvm, history, fresh=FRESH | BUILD111_FRESH)

    def test_build112_state_changing_cases_are_isolated(self):
        from novaos_security_shards import FRESH, BUILD112_FRESH
        history = baseline()
        android = set(history["android"]) | SMS_CASES | BUILD112_FRESH
        jvm = set(history["jvm"])
        shards = plan(android, jvm, history, fresh=FRESH | BUILD112_FRESH)
        for case in BUILD112_FRESH:
            tasks = [task for shard in shards for task in shard["work"] if case in task["cases"]]
            self.assertEqual(len(tasks), 1)
            self.assertIsNone(tasks[0]["fixture"])
            self.assertEqual(tasks[0]["cases"], [case])
            self.assertEqual(tasks[0]["selections"], [case])
        with self.assertRaisesRegex(ValueError, "Required fixture missing"):
            plan(android - {min(BUILD112_FRESH)}, jvm, history, fresh=FRESH | BUILD112_FRESH)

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
        if workflow["on"] == {"push": {"branches": [aggregate.BUILD114_BRANCH]}}:
            self.verify_build114_workflow(workflow)
            return
        if workflow["on"] == {"push": {"branches": [aggregate.BUILD113_BRANCH]}}:
            self.verify_build113_workflow(workflow)
            return
        if workflow["on"] == {"push": {"branches": [aggregate.BUILD112_BRANCH]}}:
            self.verify_build112_workflow(workflow)
            return
        if workflow["on"] == {"push": {"branches": [aggregate.BUILD111_BRANCH]}}:
            self.verify_build111_workflow(workflow)
            return
        if workflow["on"] == {"push": {"branches": [aggregate.BUILD109_BRANCH]}}:
            self.verify_build109_workflow(workflow)
            return
        self.assertEqual(workflow["on"], {"push": {"branches": [aggregate.BRANCH, aggregate.BUILD102_BRANCH, aggregate.BUILD103_BRANCH, aggregate.BUILD104_BRANCH]}})
        self.assertEqual(workflow["permissions"], {"contents": "read"})
        jobs = workflow["jobs"]
        self.assertEqual(set(jobs), {"prepare", "shard", "aggregate", *companions.JOBS})
        for job in jobs.values():
            self.assertIn("refs/heads/" + aggregate.BUILD104_BRANCH, job["if"])
            self.assertIn("refs/heads/" + aggregate.BUILD103_BRANCH, job["if"])
            self.assertIn("github.sha == vars.NOVAOS_BUILD101_SOURCE", job["if"])
            self.assertIn("github.actor_id == '16270479'", job["if"])
            self.assertEqual(job["permissions"], {"contents": "read", "actions": "read"})
        prepare = jobs["prepare"]
        self.assertIn("github.run_attempt == '1'", prepare["if"])
        self.assertIn("vars.NOVAOS_BUILD101_PREVIEW_SHA256 != ''", prepare["if"])
        self.assertNotIn("vars.NOVAOS_BUILD102_", prepare["if"])
        steps = [step.get("name") for step in prepare["steps"]]
        self.assertLess(steps.index(actions.BUILD102_SCOPE_STEP), steps.index("Build and check exact-source debug artifacts"))
        self.assertLess(steps.index(actions.BUILD103_SCOPE_STEP), steps.index("Build and check exact-source debug artifacts"))
        self.assertLess(steps.index(actions.BUILD104_SCOPE_STEP), steps.index("Build and check exact-source debug artifacts"))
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

    def verify_build109_workflow(self, workflow):
        from novaos_build109_scope import REVIEW_SHA256
        self.assertEqual(workflow["on"], {"push": {"branches": [aggregate.BUILD109_BRANCH]}})
        self.assertEqual(workflow["permissions"], {"contents": "read"})
        jobs = workflow["jobs"]
        self.assertEqual(set(jobs), {"prepare", "recipient_probe", "shard", "aggregate", *companions.JOBS})
        prefix = "NOVAOS_BUILD109_"
        for field in ("SOURCE", "TREE", "SCOPE_SHA256", "SECURITY_REVIEW_SHA256"):
            self.assertEqual(workflow["env"]["NOVAOS_BUILD109_" + field], "${{ vars." + prefix + field + " }}")
        common = (
            "!cancelled()", "github.repository == 'traynor1987/Private-gallery-'",
            "github.repository_id == '1374324372'", "github.event_name == 'push'",
            "github.actor_id == '16270479'", "github.ref == 'refs/heads/" + aggregate.BUILD109_BRANCH + "'",
            "github.sha == vars." + prefix + "SOURCE", "vars." + prefix + "TREE != ''",
            "vars." + prefix + "SCOPE_SHA256 != ''", "vars." + prefix + "SECURITY_REVIEW_SHA256 != ''",
            "vars." + prefix + "SECURITY_REVIEW_SHA256 == '" + REVIEW_SHA256 + "'",
        )
        extra = {
            "prepare": ("github.run_attempt == '1'",),
            "recipient_probe": ("needs.prepare.result == 'success'", "github.run_attempt == '1'"),
            "shard": ("(needs.prepare.result == 'success' || github.run_attempt != '1')",
                      "(needs.recipient_probe.result == 'success' || github.run_attempt != '1')"),
            "aggregate": (),
        }
        for name, job in jobs.items():
            self.assertEqual(job["permissions"], {"contents": "read", "actions": "read"})
            if name in companions.JOBS:
                self.assertEqual(job["if"], "${{ false }}")
            else:
                expected = "${{ " + " && ".join(common + extra[name]) + " }}"
                self.assertEqual(" ".join(job["if"].split()), expected)
        self.assertEqual(jobs["recipient_probe"]["needs"], "prepare")
        self.assertEqual(jobs["shard"]["needs"], ["prepare", "recipient_probe"])
        self.assertEqual(jobs["aggregate"]["needs"], ["prepare", "shard"])
        self.assertEqual(jobs["shard"]["strategy"], {"fail-fast": "false", "matrix": {"shard": [str(i) for i in range(1, 9)]}})
        for job, required in ((jobs["prepare"], actions.PREPARE_STEPS), (jobs["shard"], aggregate.MANDATORY_STEPS)):
            self.assertLessEqual(required, {step.get("name") for step in job["steps"]})
        order = [step.get("name") for step in jobs["prepare"]["steps"]]
        chain = ["Require verified focused preview", "Verify the exact Build 109 protected scope",
                 "Prepare exact admitted model and runtime inputs", "Build and check exact-source debug artifacts",
                 "Run host security gates", "Discover exact APK tests and verify ARM64 runtime",
                 "Verify and plan shared security inputs", "Verify retained exact Build 109 case and fixture inventory",
                 "Retain shared security inputs"]
        self.assertEqual(sorted(chain, key=order.index), chain)
        probe = [step.get("name") for step in jobs["recipient_probe"]["steps"]]
        self.assertLess(probe.index("Verify shared security inputs"), probe.index("Run focused recipient diagnostic"))
        self.assertLess(probe.index("Verify focused recipient execution"), probe.index("Retain recipient diagnostic proof"))
        for name in extra:
            checkout = jobs[name]["steps"][0]
            self.assertEqual(checkout["with"]["persist-credentials"], "false")
            self.assertEqual(checkout["with"]["fetch-depth"], "0")
        self.assertEqual(jobs["aggregate"]["steps"][1]["run"], "python3 -B scripts/collect_novaos_security_shards.py aggregate")

    def verify_build111_workflow(self, workflow):
        from novaos_build111_scope import REVIEW_SHA256
        self.assertEqual(workflow["on"], {"push": {"branches": [aggregate.BUILD111_BRANCH]}})
        self.assertEqual(workflow["permissions"], {"contents": "read"})
        jobs = workflow["jobs"]
        self.assertEqual(set(jobs), {"prepare", "recipient_probe", "shard", "aggregate", *companions.JOBS})
        prefix = "NOVAOS_BUILD111_"
        for field in ("SOURCE", "TREE", "SCOPE_SHA256", "SECURITY_REVIEW_SHA256"):
            self.assertEqual(workflow["env"]["NOVAOS_BUILD111_" + field], "${{ vars." + prefix + field + " }}")
        common = (
            "!cancelled()", "github.repository == 'traynor1987/Private-gallery-'",
            "github.repository_id == '1374324372'", "github.event_name == 'push'",
            "github.actor_id == '16270479'", "github.ref == 'refs/heads/" + aggregate.BUILD111_BRANCH + "'",
            "github.sha == vars." + prefix + "SOURCE", "vars." + prefix + "TREE != ''",
            "vars." + prefix + "SCOPE_SHA256 != ''", "vars." + prefix + "SECURITY_REVIEW_SHA256 != ''",
            "vars." + prefix + "SECURITY_REVIEW_SHA256 == '" + REVIEW_SHA256 + "'",
        )
        extra = {
            "prepare": ("github.run_attempt == '1'",),
            "recipient_probe": ("needs.prepare.result == 'success'", "github.run_attempt == '1'"),
            "shard": ("(needs.prepare.result == 'success' || github.run_attempt != '1')",
                      "(needs.recipient_probe.result == 'success' || github.run_attempt != '1')"),
            "aggregate": (),
        }
        for name, job in jobs.items():
            self.assertEqual(job["permissions"], {"contents": "read", "actions": "read"})
            if name in companions.JOBS:
                self.assertEqual(job["if"], "${{ false }}")
            else:
                expected = "${{ " + " && ".join(common + extra[name]) + " }}"
                self.assertEqual(" ".join(job["if"].split()), expected)
        self.assertEqual(jobs["recipient_probe"]["needs"], "prepare")
        self.assertEqual(jobs["shard"]["needs"], ["prepare", "recipient_probe"])
        self.assertEqual(jobs["aggregate"]["needs"], ["prepare", "shard"])
        self.assertEqual(jobs["shard"]["strategy"], {"fail-fast": "false", "matrix": {"shard": [str(i) for i in range(1, 9)]}})
        for job, required in ((jobs["prepare"], actions.PREPARE_STEPS), (jobs["shard"], aggregate.MANDATORY_STEPS)):
            self.assertLessEqual(required, {step.get("name") for step in job["steps"]})
        order = [step.get("name") for step in jobs["prepare"]["steps"]]
        chain = ["Require verified focused preview", "Verify the exact Build 111 protected scope",
                 "Prepare exact admitted model and runtime inputs", "Build and check exact-source debug artifacts",
                 "Run host security gates", "Discover exact APK tests and verify ARM64 runtime",
                 "Verify and plan shared security inputs", "Verify retained exact Build 111 case and fixture inventory",
                 "Retain shared security inputs"]
        self.assertEqual(sorted(chain, key=order.index), chain)
        probe = [step.get("name") for step in jobs["recipient_probe"]["steps"]]
        self.assertLess(probe.index("Verify shared security inputs"), probe.index("Run focused recipient diagnostic"))
        self.assertLess(probe.index("Verify focused recipient execution"), probe.index("Retain recipient diagnostic proof"))
        for name in extra:
            checkout = jobs[name]["steps"][0]
            self.assertEqual(checkout["with"]["persist-credentials"], "false")
            self.assertEqual(checkout["with"]["fetch-depth"], "0")
        self.assertEqual(jobs["aggregate"]["steps"][1]["run"], "python3 -B scripts/collect_novaos_security_shards.py aggregate")

    def verify_build112_workflow(self, workflow):
        from novaos_build112_scope import REVIEW_SHA256
        self.assertEqual(workflow["on"], {"push": {"branches": [aggregate.BUILD112_BRANCH]}})
        self.assertEqual(workflow["permissions"], {"contents": "read"})
        jobs = workflow["jobs"]
        self.assertEqual(set(jobs), {"prepare", "recipient_probe", "shard", "aggregate", *companions.JOBS})
        prefix = "NOVAOS_BUILD112_"
        for field in ("SOURCE", "TREE", "SCOPE_SHA256", "SECURITY_REVIEW_SHA256"):
            self.assertEqual(workflow["env"]["NOVAOS_BUILD112_" + field], "${{ vars." + prefix + field + " }}")
        common = (
            "!cancelled()", "github.repository == 'traynor1987/Private-gallery-'",
            "github.repository_id == '1374324372'", "github.event_name == 'push'",
            "github.actor_id == '16270479'", "github.ref == 'refs/heads/" + aggregate.BUILD112_BRANCH + "'",
            "github.sha == vars." + prefix + "SOURCE", "vars." + prefix + "TREE != ''",
            "vars." + prefix + "SCOPE_SHA256 != ''", "vars." + prefix + "SECURITY_REVIEW_SHA256 != ''",
            "vars." + prefix + "SECURITY_REVIEW_SHA256 == '" + REVIEW_SHA256 + "'",
        )
        extra = {
            "prepare": ("github.run_attempt == '1'",),
            "recipient_probe": ("needs.prepare.result == 'success'", "github.run_attempt == '1'"),
            "shard": ("(needs.prepare.result == 'success' || github.run_attempt != '1')",
                      "(needs.recipient_probe.result == 'success' || github.run_attempt != '1')"),
            "aggregate": (),
        }
        for name, job in jobs.items():
            self.assertEqual(job["permissions"], {"contents": "read", "actions": "read"})
            if name in companions.JOBS:
                self.assertEqual(job["if"], "${{ false }}")
            else:
                expected = "${{ " + " && ".join(common + extra[name]) + " }}"
                self.assertEqual(" ".join(job["if"].split()), expected)
        self.assertEqual(jobs["recipient_probe"]["needs"], "prepare")
        self.assertEqual(jobs["shard"]["needs"], ["prepare", "recipient_probe"])
        self.assertEqual(jobs["aggregate"]["needs"], ["prepare", "shard"])
        self.assertEqual(jobs["shard"]["strategy"], {"fail-fast": "false", "matrix": {"shard": [str(i) for i in range(1, 9)]}})
        for job, required in ((jobs["prepare"], actions.PREPARE_STEPS), (jobs["shard"], aggregate.MANDATORY_STEPS)):
            self.assertLessEqual(required, {step.get("name") for step in job["steps"]})
        order = [step.get("name") for step in jobs["prepare"]["steps"]]
        chain = ["Require verified focused preview", "Verify the exact Build 112 protected scope",
                 "Prepare exact admitted model and runtime inputs", "Build and check exact-source debug artifacts",
                 "Run host security gates", "Discover exact APK tests and verify ARM64 runtime",
                 "Verify and plan shared security inputs", "Verify retained exact Build 112 case and fixture inventory",
                 "Retain shared security inputs"]
        self.assertEqual(sorted(chain, key=order.index), chain)
        probe = [step.get("name") for step in jobs["recipient_probe"]["steps"]]
        self.assertLess(probe.index("Verify shared security inputs"), probe.index("Run focused recipient diagnostic"))
        self.assertLess(probe.index("Verify focused recipient execution"), probe.index("Retain recipient diagnostic proof"))
        for name in extra:
            checkout = jobs[name]["steps"][0]
            self.assertEqual(checkout["with"]["persist-credentials"], "false")
            self.assertEqual(checkout["with"]["fetch-depth"], "0")
        self.assertEqual(jobs["aggregate"]["steps"][1]["run"], "python3 -B scripts/collect_novaos_security_shards.py aggregate")

    def verify_build114_workflow(self, workflow):
        from novaos_build114_scope import REVIEW_SHA256
        self.assertEqual(workflow["on"], {"push": {"branches": [aggregate.BUILD114_BRANCH]}})
        self.assertEqual(workflow["permissions"], {"contents": "read"})
        jobs = workflow["jobs"]
        self.assertEqual(set(jobs), {"prepare", "recipient_probe", "shard", "aggregate", *companions.JOBS})
        prefix = "NOVAOS_BUILD114_"
        for field in ("SOURCE", "TREE", "SCOPE_SHA256", "SECURITY_REVIEW_SHA256"):
            self.assertEqual(workflow["env"]["NOVAOS_BUILD114_" + field], "${{ vars." + prefix + field + " }}")
        common = (
            "!cancelled()", "github.repository == 'traynor1987/Private-gallery-'",
            "github.repository_id == '1374324372'", "github.event_name == 'push'",
            "github.actor_id == '16270479'", "github.ref == 'refs/heads/" + aggregate.BUILD114_BRANCH + "'",
            "github.sha == vars." + prefix + "SOURCE", "vars." + prefix + "TREE != ''",
            "vars." + prefix + "SCOPE_SHA256 != ''", "vars." + prefix + "SECURITY_REVIEW_SHA256 != ''",
            "vars." + prefix + "SECURITY_REVIEW_SHA256 == '" + REVIEW_SHA256 + "'",
        )
        extra = {
            "prepare": ("github.run_attempt == '1'",),
            "recipient_probe": ("needs.prepare.result == 'success'", "github.run_attempt == '1'"),
            "shard": ("(needs.prepare.result == 'success' || github.run_attempt != '1')",
                      "(needs.recipient_probe.result == 'success' || github.run_attempt != '1')"),
            "aggregate": (),
        }
        for name, job in jobs.items():
            self.assertEqual(job["permissions"], {"contents": "read", "actions": "read"})
            if name in companions.JOBS:
                self.assertEqual(job["if"], "${{ false }}")
            else:
                expected = "${{ " + " && ".join(common + extra[name]) + " }}"
                self.assertEqual(" ".join(job["if"].split()), expected)
        self.assertEqual(jobs["recipient_probe"]["needs"], "prepare")
        self.assertEqual(jobs["shard"]["needs"], ["prepare", "recipient_probe"])
        self.assertEqual(jobs["aggregate"]["needs"], ["prepare", "shard"])
        self.assertEqual(jobs["shard"]["strategy"], {"fail-fast": "false", "matrix": {"shard": [str(i) for i in range(1, 9)]}})
        for job, required in ((jobs["prepare"], actions.PREPARE_STEPS), (jobs["shard"], aggregate.MANDATORY_STEPS)):
            self.assertLessEqual(required, {step.get("name") for step in job["steps"]})
        order = [step.get("name") for step in jobs["prepare"]["steps"]]
        chain = ["Require verified focused preview", "Verify the exact Build 114 protected scope",
                 "Prepare exact admitted model and runtime inputs", "Build and check exact-source debug artifacts",
                 "Run host security gates", "Discover exact APK tests and verify ARM64 runtime",
                 "Verify and plan shared security inputs", "Verify retained exact Build 114 case and fixture inventory",
                 "Retain shared security inputs"]
        self.assertEqual(sorted(chain, key=order.index), chain)
        probe = [step.get("name") for step in jobs["recipient_probe"]["steps"]]
        self.assertLess(probe.index("Verify shared security inputs"), probe.index("Run focused recipient diagnostic"))
        self.assertLess(probe.index("Verify focused recipient execution"), probe.index("Retain recipient diagnostic proof"))
        for name in extra:
            checkout = jobs[name]["steps"][0]
            self.assertEqual(checkout["with"]["persist-credentials"], "false")
            self.assertEqual(checkout["with"]["fetch-depth"], "0")
        self.assertEqual(jobs["aggregate"]["steps"][1]["run"], "python3 -B scripts/collect_novaos_security_shards.py aggregate")

    def verify_build113_workflow(self, workflow):
        from novaos_build113_scope import REVIEW_SHA256
        self.assertEqual(workflow["on"], {"push": {"branches": [aggregate.BUILD113_BRANCH]}})
        self.assertEqual(workflow["permissions"], {"contents": "read"})
        jobs = workflow["jobs"]
        self.assertEqual(set(jobs), {"prepare", "recipient_probe", "shard", "aggregate", *companions.JOBS})
        prefix = "NOVAOS_BUILD113_"
        for field in ("SOURCE", "TREE", "SCOPE_SHA256", "SECURITY_REVIEW_SHA256"):
            self.assertEqual(workflow["env"]["NOVAOS_BUILD113_" + field], "${{ vars." + prefix + field + " }}")
        common = (
            "!cancelled()", "github.repository == 'traynor1987/Private-gallery-'",
            "github.repository_id == '1374324372'", "github.event_name == 'push'",
            "github.actor_id == '16270479'", "github.ref == 'refs/heads/" + aggregate.BUILD113_BRANCH + "'",
            "github.sha == vars." + prefix + "SOURCE", "vars." + prefix + "TREE != ''",
            "vars." + prefix + "SCOPE_SHA256 != ''", "vars." + prefix + "SECURITY_REVIEW_SHA256 != ''",
            "vars." + prefix + "SECURITY_REVIEW_SHA256 == '" + REVIEW_SHA256 + "'",
        )
        extra = {
            "prepare": ("github.run_attempt == '1'",),
            "recipient_probe": ("needs.prepare.result == 'success'", "github.run_attempt == '1'"),
            "shard": ("(needs.prepare.result == 'success' || github.run_attempt != '1')",
                      "(needs.recipient_probe.result == 'success' || github.run_attempt != '1')"),
            "aggregate": (),
        }
        for name, job in jobs.items():
            self.assertEqual(job["permissions"], {"contents": "read", "actions": "read"})
            if name in companions.JOBS:
                self.assertEqual(job["if"], "${{ false }}")
            else:
                expected = "${{ " + " && ".join(common + extra[name]) + " }}"
                self.assertEqual(" ".join(job["if"].split()), expected)
        self.assertEqual(jobs["recipient_probe"]["needs"], "prepare")
        self.assertEqual(jobs["shard"]["needs"], ["prepare", "recipient_probe"])
        self.assertEqual(jobs["aggregate"]["needs"], ["prepare", "shard"])
        self.assertEqual(jobs["shard"]["strategy"], {"fail-fast": "false", "matrix": {"shard": [str(i) for i in range(1, 9)]}})
        for job, required in ((jobs["prepare"], actions.PREPARE_STEPS), (jobs["shard"], aggregate.MANDATORY_STEPS)):
            self.assertLessEqual(required, {step.get("name") for step in job["steps"]})
        order = [step.get("name") for step in jobs["prepare"]["steps"]]
        chain = ["Require verified focused preview", "Verify the exact Build 113 protected scope",
                 "Prepare exact admitted model and runtime inputs", "Build and check exact-source debug artifacts",
                 "Run host security gates", "Discover exact APK tests and verify ARM64 runtime",
                 "Verify and plan shared security inputs", "Verify retained exact Build 113 case and fixture inventory",
                 "Retain shared security inputs"]
        self.assertEqual(sorted(chain, key=order.index), chain)
        probe = [step.get("name") for step in jobs["recipient_probe"]["steps"]]
        self.assertLess(probe.index("Verify shared security inputs"), probe.index("Run focused recipient diagnostic"))
        self.assertLess(probe.index("Verify focused recipient execution"), probe.index("Retain recipient diagnostic proof"))
        for name in extra:
            checkout = jobs[name]["steps"][0]
            self.assertEqual(checkout["with"]["persist-credentials"], "false")
            self.assertEqual(checkout["with"]["fetch-depth"], "0")
        self.assertEqual(jobs["aggregate"]["steps"][1]["run"], "python3 -B scripts/collect_novaos_security_shards.py aggregate")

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
        branch102 = "refs/heads/" + aggregate.BUILD102_BRANCH
        pins = {"GITHUB_REF": branch102, "GITHUB_WORKFLOW_REF": f"{repo}/{aggregate.WORKFLOW_PATH}@{branch102}"}
        self.assertNotEqual(0, guard("shard", **pins))
        self.assertEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="16270479"))
        self.assertNotEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="1"))

        branch103 = "refs/heads/" + aggregate.BUILD103_BRANCH
        pins = {"GITHUB_REF": branch103, "GITHUB_WORKFLOW_REF": f"{repo}/{aggregate.WORKFLOW_PATH}@{branch103}"}
        self.assertEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="16270479"))
        self.assertNotEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="1"))
        self.assertNotEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="16270479", GITHUB_SHA=SOURCE))

        branch104 = "refs/heads/" + aggregate.BUILD104_BRANCH
        pins = {"GITHUB_REF": branch104, "GITHUB_WORKFLOW_REF": f"{repo}/{aggregate.WORKFLOW_PATH}@{branch104}"}
        self.assertEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="16270479"))
        self.assertNotEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="1"))
        self.assertNotEqual(0, guard("prepare", **pins, GITHUB_ACTOR_ID="16270479", GITHUB_JOB="prepare"))
        self.assertNotEqual(0, guard("shard", **pins, GITHUB_ACTOR_ID="16270479", GITHUB_SHA=SOURCE))

    def test_104_rejects_same_count_replacement_or_recycled_regression(self):
        ledgers = [required_regressions(REPO / f"docs/novaos2/review/build{n}-security-regressions.json")
                   for n in (101, 102, 103, 104)]
        earlier = {platform: sorted(set().union(*(doc[platform] for doc in ledgers[:-1])))
                   for platform in ("android", "jvm")}
        additions = ledgers[-1]
        verify_build103_cases(earlier, additions)
        for platform, minimum in (("android", 8), ("jvm", 11)):
            self.assertGreaterEqual(len(additions[platform]), minimum)
            with self.assertRaisesRegex(ValueError, "Changed Build 103"):
                verify_build103_cases({**earlier, platform: earlier[platform][1:] + ["OtherTest#replacement"]}, additions)
            with self.assertRaisesRegex(ValueError, "must add new coverage"):
                verify_build103_cases(earlier, {**additions, platform: [earlier[platform][0]]})

    def test_103_includes_full_102_plan_and_wave_b_corrections(self):
        # Build 102 run 48877413964, shared artifact 16570393814, plus five Android and one JVM cases.
        history = baseline()
        expected = {
            "android": (1357, "a4f6f90daf40824298a2a77e6d618e7fd93049bb3e7a62afc335b33a0728d37e"),
            "jvm": (836, "519bb6dd963056094e47cb850bface6963a30d57d9eb0f6581e9873b05f8fcbf"),
        }
        for platform, (count, digest) in expected.items():
            cases = set(history[platform])
            for build in (101, 102, 103):
                cases.update(required_regressions(REPO / f"docs/novaos2/review/build{build}-security-regressions.json")[platform])
            self.assertEqual(len(cases), count)
            self.assertEqual(sha256(("\n".join(sorted(cases)) + "\n").encode()).hexdigest(), digest)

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

    def test_build102_companion_requires_each_wave_b_test_alongside_wave_a(self):
        wave_classes = companions.WAVE_CLASSES | companions.WAVE_B_CLASSES
        classes = {name: {f"{name}#requiredCase"} for name in wave_classes}
        receipt = dict(source=SOURCE, tree=TREE, build_fingerprint="synthetic-fingerprint",
                       app_sha256="1" * 64, instrumentation_sha256="2" * 64)

        def transcript(cases):
            rows = []
            for identity in sorted(cases):
                name, method = identity.split("#")
                for status in (1, 0):
                    rows.extend([f"INSTRUMENTATION_STATUS: class={name}", f"INSTRUMENTATION_STATUS: test={method}",
                                 f"INSTRUMENTATION_STATUS_CODE: {status}"])
            count = len(cases)
            return "\n".join([*rows, f"OK ({count} {'test' if count == 1 else 'tests'})", "INSTRUMENTATION_CODE: -1", ""])

        with TemporaryDirectory() as directory, patch.object(companions, "verify_wave_a") as visual:
            root = Path(directory)
            focused = root / companions.REPORTS["focused_companion"]
            focused.mkdir(parents=True)
            (focused / "source.txt").write_text(f"{SOURCE}\n{TREE}\n")
            for index, name in enumerate(companions.DEVICES, 5554):
                group = focused / name
                group.mkdir()
                (group / "emulator.txt").write_text(f"emulator-{index}\nbuild101-focus-{name}\n")
                (group / "sdk.txt").write_text("37\n")
                (group / "android-release.txt").write_text("17\n")
                (group / "build-fingerprint.txt").write_text(receipt["build_fingerprint"] + "\n")
                (group / "debug-inputs.sha256").write_text(f"{'1' * 64}  {companions.APP}\n{'2' * 64}  {companions.TEST}\n")
                (group / "installed-apks.txt").write_text(f"{'1' * 64}\n{'2' * 64}\n")
                cases = set().union(*classes.values()) if name == "wave-a" else companions.FOCUSED_TESTS[name]
                (group / "instrumentation.txt").write_text(transcript(cases))
            self.assertEqual(companions.focused_companion(root, receipt, classes, build=102)["wave-a"], len(wave_classes))
            visual.assert_called_once_with(focused / "wave-a", wave_classes, build=102)
            with self.assertRaisesRegex(ValueError, "Unexpected Android case"):
                companions.focused_companion(root, receipt, classes, build=101)
            wave = focused / "wave-a" / "instrumentation.txt"
            wave.write_text(transcript(set().union(*(classes[name] for name in companions.WAVE_CLASSES))))
            self.assertEqual(companions.focused_companion(root, receipt, classes)["wave-a"], len(companions.WAVE_CLASSES))
            with self.assertRaisesRegex(ValueError, "Incomplete or substituted Android feature report"):
                companions.focused_companion(root, receipt, classes, build=102)


class PreviewArchiveTests(unittest.TestCase):
    def archive(self, *, changed=None, lost_test=False, build=101, lost_functional=False, changed_report=False):
        shots = actions.BUILD102_PREVIEW_SHOTS if build == 102 else actions.PREVIEW_SHOTS
        tests = actions.BUILD102_PREVIEW_TESTS if build == 102 else actions.PREVIEW_TESTS
        functional_tests = actions.BUILD102_FUNCTIONAL_TESTS
        if build == 103:
            shots, tests = actions.BUILD103_PREVIEW_SHOTS, actions.preview103.SNAPSHOT_TESTS
            functional_tests = actions.preview103.FUNCTIONAL_TESTS
        if build == 104:
            shots, tests = actions.BUILD104_PREVIEW_SHOTS, actions.preview104.SNAPSHOT_TESTS
            functional_tests = actions.preview104.FUNCTIONAL_TESTS
        def viewport(name):
            if build == 104 and name.startswith(("grid-392-", "collections-392-")):
                return 392, 840
            if build == 104 and name.startswith(("grid-840-", "collections-840-")):
                return 840, 900
            if name.startswith(("inner", "grid-inner", "widget-inner-")) or name in ("desktop-mode.png", "widget-unfolded.png"):
                return 790, 880
            return 398, 880
        pngs = {name: b"\x89PNG\r\n\x1a\n" + b"\0" * 8
                + pack(">II", *viewport(name)) + b"\0" * 8192 + name.encode() for name in shots}
        receipt = {"schema": 1, "source": SOURCE, "tree": TREE, "result": "PASS",
                   "screenshots": {name: sha256(data).hexdigest() for name, data in pngs.items()}}
        def report(selected):
            cases = "".join(f'<testcase classname="{cls}" name="{method}"/>'
                            for cls, method in (test.split("#") for test in selected))
            return f'<testsuite tests="{len(selected)}">{cases}</testsuite>'.encode()

        reports = {"android-1.xml": report(sorted(tests)[1 if lost_test else 0:])}
        functional = "functional-tests/TEST-test.xml"
        if build in (102, 103, 104):
            reports[functional] = report(sorted(functional_tests)[1 if lost_functional else 0:])
            receipt.update(purpose="fictional Android preview", debug_apk_sha256="c" * 64, test_apk_sha256="d" * 64,
                           functional_tests=sorted(functional_tests), snapshot_tests=sorted(tests),
                           android_reports={name: sha256(xml).hexdigest() for name, xml in reports.items()})
        payload = BytesIO()
        with ZipFile(payload, "w") as archive:
            archive.writestr("receipt.json", json.dumps(receipt))
            for name, data in pngs.items():
                archive.writestr(name, data if name != changed else data[:-1])
            if build in (102, 103, 104):
                archive.writestr("debug-inputs.sha256", f"{'c' * 64}  app/build/outputs/apk/debug/app-debug.apk\n"
                                 f"{'d' * 64}  app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk\n")
            for name, xml in reports.items():
                archive.writestr(name, xml + b" " if changed_report and name == functional else xml)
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

    def test_build102_requires_all_exact_build102_preview_results(self):
        actual = set(actions.read_preview(self.archive(build=102), SOURCE, TREE, build=102))
        self.assertEqual(actual, actions.BUILD102_PREVIEW_SHOTS)
        with self.assertRaisesRegex(ValueError, "exact passing focused preview"):
            actions.read_preview(self.archive(), SOURCE, TREE, build=102)
        with self.assertRaisesRegex(ValueError, "Focused preview Android tests"):
            actions.read_preview(self.archive(build=102, lost_test=True), SOURCE, TREE, build=102)

        with self.assertRaisesRegex(ValueError, "Focused preview Android tests"):
            actions.read_preview(self.archive(build=102, lost_functional=True), SOURCE, TREE, build=102)
        with self.assertRaisesRegex(ValueError, "Android report hashes differ"):
            actions.read_preview(self.archive(build=102, changed_report=True), SOURCE, TREE, build=102)

    def test_build103_requires_corrective_interactions_and_complete_reports(self):
        self.assertEqual(set(actions.read_preview(self.archive(build=103), SOURCE, TREE, build=103)),
                         actions.BUILD103_PREVIEW_SHOTS)
        with self.assertRaisesRegex(ValueError, "exact passing focused preview"):
            actions.read_preview(self.archive(build=102), SOURCE, TREE, build=103)
        for kwargs in (dict(changed="grid-inner-top-row.png"), dict(lost_functional=True),
                       dict(lost_test=True), dict(changed_report=True)):
            with self.subTest(kwargs=kwargs), self.assertRaises(ValueError):
                actions.read_preview(self.archive(build=103, **kwargs), SOURCE, TREE, build=103)

    def test_build104_requires_exact_reports_captures_source_and_workflow(self):
        self.assertEqual(set(actions.read_preview(self.archive(build=104), SOURCE, TREE, build=104)),
                         actions.BUILD104_PREVIEW_SHOTS)
        with self.assertRaisesRegex(ValueError, "exact passing focused preview"):
            actions.read_preview(self.archive(build=103), SOURCE, TREE, build=104)
        for kwargs in (dict(changed="widget-inner-live.png"), dict(changed="appearance-premium.png"),
                       dict(lost_functional=True), dict(lost_test=True), dict(changed_report=True)):
            with self.subTest(kwargs=kwargs), self.assertRaises(ValueError):
                actions.read_preview(self.archive(build=104, **kwargs), SOURCE, TREE, build=104)
        api = Mock()
        api.get.return_value = {"total_count": 0, "workflow_runs": []}
        with self.assertRaisesRegex(ValueError, "one authoritative exact-source focused run"):
            actions.preview(api, SOURCE, TREE, build=104)
        api.get.assert_called_once_with("actions/workflows/novaos-build104-preview.yml/runs", per_page=100, page=1,
                                        branch="review/novaos-build104-preview", head_sha=SOURCE, event="push")

    def test_build103_uses_only_exact_preview_source(self):
        api = Mock()
        api.get.return_value = {"total_count": 0, "workflow_runs": []}
        with self.assertRaisesRegex(ValueError, "one authoritative exact-source focused run"):
            actions.preview(api, SOURCE, TREE, build=103)
        api.get.assert_called_once_with("actions/workflows/novaos-build103-preview.yml/runs", per_page=100, page=1,
                                        branch="review/novaos-build103-preview", head_sha=SOURCE, event="push")

    def test_build102_automatically_requires_one_exact_focused_run(self):
        api = Mock()
        api.get.return_value = {"total_count": 2, "workflow_runs": [{"id": 102}, {"id": 103}]}
        with self.assertRaisesRegex(ValueError, "one authoritative exact-source focused run"):
            actions.preview(api, SOURCE, TREE, build=102)
        api.get.assert_called_once_with("actions/workflows/novaos-build102-preview.yml/runs", per_page=100, page=1,
                                        branch="review/novaos-build102-preview", head_sha=SOURCE, event="push")


class ReviewedScopeTests(unittest.TestCase):
    def test_build102_binds_the_committed_scope_to_the_hosted_owner_push(self):
        owner = {"id": OWNER_ID, "login": "traynor1987", "type": "User"}
        repository = {"id": 1374324372, "full_name": "traynor1987/Private-gallery-"}
        event = {"sender": owner, "repository": repository, "after": SOURCE,
                 "ref": "refs/heads/review/novaos-build102-security"}
        run = {"actor": owner, "triggering_actor": owner}
        api = Mock()
        api.get.return_value = {"sha": SOURCE, "tree": {"sha": TREE}}
        with patch.object(scope, "scope_record", return_value=({}, "c" * 64)):
            actual = scope.authenticate_scope(api, REPO, run, SOURCE, TREE, event)
            self.assertEqual(actual, {"sha256": "c" * 64, "source": SOURCE, "tree": TREE})
            api.get.assert_called_once_with(f"git/commits/{SOURCE}")
            with self.assertRaisesRegex(ValueError, "authenticated owner push"):
                scope.authenticate_scope(api, REPO, run, SOURCE, TREE, {**event, "after": TREE})
            api.get.return_value = {"sha": SOURCE, "tree": {"sha": SOURCE}}
            with self.assertRaisesRegex(ValueError, "source tree differs"):
                scope.authenticate_scope(api, REPO, run, SOURCE, TREE, event)


if __name__ == "__main__":
    unittest.main()



