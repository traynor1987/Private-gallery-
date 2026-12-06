import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import novaos_build100_chain as chain
import novaos_build100_intake as intake


class Build100ChainTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.repo = Path(directory.name)
        self.git("init", "--quiet", "--object-format=sha1")
        self.git("config", "user.name", "Synthetic Build 100 Fixture")
        self.git("config", "user.email", "fixture@example.invalid")
        self.git("config", "commit.gpgsign", "false")
        self.write("app.txt", "Build 99 app")
        self.write(intake.CI_SCOPE_PATH, "Published Build 99 source guard\n")
        self.fork = self.commit("Fixture fork")
        for path in intake.HISTORICAL_RELEASE_RECORDS:
            self.write(path, f"Stable Build 99 fixture {path}")
        self.stable = self.commit("Fixture published main")

        self.checkout(self.fork)
        self.write("app.txt", "Build 100 engineering app")
        self.engineering = self.commit("Fixture engineering head")
        self.checkout(self.stable)
        for path in intake.CONTROL_ADDITIONS:
            self.write(path, f"Reviewed fixture {path}")
        self.write(intake.CI_SCOPE_PATH, "Reviewed Build 100 source guard\n")
        self.control = self.commit("Fixture reviewed controls")
        self.checkout(self.stable)
        self.control_parent = self.merge(self.control)
        self.checkout(self.engineering)
        self.candidate = self.merge(self.control)
        self.intake = {
            "control_head": self.control, "control_tree": self.tree(self.control),
            "control_parent": self.control_parent, "candidate": self.candidate,
            "candidate_tree": self.tree(self.candidate),
            "evidence": {
                lane: {"source": self.candidate, "tree": self.tree(self.candidate),
                       "run": 101 if lane == "focused" else 102, "attempt": 1,
                       "job": 200 + i, "artifact": 300 + i, "sha256": str(i) * 64}
                for i, lane in enumerate(intake.LANES, 1)
            },
        }
        pins = patch.multiple(
            intake, STABLE_MAIN=self.stable, STABLE_TREE=self.tree(self.stable),
            ENGINEERING_FORK=self.fork, ENGINEERING_HEAD=self.engineering,
            ENGINEERING_TREE=self.tree(self.engineering),
        )
        pins.start()
        self.addCleanup(pins.stop)

        self.checkout(self.control_parent)
        self.rehearsal_record = self.record("rehearsal", self.control_parent)
        self.rehearsal = self.record_commit(chain.REHEARSAL_MARKER, self.rehearsal_record)
        self.release_merge = self.merge(self.candidate)
        self.signing_record = self.record("production", self.release_merge, rehearsal=self.rehearsal,
                                          rehearsal_tree=self.tree(self.rehearsal))
        self.signing = self.record_commit(chain.SIGNING_MARKER, self.signing_record)
        self.manifest_record = self.record("stable-candidate", self.signing, source=self.release_merge,
                                           source_tree=self.tree(self.release_merge))
        self.manifest = self.record_commit(chain.MANIFEST, self.manifest_record)
        self.publication = self.record_commit(chain.PUBLICATION_MARKER, self.manifest + "\n")
        self.stages = {
            stage: self.pin(commit) for stage, commit in zip(
                chain.STAGES, (self.rehearsal, self.release_merge, self.signing, self.manifest, self.publication),
                strict=True,
            )
        }

    def git(self, *arguments):
        return subprocess.check_output(["git", "-c", "core.hooksPath=/dev/null", "-C", str(self.repo),
                                        *arguments], text=True).strip()

    def write(self, name, content):
        path = self.repo / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
        return path

    def commit(self, message):
        self.git("add", "-A")
        self.git("commit", "--quiet", "-m", message)
        return self.git("rev-parse", "HEAD")

    def checkout(self, commit):
        self.git("checkout", "--quiet", "--detach", "--force", commit)

    def merge(self, commit):
        self.git("merge", "--quiet", "--no-ff", commit, "-m", "Fixture merge")
        return self.git("rev-parse", "HEAD")

    def tree(self, commit):
        return self.git("rev-parse", f"{commit}^{{tree}}")

    def pin(self, commit):
        return {"commit": commit, "tree": self.tree(commit)}

    def record(self, mode, parent, **anchors):
        return {
            "schema": 1, "mode": mode, "version": "2.1.0", "version_code": 100,
            "main_parent": parent, "main_parent_tree": self.tree(parent),
            "candidate": self.candidate, "candidate_tree": self.tree(self.candidate), **anchors,
        }

    def record_commit(self, name, record):
        self.write(name, json.dumps(record) if isinstance(record, dict) else record)
        return self.commit("Fixture release record")

    def prefix_with(self, stage, replacement):
        pins = {name: self.stages[name] for name in chain.STAGES[:chain.STAGES.index(stage)]}
        pins[stage] = self.pin(replacement)
        return pins

    def test_each_contiguous_prefix_is_read_only_and_plan_only(self):
        for size in range(1, len(chain.STAGES) + 1):
            with self.subTest(size=size):
                selected = {name: self.stages[name] for name in chain.STAGES[:size]}
                result = chain.plan_chain(self.repo, self.intake, selected)
                self.assertEqual(result["decision"], "local_build100_chain_plan_only")
                self.assertEqual(list(result["stages"]), list(selected))
                self.assertEqual(result["candidate_tree"], self.tree(self.candidate))
                for stage in result["stages"].values():
                    self.assertEqual(self.git("show", f"{stage['commit']}:{intake.CI_SCOPE_PATH}"),
                                     "Reviewed Build 100 source guard")
        self.assertEqual(self.git("rev-parse", "HEAD"), self.publication)
        self.assertEqual(self.git("status", "--porcelain"), "")

    def test_rejects_stage_gaps_unexpected_stages_and_wrong_trees(self):
        for pins in ({}, {"signing": self.stages["signing"]},
                     {"rehearsal": self.stages["rehearsal"], "production": self.stages["signing"]}):
            with self.subTest(pins=pins), self.assertRaisesRegex(ValueError, "contiguous prefix"):
                chain.plan_chain(self.repo, self.intake, pins)
        with self.assertRaisesRegex(ValueError, "tree differs from its pin"):
            chain.plan_chain(self.repo, self.intake, {"rehearsal": dict(self.stages["rehearsal"], tree="f" * 40)})

    def test_same_tree_rehearsal_over_other_parent_is_rejected(self):
        forged = self.git("commit-tree", self.tree(self.rehearsal), "-p", self.control, "-m", "Other parent")
        with self.assertRaisesRegex(ValueError, "rehearsal has the wrong ordered parents"):
            chain.plan_chain(self.repo, self.intake, self.prefix_with("rehearsal", forged))

    def test_rehearsal_rejects_unexpected_tree_paths_and_executable_record(self):
        self.checkout(self.control_parent)
        marker = self.write(chain.REHEARSAL_MARKER, json.dumps(self.rehearsal_record))
        marker.chmod(0o755)
        executable = self.commit("Wrong marker mode")
        with self.assertRaisesRegex(ValueError, "regular 100644"):
            chain.plan_chain(self.repo, self.intake, self.prefix_with("rehearsal", executable))
        self.checkout(self.rehearsal)
        self.write("app.txt", "Invalid application edit")
        edited = self.git("commit-tree", self._write_current_tree(), "-p", self.control_parent,
                          "-m", "Wrong rehearsal tree")
        with self.assertRaisesRegex(ValueError, "rehearsal must add only"):
            chain.plan_chain(self.repo, self.intake, self.prefix_with("rehearsal", edited))

    def test_same_tree_reversed_or_squash_merge_is_rejected(self):
        for parents in ((self.candidate, self.rehearsal), (self.rehearsal,)):
            args = [arg for parent in parents for arg in ("-p", parent)]
            forged = self.git("commit-tree", self.tree(self.release_merge), *args, "-m", "Wrong merge")
            with self.subTest(parents=parents), self.assertRaisesRegex(ValueError, "merge has the wrong ordered parents"):
                chain.plan_chain(self.repo, self.intake, self.prefix_with("merge", forged))

    def test_merge_rejects_candidate_edit_and_replaced_rehearsal_record(self):
        changes = (
            ("app.txt", "Unauthorized merge change", "merge must add only"),
            (intake.CI_SCOPE_PATH, "Unauthorized source guard change", "merge must add only"),
            (chain.REHEARSAL_MARKER, "Replaced marker", "replaced the exact rehearsal record"),
        )
        for path, content, error in changes:
            self.checkout(self.release_merge)
            self.write(path, content)
            forged = self.git("commit-tree", self._write_current_tree(), "-p", self.rehearsal,
                              "-p", self.candidate, "-m", "Wrong merge tree")
            with self.subTest(path=path), self.assertRaisesRegex(ValueError, error):
                chain.plan_chain(self.repo, self.intake, self.prefix_with("merge", forged))

    def _write_current_tree(self):
        self.git("add", "-A")
        return self.git("write-tree")

    def test_records_reject_wrong_mode_prior_sha_and_prior_tree(self):
        stages = (
            ("rehearsal", self.control_parent, chain.REHEARSAL_MARKER, self.rehearsal_record),
            ("signing", self.release_merge, chain.SIGNING_MARKER, self.signing_record),
            ("manifest", self.signing, chain.MANIFEST, self.manifest_record),
        )
        for stage, parent, path, record in stages:
            for name, altered in (("mode", "other"), ("main_parent", "1" * 40), ("main_parent_tree", "2" * 40)):
                self.checkout(parent)
                forged = self.record_commit(path, {**record, name: altered})
                with self.subTest(stage=stage, name=name), self.assertRaisesRegex(ValueError, "does not bind"):
                    chain.plan_chain(self.repo, self.intake, self.prefix_with(stage, forged))

    def test_records_reject_duplicates_and_boolean_schema(self):
        for content, error in (
            (json.dumps(self.rehearsal_record).replace('{"schema": 1', '{"schema": 1, "schema": 1', 1),
             "Duplicate field"),
            (dict(self.rehearsal_record, schema=True), "does not bind"),
        ):
            self.checkout(self.control_parent)
            forged = self.record_commit(chain.REHEARSAL_MARKER, content)
            with self.assertRaisesRegex(ValueError, error):
                chain.plan_chain(self.repo, self.intake, self.prefix_with("rehearsal", forged))

    def test_later_stages_each_require_only_their_designated_addition(self):
        records = (
            ("signing", self.release_merge, chain.SIGNING_MARKER, self.signing_record),
            ("manifest", self.signing, chain.MANIFEST, self.manifest_record),
            ("publication", self.manifest, chain.PUBLICATION_MARKER, self.manifest + "\n"),
        )
        for stage, parent, path, record in records:
            self.checkout(parent)
            self.write("app.txt", "Invalid extra edit")
            forged = self.record_commit(path, record)
            with self.subTest(stage=stage), self.assertRaisesRegex(ValueError, f"{stage} must add only"):
                chain.plan_chain(self.repo, self.intake, self.prefix_with(stage, forged))

    def test_publication_record_requires_exact_manifest_pointer_and_final_lf(self):
        for content in (self.signing + "\n", self.manifest, self.manifest + "\n\n"):
            self.checkout(self.manifest)
            forged = self.record_commit(chain.PUBLICATION_MARKER, content)
            with self.assertRaisesRegex(ValueError, "point exactly to its manifest parent"):
                chain.plan_chain(self.repo, self.intake, self.prefix_with("publication", forged))


if __name__ == "__main__":
    unittest.main()
