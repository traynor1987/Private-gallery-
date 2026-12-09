import copy
from contextlib import redirect_stdout
from hashlib import sha256
from io import StringIO
import json
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock, patch

import novaos_build100_hosted_intake as intake
import run_novaos_build100_rehearsal as rehearsal


REPO = {"id": intake.REPO_ID, "full_name": intake.REPOSITORY}
OTHER_USER = {"id": 1234, "type": "User", "login": "other-user"}
OWNER = {"id": intake.OWNER_ID, "type": "User", "login": intake.OWNER_LOGIN}
REVIEWED = "a" * 40


def api_for(mapping):
    api = Mock()
    api.get.side_effect = lambda endpoint, **_: copy.deepcopy(mapping[endpoint])
    return api


class HostedAuditTest(unittest.TestCase):
    def setUp(self):
        self.marker = {"audit_pr": 118, "audit_comment_id": 1001, "controls_commit": REVIEWED,
                       "controls_tree": "b" * 40, "controls_patch_sha256": "c" * 64,
                       "pull_request": intake.PR_NUMBER, "pull_request_id": intake.PR_ID,
                       "source": intake.SOURCE, "tree": intake.TREE}
        self.report = {key: self.marker[key] for key in intake.AUDIT_BINDINGS} | {
            "kind": "independent_ai_technical_audit", "audit_task": "/root/fixture-audit",
            "verdict": "PASS", "blocking_findings": [],
        }
        recorded_at = "2026-12-09T17:00:00Z"
        self.comment = {"id": 1001, "user": OWNER, "issue_url": f"{intake.API}/issues/118",
                        "created_at": recorded_at, "updated_at": recorded_at}
        self.pr = {"number": 118, "id": 1235, "base": {"repo": REPO, "ref": intake.BRANCH},
                   "head": {"repo": REPO, "sha": REVIEWED}}
        self.record_report(self.report)
        self.api = api_for({
            "pulls/118": self.pr,
            "issues/comments/1001": self.comment,
        })
        self.run_time = intake.timestamp("2026-12-09T17:10:00Z", "test")

    def record_report(self, report):
        self.comment["body"] = json.dumps(report)
        self.marker["audit_report_sha256"] = sha256(self.comment["body"].encode()).hexdigest()

    def verify(self):
        return intake.verify_audit(self.api, self.marker, self.run_time)

    def test_exact_passing_audit_checks_owner_and_bound_record(self):
        audit = self.verify()
        self.assertEqual(audit["comment_id"], 1001)
        self.assertEqual(audit["report_sha256"], self.marker["audit_report_sha256"])
        self.assertEqual([request.args[0] for request in self.api.get.call_args_list],
                         ["pulls/118", "issues/comments/1001"])

    def test_wrong_author_or_pr_refuses(self):
        for edits in ({"user": OTHER_USER}, {"issue_url": f"{intake.API}/issues/119"}):
            with self.subTest(edits=edits), patch.dict(self.comment, edits), \
                 self.assertRaisesRegex(ValueError, "authenticated owner on the exact controls PR"):
                self.verify()
        self.pr["head"]["sha"] = "d" * 40
        with self.assertRaisesRegex(ValueError, "exact audited commit"):
            self.verify()

    def test_edited_or_late_record_refuses(self):
        late = "2026-12-09T17:10:00Z"
        for edits in ({"updated_at": late}, {"created_at": late, "updated_at": late}):
            with self.subTest(edits=edits), patch.dict(self.comment, edits), \
                 self.assertRaisesRegex(ValueError, "edited or did not precede"):
                self.verify()

    def test_deleted_or_digest_changed_record_refuses(self):
        with patch.object(self.api, "get", side_effect=[self.pr, {}]), \
             self.assertRaisesRegex(ValueError, "authenticated owner on the exact controls PR"):
            self.verify()
        self.comment["body"] += "\n"
        with self.assertRaisesRegex(ValueError, "digest differs"):
            self.verify()

    def test_nonpassing_report_or_stale_candidate_and_controls_refuse(self):
        for edits in ({"verdict": "HOLD"}, {"blocking_findings": ["unresolved"]}, {"source": "d" * 40},
                      {"controls_patch_sha256": "e" * 64}, {"audit_task": ""}):
            with self.subTest(edits=edits), self.assertRaisesRegex(ValueError, "passing independent technical audit"):
                self.record_report({**self.report, **edits})
                self.verify()


class HostedBranchRulesTest(unittest.TestCase):
    def setUp(self):
        self.branch = {"name": intake.BRANCH, "protected": True}
        self.effective = [
            {"ruleset_id": rule_id, "type": kind, "ruleset_source_type": "Repository",
             "ruleset_source": intake.REPOSITORY}
            for rule_id, kind in sorted(intake.BRANCH_RULES)
        ]
        self.api = api_for({"branches/release-controls%2Fnovaos-build100": self.branch,
                            "rules/branches/release-controls%2Fnovaos-build100": self.effective})

    def verify(self):
        return intake.verify_branch_rules(self.api)

    def test_exact_branch_rules(self):
        self.assertEqual(self.verify(), [29137557, 29137569])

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

    def test_unprotected_branch_refuses(self):
        self.branch["protected"] = False
        with self.assertRaisesRegex(ValueError, "branch is not protected"):
            self.verify()


class AtUseRecheckTest(unittest.TestCase):
    def test_changed_observation_time_is_allowed_but_evidence_or_audit_change_fails(self):
        original = {"audit": {"comment_id": 123}, "evidence": {"verified_through_utc": "first", "source": "a"}}
        live = copy.deepcopy(original)
        live["evidence"]["verified_through_utc"] = "later"
        self.assertIsNone(intake.verify_recheck(original, live))
        for changed in ({**live, "audit": {"comment_id": 456}},
                        {**live, "evidence": {**live["evidence"], "source": "b"}}):
            with self.assertRaisesRegex(ValueError, "At-use owner, audit or verification evidence differs"):
                intake.verify_recheck(original, changed)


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
            for name in (intake.WORKFLOW_PATH, intake.REVIEWED_WORKFLOW):
                path = self.repo / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text("exact workflow")
            controls = self.commit("reviewed")
            marker = {"schema": 2, "stage": intake.STAGE, "pull_request": intake.PR_NUMBER,
                      "pull_request_id": intake.PR_ID, "source": source, "tree": tree, "controls_commit": controls,
                      "controls_tree": self.git("rev-parse", "HEAD^{tree}"),
                      "controls_patch_sha256": intake.diff_sha256(self.repo, staged, controls),
                      "audit_pr": 118, "audit_comment_id": 1001, "audit_report_sha256": "a" * 64}
            (self.repo / intake.MARKER).write_text(json.dumps(marker))
            head = self.commit("owner marker")
            env = {
                "GITHUB_ACTIONS": "true", "GITHUB_EVENT_NAME": "push", "GITHUB_REPOSITORY": intake.REPOSITORY,
                "GITHUB_REPOSITORY_ID": str(intake.REPO_ID), "GITHUB_REF": intake.REF,
                "GITHUB_SHA": head, "GITHUB_RUN_ID": "51", "GITHUB_RUN_ATTEMPT": "1",
                "GITHUB_ACTOR_ID": str(intake.OWNER_ID), "GITHUB_ACTOR": intake.OWNER_LOGIN,
                "GITHUB_TRIGGERING_ACTOR": intake.OWNER_LOGIN, "GITHUB_WORKFLOW_SHA": head,
                "GITHUB_WORKFLOW_REF": f"{intake.REPOSITORY}/{intake.WORKFLOW_PATH}@{intake.REF}",
            }
            event = {"repository": REPO, "ref": intake.REF, "before": controls, "after": head, "created": False,
                     "deleted": False, "forced": False, "sender": OWNER,
                     "head_commit": {"id": head, "message": intake.MARKER_MESSAGE}}
            with patch.multiple(intake, MAIN=main, SOURCE=source, TREE=tree, STAGED_CONTROLS=staged):
                self.assertEqual(intake.read_marker(self.repo, env, event)[:3], (51, head, marker))
                with self.assertRaisesRegex(ValueError, "owner marker-only push"):
                    intake.read_marker(self.repo, env, {**event, "sender": OTHER_USER})
                with self.assertRaisesRegex(ValueError, "owner marker-only push"):
                    intake.read_marker(self.repo, env, {**event, "head_commit": {"id": head, "message": "no approval"}})
                with self.assertRaisesRegex(ValueError, "owner or attempt"):
                    intake.read_marker(self.repo, {**env, "GITHUB_RUN_ATTEMPT": "2"}, event)
                with patch.object(intake, "REVIEWED_WORKFLOW", "controls"), \
                     self.assertRaisesRegex(ValueError, "differs from the reviewed rehearsal template"):
                    intake.read_marker(self.repo, env, event)
                (self.repo / "unexpected").write_text("added")
                self.git("add", ".")
                self.git("-c", "user.email=fixture@example.invalid", "-c", "user.name=Fixture",
                         "commit", "-q", "--amend", "--no-edit")
                amended = self.git("rev-parse", "HEAD")
                with self.assertRaisesRegex(ValueError, "add only"):
                    intake.read_marker(self.repo, {**env, "GITHUB_SHA": amended, "GITHUB_WORKFLOW_SHA": amended},
                                       {**event, "after": amended, "head_commit": {**event["head_commit"], "id": amended}})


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


class FixtureSignatureTest(unittest.TestCase):
    def setUp(self):
        self.tool = Path("/sdk/build-tools/36.0.0")
        self.fixture = Path("/private/instrumentation.apk")
        self.v2 = "Verified using v2 scheme (APK Signature Scheme v2): true"
        self.count = "Number of signers: 1"
        self.cert = f"Signer #1 certificate SHA-256 digest: {rehearsal.CERTIFICATE}"
        self.stdout = "\n".join((self.v2, self.count, self.cert))

    def test_verifies_the_same_sdk_range_used_for_signing(self):
        result = subprocess.CompletedProcess([], 0, self.stdout, "")
        with patch.object(rehearsal.subprocess, "run", return_value=result) as run, redirect_stdout(StringIO()) as log:
            rehearsal.verify_fixture_signature(self.tool, self.fixture)
        run.assert_called_once_with(
            [str(self.tool / "apksigner"), "verify", "--min-sdk-version", "24", "--verbose", "--print-certs",
             str(self.fixture)], capture_output=True, text=True)
        self.assertEqual(log.getvalue().count("= PASS"), 4)

    def test_each_signature_assertion_fails_closed_and_has_its_own_diagnostic(self):
        for name, status, output in (
            ("apksigner exit status", 1, self.stdout),
            ("signer count", 0, self.stdout.replace(self.count, "Number of signers: 2")),
            ("original certificate SHA-256", 0, self.stdout.replace(rehearsal.CERTIFICATE, "1" * 64)),
            ("APK v2 signature", 0, self.stdout.replace(self.v2, self.v2.replace("true", "false"))),
        ):
            result = subprocess.CompletedProcess([], status, output, "")
            with self.subTest(name=name), patch.object(rehearsal.subprocess, "run", return_value=result), \
                 redirect_stdout(StringIO()) as log, self.assertRaisesRegex(ValueError, f"failed for {name}"):
                rehearsal.verify_fixture_signature(self.tool, self.fixture)
            self.assertIn(f"{name} = FAIL", log.getvalue())
            self.assertEqual(log.getvalue().count("= PASS"), 3)


if __name__ == "__main__":
    unittest.main()
