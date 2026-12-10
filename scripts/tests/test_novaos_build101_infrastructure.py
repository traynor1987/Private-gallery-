import copy
from hashlib import sha256
from io import BytesIO
import json
import unittest
from zipfile import ZipFile

from novaos_release_dispatch import (
    OWNER_ID, OWNER_LOGIN, PRODUCTION, REHEARSAL, REPO_ID, REPOSITORY, WORKFLOW,
    marker_intent, verify_intent, verify_owner_push,
)
from novaos_security_shards import NATIVE_FRESH, baseline, plan
import novaos_security_shard_evidence as aggregate

SOURCE = "a" * 40
TREE = "b" * 40
DIGEST = "c" * 64


class SecurityPlanTests(unittest.TestCase):
    def setUp(self):
        self.history = baseline()
        self.android = set(self.history["android"])
        self.jvm = set(self.history["jvm"])

    def test_full_inventory_and_new_cases(self):
        extra = "uk.co.traynor.privategallery.launcher.Build101Test#newRegression"
        self.android.add(extra)
        shards = plan(self.android, self.jvm, self.history)
        cases = [test for shard in shards for task in shard["work"] for test in task["cases"]]
        self.assertEqual(set(cases), self.android)
        self.assertEqual(len(cases), 1326)
        self.assertEqual(len(self.jvm), 799)
        self.assertEqual(shards, plan(self.android, self.jvm, self.history))
        native = [task for shard in shards for task in shard["work"] if task["fixture"] == "native-routes"]
        self.assertEqual(len(native), 1)
        self.assertEqual(set(native[0]["selections"]), NATIVE_FRESH)

    def test_android_omission(self):
        self.android.remove(min(self.android))
        with self.assertRaisesRegex(ValueError, "Missing Build 100 android coverage"):
            plan(self.android, self.jvm, self.history)

    def test_jvm_omission(self):
        self.jvm.remove(min(self.jvm))
        with self.assertRaisesRegex(ValueError, "Missing Build 100 jvm coverage"):
            plan(self.android, self.jvm, self.history)


class AggregateTests(unittest.TestCase):
    def setUp(self):
        history = baseline()
        self.plan = {"schema": 1, "source": SOURCE, "tree": TREE, "run_id": 100,
                     "jvm_cases": sorted(history["jvm"]),
                     "shards": plan(set(history["android"]), set(history["jvm"]), history),
                     **dict.fromkeys(aggregate.BINDINGS[3:], DIGEST)}
        self.plan_bytes = json.dumps(self.plan).encode()
        repository = {"id": REPO_ID, "full_name": REPOSITORY}
        self.run = {"run_attempt": 2, "id": 100, "head_sha": SOURCE, "head_branch": "review/test",
                    "path": aggregate.WORKFLOW_PATH, "event": "push", "workflow_id": 101,
                    "repository": repository, "head_repository": repository}
        self.jobs = {1: {"total_count": 8, "jobs": []}, 2: {"total_count": 1, "jobs": []}}
        self.files = {}
        self.catalog = {"total_count": 8, "artifacts": []}
        self.receipts = {}
        for shard in self.plan["shards"]:
            number = shard["shard"]
            name = aggregate.job_name(number)
            attempt = 2 if number == 3 else 1
            good_job = {"name": name, "id": 200 + number, "run_id": 100,
                        "run_attempt": attempt, "status": "completed", "conclusion": "success",
                        "head_sha": SOURCE, "head_branch": "review/test",
                        "started_at": f"2026-12-10T12:0{attempt}:00Z",
                        "completed_at": f"2026-12-10T12:0{attempt}:30Z",
                        "steps": [{"name": name, "status": "completed", "conclusion": "success"}
                                  for name in aggregate.MANDATORY_STEPS]}
            self.jobs[attempt]["jobs"].append(good_job)
            if attempt == 2:
                self.jobs[1]["jobs"].append({**good_job, "id": 299, "run_attempt": 1, "conclusion": "failure",
                                             "started_at": "2026-12-10T12:01:00Z",
                                             "completed_at": "2026-12-10T12:01:30Z"})
            self.receipts[number] = {**{key: self.plan[key] for key in aggregate.BINDINGS},
                                     "plan_sha256": sha256(self.plan_bytes).hexdigest(), "schema": 1, "decision": "PASS",
                                     "shard": number, "attempt": attempt,
                                     "android_cases": [case for task in shard["work"] for case in task["cases"]],
                                     "files": {"results.txt": sha256(b"fixture evidence").hexdigest()}}
            item = {"id": 300 + number, "name": aggregate.artifact_name(number, attempt), "expired": False}
            self.catalog["artifacts"].append(item)
            self.archive(number)

    def archive(self, number, evidence=b"fixture evidence"):
        item = self.catalog["artifacts"][number - 1]
        result = BytesIO()
        with ZipFile(result, "w") as out:
            out.writestr("receipt.json", json.dumps(self.receipts[number]))
            out.writestr("results.txt", evidence)
        value = result.getvalue()
        item.update(size_in_bytes=len(value), digest="sha256:" + sha256(value).hexdigest())
        self.files[item["id"]] = value

    def verify(self):
        return aggregate.verify(self.plan_bytes, self.plan, self.run, 101, "review/test",
                                self.jobs, self.catalog, self.files.__getitem__)

    def test_exact_union_with_success_retained_across_attempts(self):
        result = self.verify()
        self.assertEqual(sum(item["android_cases"] for item in result["shards"]), 1325)
        self.assertEqual(result["jvm_cases"], 799)
        self.assertEqual([item["attempt"] for item in result["shards"]], [1, 1, 2, 1, 1, 1, 1, 1])

    def test_stale_shard_archive(self):
        self.catalog["artifacts"][2]["name"] = aggregate.artifact_name(3, 1)
        with self.assertRaisesRegex(ValueError, "Missing or duplicated shard artifact"):
            self.verify()

    def test_mismatched_signed_inputs(self):
        self.receipts[3]["instrumentation_sha256"] = "0" * 64
        self.archive(3)
        with self.assertRaisesRegex(ValueError, "Stale or mismatched shard evidence"):
            self.verify()

    def test_missing_case(self):
        self.receipts[3]["android_cases"].pop()
        self.archive(3)
        with self.assertRaisesRegex(ValueError, "missing="):
            self.verify()

    def test_failed_retry_cannot_fall_back(self):
        self.jobs[2]["jobs"][0]["conclusion"] = "failure"
        with self.assertRaisesRegex(ValueError, "did not pass all required steps"):
            self.verify()

    def test_expired_artifact(self):
        self.catalog["artifacts"][2]["expired"] = True
        with self.assertRaisesRegex(ValueError, "Expired"):
            self.verify()

    def test_missing_step(self):
        self.jobs[2]["jobs"][0]["steps"].pop()
        with self.assertRaisesRegex(ValueError, "required steps"):
            self.verify()

    def test_tampered_evidence_record(self):
        self.archive(3, b"altered")
        with self.assertRaisesRegex(ValueError, "Unexpected shard evidence bytes"):
            self.verify()

    def test_wrong_expected_source_tree(self):
        self.plan["tree"] = "0" * 40
        with self.assertRaisesRegex(ValueError, "Plan differs"):
            self.verify()


class OwnerPushTests(unittest.TestCase):
    def setUp(self):
        self.ref = "refs/heads/release-controls/novaos-build101"
        self.branch = self.ref.removeprefix("refs/heads/")
        owner = {"type": "User", "login": OWNER_LOGIN, "id": OWNER_ID}
        repository = {"full_name": REPOSITORY, "id": REPO_ID}
        self.intent = {"schema": 1, "stage": REHEARSAL, "release_version": "2.1.1", "version_code": 101,
                       "previous_version_code": 100, "pull_request": 122, "pull_request_id": 109,
                       "source": SOURCE, "tree": TREE, "controls": SOURCE, "controls_tree": TREE,
                       "security_evidence_sha256": DIGEST, "technical_audit_sha256": DIGEST}
        self.head = "f" * 40
        self.run = {"id": 13, "workflow_id": 12, "head_sha": self.head, "status": "in_progress", "run_attempt": 1,
                    "head_commit": {"tree_id": TREE}, "event": "push", "path": WORKFLOW, "head_branch": self.branch,
                    "actor": dict(owner), "triggering_actor": dict(owner), "repository": repository,
                    "head_repository": repository}
        self.event = {"repository": repository, "sender": owner, "ref": self.ref, "before": SOURCE, "after": self.head,
                      "head_commit": {"id": self.head}, "created": False, "deleted": False, "forced": False}
        self.env = {
            "GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted", "GITHUB_EVENT_NAME": "push",
            "GITHUB_REPOSITORY": REPOSITORY, "GITHUB_REPOSITORY_ID": str(REPO_ID), "GITHUB_REF": self.ref,
            "GITHUB_ACTOR": OWNER_LOGIN, "GITHUB_ACTOR_ID": str(OWNER_ID), "GITHUB_TRIGGERING_ACTOR": OWNER_LOGIN,
            "GITHUB_RUN_ATTEMPT": "1", "GITHUB_RUN_ID": "13", "GITHUB_WORKFLOW_SHA": self.head, "GITHUB_SHA": self.head,
            "GITHUB_WORKFLOW_REF": f"{REPOSITORY}/{WORKFLOW}@{self.ref}",
        }

    def verify(self, expected=None):
        encoded = json.dumps(self.intent).encode()
        digest = sha256(encoded).hexdigest()
        approval = {"stage": REHEARSAL, "parent": SOURCE, "owner_tree": TREE, "owner_commit": self.head,
                    "intent_sha256": expected or digest}
        verify_owner_push(self.env, self.event, self.run, {"ref": self.ref, "object": {"type": "commit", "sha": self.head}}, approval)
        return marker_intent(approval, {REHEARSAL: encoded})

    def test_one_owner_action_binds_the_exact_audited_intent(self):
        self.assertEqual(self.verify(), self.intent)

    def test_retry_does_not_repeat_key_access(self):
        self.env["GITHUB_RUN_ATTEMPT"] = "2"
        with self.assertRaisesRegex(ValueError, "first-attempt owner"):
            self.verify()

    def test_different_owner(self):
        self.run["triggering_actor"]["id"] += 1
        with self.assertRaisesRegex(ValueError, "exact owner approval run"):
            self.verify()

    def test_moving_ref_changes_checkout(self):
        self.run["head_sha"] = "d" * 40
        with self.assertRaisesRegex(ValueError, "exact owner approval run"):
            self.verify()

    def test_stale_intent(self):
        with self.assertRaisesRegex(ValueError, "audited release intent"):
            self.verify(expected="0" * 64)

    def test_force_push_is_rejected(self):
        self.event["forced"] = True
        with self.assertRaisesRegex(ValueError, "marker-only push"):
            self.verify()

    def test_production_requires_receipt(self):
        intent = copy.deepcopy(self.intent)
        intent["stage"] = PRODUCTION
        with self.assertRaises(ValueError):
            verify_intent(intent, PRODUCTION)
        intent.update(merge=SOURCE, rehearsal_run=12, rehearsal_artifact=13, rehearsal_sha256=DIGEST)
        verify_intent(intent, PRODUCTION)
        intent["rehearsal_sha256"] = ""
        with self.assertRaises(ValueError):
            verify_intent(intent, PRODUCTION)


if __name__ == "__main__":
    unittest.main()
