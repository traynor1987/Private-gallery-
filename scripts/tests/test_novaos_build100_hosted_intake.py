import copy
import json
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock, patch

import novaos_build100_hosted_intake as intake
import run_novaos_build100_rehearsal as rehearsal


REPO = {"id": intake.REPO_ID, "full_name": intake.REPOSITORY}
REVIEWER = {"id": 1234, "type": "User", "login": "reviewer"}
OWNER = {"id": intake.OWNER_ID, "type": "User", "login": intake.OWNER_LOGIN}
REVIEWED = "a" * 40


def api_for(mapping):
    api = Mock()
    api.get.side_effect = lambda endpoint, **_: copy.deepcopy(mapping[endpoint])
    return api


class HostedReviewTest(unittest.TestCase):
    def setUp(self):
        self.marker = {"review_pr": 118, "review_id": 1001, "reviewer_id": REVIEWER["id"],
                       "controls_commit": REVIEWED}
        self.review = {"id": 1001, "user": REVIEWER, "state": "APPROVED", "commit_id": REVIEWED,
                       "submitted_at": "2026-12-09T17:00:00Z"}
        self.api = api_for({
            "pulls/118": {"number": 118, "id": 1235, "user": OWNER,
                          "base": {"repo": REPO, "ref": intake.BRANCH},
                          "head": {"repo": REPO, "sha": REVIEWED}},
            "pulls/118/reviews": [self.review],
            "collaborators/reviewer/permission": {"user": REVIEWER, "permission": "read"},
        })
        self.run_time = intake.timestamp("2026-12-09T17:10:00Z", "test")

    def test_exact_review_uses_actual_eligible_identity(self):
        self.assertEqual(intake.verify_review(self.api, self.marker, self.run_time)["review"], 1001)

    def test_newer_changes_requested_refuses(self):
        current = {"id": 1002, "user": REVIEWER, "state": "CHANGES_REQUESTED", "commit_id": REVIEWED,
                   "submitted_at": "2026-12-09T17:05:00Z"}
        read = self.api.get.side_effect
        self.api.get.side_effect = lambda endpoint, **kw: (
            [self.review, current] if endpoint.endswith("/reviews") else read(endpoint, **kw))
        with self.assertRaisesRegex(ValueError, "Latest independent review"):
            intake.verify_review(self.api, self.marker, self.run_time)

    def test_revoked_collaborator_refuses(self):
        read = self.api.get.side_effect
        self.api.get.side_effect = lambda endpoint, **kw: (
            {"user": REVIEWER, "permission": "none"} if endpoint.endswith("/permission") else read(endpoint, **kw))
        with self.assertRaisesRegex(ValueError, "eligibility"):
            intake.verify_review(self.api, self.marker, self.run_time)


class HostedEnvironmentTest(unittest.TestCase):
    def setUp(self):
        endpoint = "environments/" + intake.ENVIRONMENT
        self.environment = {"id": 42, "name": intake.ENVIRONMENT, "can_admins_bypass": False,
                            "deployment_branch_policy": {"protected_branches": False, "custom_branch_policies": True},
                            "protection_rules": [{"type": "required_reviewers", "id": 43, "prevent_self_review": True,
                                                  "reviewers": [{"type": "User", "reviewer": REVIEWER}]}]}
        self.branch = {"name": intake.BRANCH, "protected": True}
        self.effective = [
            {"ruleset_id": rule_id, "type": kind, "ruleset_source_type": "Repository",
             "ruleset_source": intake.REPOSITORY}
            for rule_id, kind in sorted(intake.BRANCH_RULES)
        ]
        self.policy = {"total_count": 1, "branch_policies": [{"id": 44, "type": "branch", "name": intake.BRANCH}]}
        self.api = api_for({"branches/release-controls%2Fnovaos-build100": self.branch,
                            "rules/branches/release-controls%2Fnovaos-build100": self.effective,
                            endpoint: self.environment, endpoint + "/deployment-branch-policies": self.policy})

    def verify(self):
        return intake.verify_environment(self.api, "42", REVIEWER["id"])

    def test_exact_inert_branch_shape(self):
        self.assertEqual(self.verify()["deployment_branch_rule_id"], 44)

    def test_other_ruleset_or_upstream_updates_are_rejected(self):
        current = next(row for row in self.effective if row["type"] == "update")
        proper_id = current["ruleset_id"]
        current["ruleset_id"] = 100
        with self.assertRaisesRegex(ValueError, "effective controls branch rules"):
            self.verify()
        current["ruleset_id"] = proper_id
        current["parameters"] = {"update_allows_fetch_and_merge": True}
        with self.assertRaisesRegex(ValueError, "effective controls branch rules"):
            self.verify()

    def test_unprotected_branch_and_bypass_refuse(self):
        self.branch["protected"] = False
        with self.assertRaisesRegex(ValueError, "branch is not protected"):
            self.verify()
        self.branch["protected"] = True
        self.environment["can_admins_bypass"] = True
        with self.assertRaisesRegex(ValueError, "admin bypass disabled"):
            self.verify()

    def test_wildcard_and_additional_policy_refuse(self):
        self.policy["branch_policies"][0]["name"] = "release-controls/*"
        with self.assertRaisesRegex(ValueError, "exactly the controls branch"):
            self.verify()
        self.policy["branch_policies"][0]["name"] = intake.BRANCH
        self.policy["total_count"] = 2
        with self.assertRaisesRegex(ValueError, "exactly the controls branch"):
            self.verify()


class GitOwnerMarkerTest(unittest.TestCase):
    def git(self, *args):
        return subprocess.check_output(["git", "-C", str(self.repo), *args], text=True).strip()

    def commit(self, label):
        self.git("add", ".")
        self.git("-c", "user.email=fixture@example.invalid", "-c", "user.name=Fixture", "commit", "-qm", label)
        return self.git("rev-parse", "HEAD")

    def test_real_git_marker_only_and_actual_owner(self):
        with TemporaryDirectory() as directory:
            self.repo = Path(directory)
            self.git("init", "-q")
            (self.repo / "product").write_text("original")
            main = self.commit("main")
            (self.repo / "product").write_text("verified")
            source = self.commit("verified")
            tree = self.git("rev-parse", "HEAD^{tree}")
            self.git("checkout", "-q", "--detach", main)
            (self.repo / "draft").write_text("inert")
            staged = self.commit("stage")
            (self.repo / "controls").write_text("reviewed")
            controls = self.commit("reviewed")
            marker = {"schema": 1, "stage": intake.STAGE, "pull_request": intake.PR_NUMBER,
                      "pull_request_id": intake.PR_ID, "source": source, "tree": tree, "controls_commit": controls,
                      "controls_tree": self.git("rev-parse", "HEAD^{tree}"),
                      "controls_patch_sha256": intake.diff_sha256(self.repo, staged, controls),
                      "review_pr": 118, "review_id": 1001, "reviewer_id": REVIEWER["id"]}
            (self.repo / intake.MARKER).write_text(json.dumps(marker))
            head = self.commit("owner marker")
            env = {
                "NOVAOS_BUILD100_REVIEWED_CONTROLS_SHA": controls,
                "NOVAOS_BUILD100_INDEPENDENT_REVIEWER_ID": str(REVIEWER["id"]),
                "GITHUB_ACTIONS": "true", "GITHUB_EVENT_NAME": "push", "GITHUB_REPOSITORY": intake.REPOSITORY,
                "GITHUB_REPOSITORY_ID": str(intake.REPO_ID), "GITHUB_REF": intake.REF,
                "GITHUB_SHA": head, "GITHUB_RUN_ID": "51", "GITHUB_RUN_ATTEMPT": "1",
                "GITHUB_ACTOR_ID": str(intake.OWNER_ID), "GITHUB_ACTOR": intake.OWNER_LOGIN,
                "GITHUB_TRIGGERING_ACTOR": intake.OWNER_LOGIN, "GITHUB_WORKFLOW_SHA": head,
                "GITHUB_WORKFLOW_REF": f"{intake.REPOSITORY}/{intake.WORKFLOW_PATH}@{intake.REF}",
            }
            event = {"repository": REPO, "ref": intake.REF, "before": controls, "after": head, "created": False,
                     "deleted": False, "forced": False, "sender": OWNER, "head_commit": {"id": head}}
            with patch.multiple(intake, MAIN=main, SOURCE=source, TREE=tree, STAGED_CONTROLS=staged):
                self.assertEqual(intake.read_marker(self.repo, env, event)[:3], (51, head, marker))
                with self.assertRaisesRegex(ValueError, "owner marker-only push"):
                    intake.read_marker(self.repo, env, {**event, "sender": REVIEWER})
                with self.assertRaisesRegex(ValueError, "owner or attempt"):
                    intake.read_marker(self.repo, {**env, "GITHUB_RUN_ATTEMPT": "2"}, event)
                (self.repo / "unexpected").write_text("added")
                self.git("add", ".")
                self.git("-c", "user.email=fixture@example.invalid", "-c", "user.name=Fixture",
                         "commit", "-q", "--amend", "--no-edit")
                amended = self.git("rev-parse", "HEAD")
                with self.assertRaisesRegex(ValueError, "add only"):
                    intake.read_marker(self.repo, {**env, "GITHUB_SHA": amended, "GITHUB_WORKFLOW_SHA": amended},
                                       {**event, "after": amended, "head_commit": {"id": amended}})


class DeviceWitnessTest(unittest.TestCase):
    def test_split_or_missing_installed_package_is_rejected(self):
        with patch.object(rehearsal, "shell", return_value="package:/data/app/a/base.apk\npackage:/data/app/a/split.apk"):
            with self.assertRaisesRegex(ValueError, "exactly one installed base APK"):
                rehearsal.installed_apk(rehearsal.PACKAGE)

    def test_installed_hash_and_version_must_match(self):
        with patch.object(rehearsal, "installed_apk", side_effect=["a" * 64, "b" * 64]), \
             patch.object(rehearsal, "shell", return_value="    versionCode=99 minSdk=37 targetSdk=37"):
            with self.assertRaisesRegex(ValueError, "Unexpected installed application version"):
                rehearsal.installed_identity("a" * 64, "b" * 64, 100)


if __name__ == "__main__":
    unittest.main()
