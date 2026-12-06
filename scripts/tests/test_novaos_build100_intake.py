from copy import deepcopy
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import novaos_build100_intake as intake


class Build100IntakeTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.repo = Path(directory.name)
        self.git("init", "--quiet", "--object-format=sha1")
        self.git("config", "user.name", "Build 100 Test")
        self.git("config", "user.email", "build100@example.invalid")
        self.git("config", "commit.gpgsign", "false")
        self.write("app/src/App.kt", "Build 99 app")
        self.write("app/src/test/AppTest.kt", "Build 99 tests")
        self.write("app/build.gradle.kts", "versionCode = 99")
        self.write(intake.CI_SCOPE_PATH, "Published Build 99 source guard\n")
        self.write("scripts/build99_gate.py", "Published Build 99 release gate\n")
        self.write(".novaos-publish-authorization", "previous release authorization")
        self.write(".novaos-stable-candidate.json", "previous release candidate")
        self.fork = self.commit("Wave B fork")

        self.write(".novaos-build99-production-authorization", "Build 99 signing authorization")
        self.write(".novaos-publish-authorization", "Build 99 publication authorization")
        self.write(".novaos-stable-candidate.json", "Build 99 published candidate")
        self.stable = self.commit("Stable Build 99")

        self.checkout(self.fork)
        self.write("app/src/App.kt", "Tested Wave B app")
        self.write("app/src/test/AppTest.kt", "Tested Wave B tests")
        self.write("app/build.gradle.kts", "versionCode = 100")
        self.engineering = self.commit("Tested engineering head")
        self.engineering_ref = "refs/heads/feature/novaos2-wave-b"
        self.git("update-ref", self.engineering_ref, self.engineering)

        self.checkout(self.stable)
        for path in sorted(intake.CONTROL_ADDITIONS):
            self.write(path, "Reviewed Build 100 file")
        self.write(intake.CI_SCOPE_PATH, "Reviewed Build 100 source guard\n")
        self.control_head = self.commit("Reviewed controls")
        self.checkout(self.stable)
        self.control_parent = self.merge(self.control_head)
        self.origin_main = "refs/remotes/origin/main"
        self.git("update-ref", self.origin_main, self.control_parent)
        self.checkout(self.engineering)
        self.candidate = self.merge(self.control_head)

        pins = patch.multiple(
            intake, STABLE_MAIN=self.stable, STABLE_TREE=self.tree(self.stable), ENGINEERING_FORK=self.fork,
            ENGINEERING_HEAD=self.engineering, ENGINEERING_TREE=self.tree(self.engineering),
        )
        pins.start()
        self.addCleanup(pins.stop)
        self.manifest = self.intake_manifest(self.candidate)

    def git(self, *args):
        return subprocess.check_output(["git", "-C", str(self.repo), *args], text=True).strip()

    def write(self, name, text):
        path = self.repo / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")

    def commit(self, message):
        self.git("add", "-A")
        self.git("commit", "--quiet", "-m", message)
        return self.git("rev-parse", "HEAD")

    def checkout(self, revision):
        self.git("checkout", "--quiet", "--detach", revision)

    def merge(self, revision):
        self.git("merge", "--quiet", "--no-ff", revision, "-m", "Fixture merge")
        return self.git("rev-parse", "HEAD")

    def tree(self, commit):
        return self.git("rev-parse", f"{commit}^{{tree}}")

    def intake_manifest(self, candidate, control_head=None, control_parent=None):
        control_head = self.control_head if control_head is None else control_head
        candidate_tree = self.tree(candidate)
        return {
            "control_head": control_head,
            "control_tree": self.tree(control_head),
            "control_parent": self.control_parent if control_parent is None else control_parent,
            "candidate": candidate,
            "candidate_tree": candidate_tree,
            "evidence": {
                lane: {
                    "source": candidate, "tree": candidate_tree, "run": 101 if index == 1 else 102,
                    "attempt": 1, "job": 200 + index, "artifact": 300 + index, "sha256": str(index) * 64,
                }
                for index, lane in enumerate(intake.LANES, 1)
            },
        }

    def test_reviewed_control_ancestry_and_exact_candidate_emit_planning_result(self):
        plan = intake.plan_intake(self.repo, self.manifest)
        self.assertEqual(plan["decision"], "local_intake_plan_only")
        self.assertEqual(plan["common_control_base"], self.control_head)
        self.assertEqual(plan["candidate_tree"], self.tree(self.candidate))
        self.assertEqual(plan["evidence_identities"], self.manifest["evidence"])
        self.assertEqual(self.git("rev-parse", "HEAD"), self.candidate)
        self.assertEqual(self.git("status", "--porcelain"), "")

    def test_source_freeze_checks_the_same_git_state_before_receipts_exist(self):
        source_manifest = {name: self.manifest[name] for name in intake.SOURCE_FIELDS}
        source_plan = intake.plan_intake_source(self.repo, source_manifest)
        ci_plan = intake.plan_ci_source(self.repo, self.candidate)
        intake_plan = intake.plan_intake(self.repo, self.manifest)
        self.assertEqual(source_plan.pop("decision"), "local_intake_source_plan_only")
        self.assertEqual(ci_plan.pop("decision"), "local_intake_source_plan_only")
        self.assertEqual(intake_plan.pop("decision"), "local_intake_plan_only")
        self.assertEqual(intake_plan.pop("evidence_identities"), self.manifest["evidence"])
        self.assertEqual(source_plan, intake_plan)
        self.assertEqual(ci_plan, source_plan)
        self.assertEqual(self.git("rev-parse", "HEAD"), self.candidate)
        self.assertEqual(self.git("rev-parse", self.origin_main), self.control_parent)
        self.assertEqual(self.git("rev-parse", self.engineering_ref), self.engineering)
        self.assertEqual(self.git("show", f"{self.engineering_ref}:{intake.CI_SCOPE_PATH}"),
                         "Published Build 99 source guard")
        self.assertEqual(self.git("show", f"HEAD:{intake.CI_SCOPE_PATH}"), "Reviewed Build 100 source guard")
        self.assertEqual(self.git("status", "--porcelain"), "")
        with self.assertRaisesRegex(ValueError, "Unexpected intake manifest fields"):
            intake.plan_intake(self.repo, source_manifest)
        with self.assertRaisesRegex(ValueError, "Unexpected source-only intake manifest fields"):
            intake.plan_intake_source(self.repo, self.manifest)

    def test_admitted_control_parent_can_be_the_common_base(self):
        self.checkout(self.engineering)
        candidate = self.merge(self.control_parent)
        plan = intake.plan_intake(self.repo, self.intake_manifest(candidate))
        self.assertEqual(plan["common_control_base"], self.control_parent)
        self.assertEqual(intake.plan_ci_source(self.repo, candidate)["common_control_base"], self.control_parent)

    def test_ci_source_rejects_missing_stale_and_advanced_origin_main(self):
        advanced = self.git("commit-tree", self.tree(self.control_parent), "-p", self.control_parent,
                            "-m", "Main advanced without tree changes")
        for wrong in (None, self.stable, self.control_head, advanced):
            with self.subTest(origin_main=wrong):
                if wrong is None:
                    self.git("update-ref", "-d", self.origin_main)
                else:
                    self.git("update-ref", self.origin_main, wrong)
                with self.assertRaises(ValueError):
                    intake.plan_ci_source(self.repo, self.candidate)
                self.assertEqual(self.git("rev-parse", "HEAD"), self.candidate)
                self.assertEqual(self.git("rev-parse", self.engineering_ref), self.engineering)

    def test_matching_overlay_without_reviewed_ancestry_is_rejected(self):
        self.checkout(self.engineering)
        self.git("merge", "--quiet", "--squash", self.control_head)
        overlay = self.commit("Copy of reviewed tree without ancestry")
        self.assertEqual(self.tree(overlay), self.tree(self.candidate))
        manifest = self.intake_manifest(overlay)
        source_manifest = {name: manifest[name] for name in intake.SOURCE_FIELDS}
        with self.assertRaisesRegex(ValueError, "share the exact reviewed controls"):
            intake.plan_intake_source(self.repo, source_manifest)
        with self.assertRaisesRegex(ValueError, "share the exact reviewed controls"):
            intake.plan_intake(self.repo, manifest)
        with self.assertRaisesRegex(ValueError, "share the exact reviewed controls"):
            intake.plan_ci_source(self.repo, overlay)

    def test_matching_control_parent_tree_cannot_substitute_for_true_merge(self):
        self.checkout(self.stable)
        self.git("merge", "--quiet", "--squash", self.control_head)
        overlay = self.commit("Squashed control files")
        self.assertEqual(self.tree(overlay), self.tree(self.control_head))
        with self.assertRaisesRegex(ValueError, "must be a normal merge"):
            intake.plan_intake(self.repo, dict(self.manifest, control_parent=overlay))
        self.git("update-ref", self.origin_main, overlay)
        self.checkout(self.candidate)
        with self.assertRaises(ValueError):
            intake.plan_ci_source(self.repo, self.candidate)

    def test_local_history_overlays_cannot_substitute_for_commit_parents(self):
        self.checkout(self.stable)
        self.git("merge", "--quiet", "--squash", self.control_head)
        overlay = self.commit("Squashed controls with synthetic grafted parents")
        expected = [overlay, self.stable, self.control_head]
        self.write(".git/info/grafts", " ".join(expected) + "\n")
        self.assertEqual(
            self.git("-c", "advice.graftFileDeprecated=false", "rev-list", "--parents", "-n", "1", overlay).split(),
            expected,
        )
        with self.assertRaisesRegex(ValueError, "must be a normal merge"):
            intake.plan_intake(self.repo, dict(self.manifest, control_parent=overlay))

    def test_local_shallow_overlay_does_not_hide_real_parents(self):
        shallow = self.repo / "local-shallow-overlay"
        shallow.write_text(self.control_parent + "\n", encoding="utf-8")
        with patch.dict(os.environ, {"GIT_SHALLOW_FILE": str(shallow)}):
            self.assertEqual(self.git("rev-list", "--parents", "-n", "1", self.control_parent), self.control_parent)
            plan = intake.plan_intake(self.repo, self.manifest)
        self.assertEqual(plan["control_parent"], self.control_parent)

    def test_control_diff_requires_the_scope_edit_and_no_unreviewed_changes(self):
        for mode in ("missing scope edit", "extra path", "existing protected path", "symlink", "scope mode"):
            with self.subTest(mode=mode):
                self.checkout(self.control_head)
                if mode == "missing scope edit":
                    self.git("restore", "--source", self.stable, "--", intake.CI_SCOPE_PATH)
                elif mode == "extra path":
                    self.write("scripts/unreviewed_build100_control.py", "Additional control path")
                elif mode == "existing protected path":
                    self.write("scripts/build99_gate.py", "Replacement of protected Build 99 gate")
                elif mode == "symlink":
                    path = self.repo / "scripts/novaos_build100_intake.py"
                    path.unlink()
                    path.symlink_to("../app/build.gradle.kts")
                else:
                    (self.repo / intake.CI_SCOPE_PATH).chmod(0o755)
                head = self.commit(f"Unreviewed {mode}")
                self.checkout(self.stable)
                parent = self.merge(head)
                self.git("update-ref", self.origin_main, parent)
                self.checkout(self.engineering)
                candidate = self.merge(head)
                with self.assertRaises(ValueError):
                    intake.plan_intake(self.repo, self.intake_manifest(candidate, head, parent))
                with self.assertRaises(ValueError):
                    intake.plan_ci_source(self.repo, candidate)

    def test_candidate_rejects_drift_in_application_tests_build_controls_and_history(self):
        for path in ("app/src/App.kt", "app/src/test/AppTest.kt", "app/build.gradle.kts",
                     "scripts/novaos_build100_evidence.py", intake.CI_SCOPE_PATH, ".novaos-publish-authorization"):
            with self.subTest(path=path):
                self.checkout(self.candidate)
                self.write(path, "Replacement content")
                candidate = self.commit("Unreviewed candidate drift")
                with self.assertRaisesRegex(ValueError, "preserve the full engineering tree"):
                    intake.plan_intake(self.repo, self.intake_manifest(candidate))
                with self.assertRaisesRegex(ValueError, "preserve the full engineering tree"):
                    intake.plan_ci_source(self.repo, candidate)

    def test_exact_tree_hashes_are_required_independently(self):
        for field in ("control_tree", "candidate_tree"):
            with self.subTest(field=field), self.assertRaisesRegex(ValueError, "different tree"):
                intake.plan_intake(self.repo, dict(self.manifest, **{field: "f" * 40}))

    def test_old_receipts_and_wrong_source_or_tree_are_rejected(self):
        for lane in intake.LANES:
            for field, invalid in (("source", self.engineering), ("tree", self.tree(self.engineering)),
                                   ("run", 47558628288), ("job", 145858484821), ("artifact", 15950003362),
                                   ("run", 47577725475), ("artifact", 15957656096),
                                   ("sha256", "3934d09a1e521afb401b21198d253899d53c02a1626a3fb5ac83ddf08c80507c")):
                with self.subTest(lane=lane, field=field):
                    evidence = deepcopy(self.manifest["evidence"])
                    evidence[lane][field] = invalid
                    with self.assertRaisesRegex(ValueError, "exact intake source and tree|reuses an engineering-only"):
                        intake.verify_evidence_identities(evidence, self.candidate, self.tree(self.candidate))

    def test_missing_duplicate_or_malformed_evidence_fails_closed(self):
        changes = (("debug", None, None, "requires fresh"),
                   ("debug", "artifact", 302, "distinct"),
                   ("full", "job", 201, "distinct"),
                   ("full", "run", 101, "distinct"),
                   ("full", "attempt", True, "Invalid full evidence"),
                   ("debug", "run", 205, "belong to the full workflow"),
                   ("debug", "attempt", 2, "before its successful attempt"))
        for lane, field, value, error in changes:
            with self.subTest(lane=lane, field=field):
                evidence = deepcopy(self.manifest["evidence"])
                if field is None:
                    del evidence[lane]
                else:
                    evidence[lane][field] = value
                with self.assertRaisesRegex(ValueError, error):
                    intake.verify_evidence_identities(evidence, self.candidate, self.tree(self.candidate))

    def test_manifest_cannot_claim_release_approval(self):
        with self.assertRaisesRegex(ValueError, "Unexpected intake manifest fields"):
            intake.plan_intake(self.repo, dict(self.manifest, owner_approved=True))


if __name__ == "__main__":
    unittest.main()
