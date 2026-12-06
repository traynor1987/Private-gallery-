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
STABLE_MAIN = "f" * 40
MARKER = "1" * 40
MARKER_TREE = "2" * 40
CONTROL_DIGEST = "3" * 64
CONTROL_DIFF = "4" * 64
CANDIDATE_DIFF = "5" * 64
RUN_ID = 480
PROTECTED_PATH = ".github/workflows/novaos-build100-protected.yml"

OWNER = {"id": 16270479, "login": "traynor1987", "type": "User"}
AUTHORS = ("chatgpt:controls-author", "chatgpt:candidate-author")
AUDIT_KINDS = ("controls", "candidate")


def github_account(user_id, login):
    return {"id": user_id, "login": login, "type": "User"}


def repository():
    return {"id": admission.REPO_ID, "full_name": baseline.REPOSITORY}


def pr_record(number, head, branch, merged, author):
    return {
        "number": number,
        "snapshot": {
            "number": number,
            "url": f"{admission.API}/pulls/{number}",
            "user": author,
            "merged": merged,
            "state": "closed" if merged else "open",
            "merge_commit_sha": CONTROL_PARENT if merged else None,
            "merged_by": deepcopy(OWNER) if merged else None,
            "head": {"sha": head, "ref": branch, "repo": repository()},
            "base": {"sha": STABLE_MAIN if merged else CONTROL_PARENT, "ref": "main", "repo": repository()},
        },
    }


class AdmissionBundleTest(unittest.TestCase):
    """Exercise exact bindings with synthetic observations and mocked external evidence."""

    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.bundle = self.root / "bundle.json"
        self.observations_file = self.root / "owner-observations.json"
        self.tools = self.root / "tools"
        self.archives = self.root / "archives"
        self.audit = self.root / "audit"
        for directory in (self.archives, self.audit, self.root / "baseline"):
            directory.mkdir()

        pins, ci = {}, {}
        for index, lane in enumerate(admission.LANES):
            data = f"Bytes for mocked {lane} archive verifier".encode()
            digest = sha256(data).hexdigest()
            (self.archives / f"{digest}.zip").write_bytes(data)
            pins[lane] = {
                "source": SOURCE, "tree": TREE, "run": 410 + (lane != "focused"), "attempt": 1,
                "job": 420 + index, "artifact": 430 + index, "sha256": digest,
            }
            ci[lane] = {
                "run": {"id": pins[lane]["run"]},
                "job": {"id": pins[lane]["job"]},
                "artifact": {"id": pins[lane]["artifact"], "size_in_bytes": len(data)},
                "upload_log": f"{lane} upload",
            }
        ci.update(
            latest_full={"id": 411}, effective_jobs={"total_count": 3}, prerequisite_job_id=450,
            effective_debug_job_id=451, prerequisite_log="focused prerequisite witness",
            effective_debug_upload_log="effective debug upgrade witness",
        )
        self.record = {
            "schema": 2,
            "intake": {
                "control_head": CONTROL_HEAD, "control_tree": CONTROL_TREE, "control_parent": CONTROL_PARENT,
                "candidate": SOURCE, "candidate_tree": TREE, "evidence": pins,
            },
            "ci": ci,
            "baseline": {"release": {}, "tag_ref": {}, "candidate_tag_refs": []},
        }
        self.marker_pin = {"commit": MARKER, "tree": MARKER_TREE}
        self.observations = {
            "schema": 2,
            "bundle_sha256": "",
            "pull_requests": {
                "control": pr_record(105, CONTROL_HEAD, "review/build100-control", True,
                                     github_account(10, "control-author")),
                "production": pr_record(107, SOURCE, admission.BRANCH, False,
                                        github_account(11, "production-author")),
            },
            "rehearsal": {
                "pin": self.marker_pin,
                "current_run_id": RUN_ID,
                "event": {
                    "ref": "refs/heads/main", "before": CONTROL_PARENT, "after": MARKER,
                    "sender": deepcopy(OWNER), "created": False, "forced": False,
                    "head_commit": {"id": MARKER, "message": ""},
                },
                "run": {
                    "id": RUN_ID, "repository": repository(), "head_sha": MARKER, "head_branch": "main",
                    "event": "push", "run_attempt": 1, "path": PROTECTED_PATH,
                    "actor": deepcopy(OWNER), "triggering_actor": deepcopy(OWNER),
                },
                "main_ref": {"ref": "refs/heads/main", "object": {"type": "commit", "sha": MARKER}},
            },
        }
        self.rehearsal = self.observations["rehearsal"]

        self.plan = self.use_patch(admission, "plan_intake", side_effect=self.synthetic_intake)
        self.chain = self.use_patch(admission, "plan_chain", return_value={"stages": {"rehearsal": self.marker_pin}})
        self.use_patch(admission, "controls_digest", return_value=CONTROL_DIGEST)
        self.git = self.use_patch(admission, "git", side_effect=self.local_commit_message)
        self.diff = self.use_patch(admission.manual_audit, "diff_sha256", side_effect=self.local_diff_digest)
        self.use_patch(admission.manual_audit, "commit_tree", side_effect=lambda repo, head: {
            CONTROL_HEAD: CONTROL_TREE, SOURCE: TREE,
        }[head])
        self.ci = self.use_patch(admission, "verify_candidate_evidence", return_value={"full": {"android_cases": 1335}})
        self.runtime = self.use_patch(admission, "verify_runtime_evidence", return_value={"decision": "PASS"})
        self.baseline_metadata = self.use_patch(admission.baseline, "verify_baseline_release")
        self.baseline_files = self.use_patch(admission.baseline, "verify_baseline_assets", return_value=baseline.BASELINE_SHA256)

        facts = {
            "repository_id": admission.REPO_ID,
            "version_code": baseline.CANDIDATE_CODE,
            "owner_id": f"github:{OWNER['id']}",
            "controls_sha256": CONTROL_DIGEST,
        }
        self.receipts = {}
        self.tasks = {}
        for kind, base, head, tree, diff, author in (
            ("controls", STABLE_MAIN, CONTROL_HEAD, CONTROL_TREE, CONTROL_DIFF, AUTHORS[0]),
            ("candidate", CONTROL_PARENT, SOURCE, TREE, CANDIDATE_DIFF, AUTHORS[1]),
        ):
            reviewer = f"chatgpt:{kind}-reviewer"
            report = f"Findings resolved after a read-only {kind} review.\n".encode()
            (self.audit / f"{kind}-report.md").write_bytes(report)
            authors = [AUTHORS[0], "github:10"] if kind == "controls" else [*AUTHORS, "github:10", "github:11"]
            self.receipts[kind] = {
                "schema": 1, "kind": kind,
                "facts": dict(facts, author_ids=sorted(authors), base=base, head=head, tree=tree, diff_sha256=diff),
                "reviewer_id": reviewer, "report_sha256": sha256(report).hexdigest(),
                "verdict": "findings_resolved",
            }
            task_serial = "a" if kind == "controls" else "b"
            self.tasks[kind] = {
                "schema": 1, "kind": "separate_read_only_review",
                "task_url": f"https://chatgpt.com/c/{task_serial * 8}-1234-45ab-89ef-{'d' * 12}",
                "reviewer_id": reviewer, "implementation_author_ids": [author],
                "verdict": "findings_resolved",
            }
        self.receipts["candidate"]["facts"].update(
            ci=deepcopy(pins), ci_bundle_sha256=self.ci_digest(),
        )
        self.write_audits()

    def use_patch(self, module, name, **kwargs):
        patcher = patch.object(module, name, **kwargs)
        self.addCleanup(patcher.stop)
        return patcher.start()

    @staticmethod
    def synthetic_intake(repo, manifest):
        verify_evidence_identities(manifest["evidence"], manifest["candidate"], manifest["candidate_tree"])
        keys = ("candidate", "candidate_tree", "control_head", "control_tree", "control_parent")
        return {key: manifest[key] for key in keys} | {
            "decision": "local_intake_plan_only", "stable_main": STABLE_MAIN,
            "control_paths": ["scripts/novaos_build100_admission.py"],
            "evidence_identities": manifest["evidence"],
        }

    @staticmethod
    def local_diff_digest(repo, base, head):
        return {(STABLE_MAIN, CONTROL_HEAD): CONTROL_DIFF, (CONTROL_PARENT, SOURCE): CANDIDATE_DIFF}[base, head]

    def local_commit_message(self, repo, *args):
        self.assertEqual(repo, self.root)
        self.assertEqual(args[:3], ("show", "-s", "--format=%B"))
        message = {CONTROL_PARENT: self.control_message, MARKER: self.marker_message}[args[3]]
        return (message + "\n").encode()

    @staticmethod
    def write(path, data):
        path.write_bytes(data)
        return sha256(data).hexdigest()

    def ci_digest(self):
        return sha256(admission.manual_audit.canonical_json(self.record["ci"])).hexdigest()

    def write_audits(self, *, paired_receipts=True, paired_tasks=True):
        self.audit_pins = {}
        for kind in AUDIT_KINDS:
            receipt = self.receipts[kind]
            if kind == "candidate" and paired_receipts:
                receipt["controls_receipt_sha256"] = self.audit_pins["controls_receipt_sha256"]
            receipt_sha = self.write(self.audit / f"{kind}.json", admission.manual_audit.canonical_json(receipt))
            self.audit_pins[f"{kind}_receipt_sha256"] = receipt_sha
            task = self.tasks[kind]
            if paired_tasks:
                task["receipt_sha256"] = receipt_sha
            self.audit_pins[f"{kind}_task_sha256"] = self.write(
                self.audit / f"{kind}-task.json", admission.manual_audit.canonical_json(task),
            )
        control_pins = {key: value for key, value in self.audit_pins.items() if key.startswith("controls_")}
        self.control_message = admission.acceptance_message("controls", control_pins)
        self.marker_message = admission.acceptance_message("rehearsal", self.audit_pins | {"ci_bundle_sha256": self.ci_digest()})
        self.rehearsal["event"]["head_commit"]["message"] = self.marker_message

    def verify(self, *, unpinned_bundle=False, unpinned_observations=False, linked_bundle=True):
        bundle_digest = self.write(self.bundle, json.dumps(self.record, indent=2).encode())
        self.observations["bundle_sha256"] = bundle_digest if linked_bundle else "0" * 64
        observations_digest = self.write(self.observations_file, json.dumps(self.observations, indent=2).encode())
        return admission.verify_admission(
            self.root, self.bundle, "0" * 64 if unpinned_bundle else bundle_digest,
            self.tools, self.observations_file, "0" * 64 if unpinned_observations else observations_digest,
        )

    def test_binds_review_packet_ci_runtime_and_baseline_without_release_authority(self):
        result = self.verify()
        self.assertEqual(result["decision"], "offline_admission_review_only")
        self.assertEqual(result["review_custody"], "owner_observations_and_original_task_still_require_verification")
        self.assertEqual(result["release_authority"], "none")
        self.assertEqual(result["reviewer_origin"], "unverified")
        self.assertEqual(result["review_pins"], self.audit_pins)
        self.plan.assert_called_once_with(self.root, self.record["intake"])
        self.chain.assert_called_once_with(self.root, self.record["intake"], {"rehearsal": self.marker_pin})
        self.diff.assert_any_call(self.root, STABLE_MAIN, CONTROL_HEAD)
        self.diff.assert_any_call(self.root, CONTROL_PARENT, SOURCE)
        self.assertEqual(self.diff.call_count, 2)
        self.assertEqual(self.ci.call_args.args, (SOURCE, TREE))
        full = self.ci.call_args.kwargs["full"]
        self.assertEqual(full.pin.artifact, self.record["intake"]["evidence"]["full"]["artifact"])
        self.assertEqual(self.ci.call_args.kwargs["effective_debug_upload_log"], "effective debug upgrade witness")
        self.runtime.assert_called_once_with(self.root, full.archive, SOURCE, TREE, full.pin.sha256)
        self.baseline_metadata.assert_called_once_with({}, {})
        self.baseline_files.assert_called_once_with(self.root / "baseline", self.tools)

    def test_accepts_github_run_path_suffix_and_ref_object_metadata(self):
        self.rehearsal["run"]["path"] += "@refs/heads/main"
        live = self.rehearsal["main_ref"]["object"]
        live["url"] = f"{admission.API}/git/commits/{live['sha']}"
        self.assertEqual(self.verify()["release_authority"], "none")

    def test_rejects_missing_or_mismatched_observation_pins(self):
        for options in ({"unpinned_bundle": True}, {"unpinned_observations": True}, {"linked_bundle": False}):
            with self.subTest(options=options), self.assertRaises(ValueError):
                self.verify(**options)
        bundle_digest = sha256(self.bundle.read_bytes()).hexdigest()
        with self.assertRaises(ValueError):
            admission.verify_admission(self.root, self.bundle, bundle_digest, self.tools, self.bundle, bundle_digest)
        self.ci.assert_not_called()

    def test_rejects_obsolete_schemas_and_bundle_supplied_pr_claims(self):
        self.record["schema"] = 1
        with self.assertRaises(ValueError):
            self.verify()
        self.record["schema"] = 2
        self.record["pull_requests"] = self.observations["pull_requests"]
        with self.assertRaises(ValueError):
            self.verify()
        del self.record["pull_requests"]
        self.observations["schema"] = 1
        with self.assertRaises(ValueError):
            self.verify()
        self.ci.assert_not_called()

    def test_rejects_wrong_merge_owner_stale_heads_and_wrong_base(self):
        prs = self.observations["pull_requests"]
        for name, key, bad in (
            ("control", "merged_by", github_account(3, OWNER["login"])),
            ("control", "merged_by", github_account(OWNER["id"], "different-owner")),
            ("control", "merge_commit_sha", CONTROL_HEAD),
            ("control", "head", {"sha": STABLE_MAIN, "ref": "review/build100-control", "repo": repository()}),
            ("production", "base", {"sha": STABLE_MAIN, "ref": "main", "repo": repository()}),
            ("production", "head", {"sha": CONTROL_HEAD, "ref": admission.BRANCH, "repo": repository()}),
            ("production", "state", "closed"),
        ):
            snapshot = prs[name]["snapshot"]
            good = snapshot[key]
            with self.subTest(name=name, key=key, bad=bad), self.assertRaises(ValueError):
                snapshot[key] = bad
                self.verify()
            snapshot[key] = good
        self.ci.assert_not_called()

    def test_rejects_stale_source_even_with_recomputed_audit_hashes(self):
        for field, value in (("head", CONTROL_HEAD), ("tree", CONTROL_TREE), ("diff_sha256", CONTROL_DIFF)):
            facts = self.receipts["candidate"]["facts"]
            previous = facts[field]
            facts[field] = value
            self.write_audits()
            with self.subTest(field=field), self.assertRaisesRegex(ValueError, "(?i)facts"):
                self.verify()
            facts[field] = previous
        self.ci.assert_not_called()

    def test_rejects_changed_receipt_report_or_missing_task(self):
        for name in ("controls.json", "candidate-report.md", "candidate-task.json"):
            path = self.audit / name
            original = path.read_bytes()
            if name.endswith("-task.json"):
                path.unlink()
            else:
                path.write_bytes(original + b"changed")
            with self.subTest(path=name), self.assertRaises((ValueError, OSError)):
                self.verify()
            path.write_bytes(original)
        self.ci.assert_not_called()

    def test_rejects_owner_author_and_synthetic_reviewers_even_when_task_and_receipt_match(self):
        for reviewer in (f"github:{OWNER['id']}", "github:10", AUTHORS[1], "fixture:placeholder"):
            with self.subTest(reviewer=reviewer):
                self.tasks["controls"]["reviewer_id"] = reviewer
                self.receipts["controls"]["reviewer_id"] = reviewer
                self.write_audits()
                with self.assertRaises(ValueError):
                    self.verify()
        self.ci.assert_not_called()

    def test_rejects_owner_task_that_disagrees_with_the_review_receipt(self):
        self.tasks["candidate"]["reviewer_id"] = f"github:{OWNER['id']}"
        self.write_audits()
        with self.assertRaises(ValueError):
            self.verify()
        self.ci.assert_not_called()

    def test_rejects_rehashed_task_or_candidate_from_another_review(self):
        self.tasks["candidate"]["receipt_sha256"] = self.audit_pins["controls_receipt_sha256"]
        self.write_audits(paired_tasks=False)
        with self.assertRaises(ValueError):
            self.verify()
        self.receipts["candidate"]["controls_receipt_sha256"] = "0" * 64
        self.write_audits(paired_receipts=False)
        with self.assertRaises(ValueError):
            self.verify()
        self.ci.assert_not_called()

    def test_rejects_untrusted_or_wrong_owner_event_run_and_main_ref(self):
        event, run, ref = (self.rehearsal[key] for key in ("event", "run", "main_ref"))
        for record, key, bad in (
            (event, "sender", {}),
            (event, "sender", github_account(3, OWNER["login"])),
            (event, "sender", github_account(OWNER["id"], "other")),
            (event, "ref", "refs/heads/other"),
            (event, "before", STABLE_MAIN),
            (event, "after", CONTROL_PARENT),
            (event, "created", True),
            (event, "forced", True),
            (run, "actor", github_account(3, OWNER["login"])),
            (run, "triggering_actor", github_account(3, OWNER["login"])),
            (run, "repository", {"id": 3, "full_name": baseline.REPOSITORY}),
            (run, "head_sha", CONTROL_PARENT),
            (run, "head_branch", admission.BRANCH),
            (run, "event", "workflow_dispatch"),
            (run, "run_attempt", 2),
            (run, "path", PROTECTED_PATH + "@refs/heads/other"),
            (run, "path", ".github/workflows/novaos-build100-publication.yml"),
            (run, "id", RUN_ID + 1),
            (ref, "object", {"type": "commit", "sha": CONTROL_PARENT}),
            (ref, "object", {"type": "tag", "sha": MARKER}),
            (ref, "ref", f"refs/tags/{baseline.CANDIDATE_TAG}"),
        ):
            good = record[key]
            with self.subTest(key=key, bad=bad), self.assertRaises(ValueError):
                record[key] = bad
                self.verify()
            record[key] = good
        self.ci.assert_not_called()

    def test_rejects_wrong_owner_commit_message_or_git_chain(self):
        real = deepcopy(self.rehearsal["event"]["head_commit"])
        self.rehearsal["event"]["head_commit"]["message"] = "Rehearsal approved"
        with self.assertRaises(ValueError):
            self.verify()
        self.rehearsal["event"]["head_commit"] = real
        marker = self.marker_message
        self.marker_message = self.control_message
        with self.assertRaises(ValueError):
            self.verify()
        self.marker_message = marker
        control_message = self.control_message
        self.control_message = "Controls acknowledged"
        with self.assertRaises(ValueError):
            self.verify()
        self.control_message = control_message
        self.chain.side_effect = ValueError("rehearsal has the wrong ordered parents")
        with self.assertRaisesRegex(ValueError, "wrong ordered parents"):
            self.verify()
        self.ci.assert_not_called()

    def test_rejects_archives_already_seen_on_engineering_source(self):
        self.record["intake"]["evidence"]["full"]["artifact"] = next(iter(ENGINEERING_EVIDENCE_IDS["artifact"]))
        with self.assertRaisesRegex(ValueError, "reuses an engineering-only"):
            self.verify()
        self.ci.assert_not_called()

    def test_rejects_changed_ci_snapshot_and_requires_raw_runtime_result(self):
        self.record["ci"]["effective_debug_upload_log"] = "replaced upload witness"
        with self.assertRaises(ValueError):
            self.verify()
        self.ci.assert_not_called()
        self.record["ci"]["effective_debug_upload_log"] = "effective debug upgrade witness"
        self.runtime.side_effect = ValueError("missing raw runtime evidence")
        with self.assertRaisesRegex(ValueError, "missing raw runtime evidence"):
            self.verify()
        self.baseline_files.assert_not_called()

    def test_rejects_existing_candidate_tag_and_linked_archive(self):
        self.record["baseline"]["candidate_tag_refs"] = [{"ref": f"refs/tags/{baseline.CANDIDATE_TAG}"}]
        with self.assertRaisesRegex(ValueError, "exact release tag is unused"):
            self.verify()
        self.baseline_files.assert_not_called()
        self.record["baseline"]["candidate_tag_refs"] = []
        digest = self.record["intake"]["evidence"]["focused"]["sha256"]
        path = self.archives / f"{digest}.zip"
        redirected = self.archives / "redirected.zip"
        path.rename(redirected)
        path.symlink_to(redirected)
        with self.assertRaisesRegex(ValueError, "Missing or wrong-sized local focused archive"):
            self.verify()


if __name__ == "__main__":
    unittest.main()
