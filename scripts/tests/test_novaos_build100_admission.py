from copy import deepcopy
from datetime import datetime, timedelta, timezone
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
RUN_START = datetime(2026, 12, 6, 12, tzinfo=timezone.utc)

AUTHORS = ("chatgpt:controls-author", "chatgpt:candidate-author")
AUDIT_KINDS = ("controls", "candidate")


def github_account(user_id, login):
    return {"id": user_id, "login": login, "type": "User", "url": f"https://api.github.com/users/{login}"}


OWNER = github_account(16270479, "traynor1987")


def stamp(seconds):
    return (RUN_START + timedelta(seconds=seconds)).isoformat().replace("+00:00", "Z")


def get_observation(url, status, response, seconds):
    return {"method": "GET", "url": url, "status": status, "response": response, "observed_at": stamp(seconds)}


def repository():
    return {"id": admission.REPO_ID, "full_name": baseline.REPOSITORY}


def pr_record(identity, head, merged, author):
    number = identity["number"]
    return {
        "number": number,
        "snapshot": {
            "id": identity["id"],
            "number": number,
            "url": f"{admission.API}/pulls/{number}",
            "user": author,
            "draft": not merged,
            "created_at": stamp(-300 if merged else -190),
            "updated_at": stamp(-100),
            "closed_at": stamp(-200) if merged else None,
            "merged_at": stamp(-200) if merged else None,
            "merged": merged,
            "state": "closed" if merged else "open",
            "merge_commit_sha": CONTROL_PARENT if merged else "6" * 40,
            "merged_by": deepcopy(OWNER) if merged else None,
            "head": {"sha": head, "ref": identity["head_ref"], "repo": repository()},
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
                "run": {"id": pins[lane]["run"], "created_at": stamp(-180), "run_started_at": stamp(-170)},
                "job": {"id": pins[lane]["job"], "completed_at": stamp(-110)},
                "artifact": {"id": pins[lane]["artifact"], "size_in_bytes": len(data)},
                "upload_log": f"{lane} upload",
            }
        ci.update(
            latest_focused=dict(ci["focused"]["run"], updated_at=stamp(-120)),
            latest_full=dict(ci["full"]["run"], updated_at=stamp(-65)), attempt_history={"focused": [], "full": []},
            run_inventory={"captured_at": stamp(-60), "focused": {}, "full": {}},
            focused_artifact_inventory={
                "url": f"{admission.API}/actions/runs/{pins['focused']['run']}/artifacts",
                "per_page": 100, "total_count": 1, "artifacts": [ci["focused"]["artifact"]],
            },
            effective_jobs={"total_count": 3}, prerequisite_job_id=450,
            effective_debug_job_id=451, prerequisite_log="focused prerequisite witness",
            effective_debug_upload_log="effective debug upgrade witness",
        )
        self.record = {
            "schema": 6,
            "intake": {
                "control_head": CONTROL_HEAD, "control_tree": CONTROL_TREE, "control_parent": CONTROL_PARENT,
                "candidate": SOURCE, "candidate_tree": TREE, "evidence": pins,
            },
            "ci": ci,
            "baseline": {
                "latest_release": get_observation(baseline.LATEST_RELEASE_URL, 200, {}, 19),
                "baseline_tag_ref": get_observation(baseline.BASELINE_TAG_URL, 200, {}, 18),
                "candidate_tag_ref": get_observation(baseline.CANDIDATE_TAG_URL, 404, {"message": "Not Found"}, 21),
            },
        }
        self.marker_pin = {"commit": MARKER, "tree": MARKER_TREE}
        self.pr_identities = {"controls": admission.CONTROL_PR,
                              "candidate": {"id": 219, "number": 107, "head_ref": admission.BRANCH}}
        self.initial = {
            "observed_at": stamp(10),
            "pull_requests": {
                "control": pr_record(self.pr_identities["controls"], CONTROL_HEAD, True, github_account(10, "control-author")),
                "production": pr_record(self.pr_identities["candidate"], SOURCE, False, github_account(11, "production-author")),
            },
            "run": {
                "id": RUN_ID, "url": f"{admission.API}/actions/runs/{RUN_ID}",
                "repository": repository(), "head_repository": repository(),
                "head_sha": MARKER, "head_commit": {"id": MARKER, "tree_id": MARKER_TREE},
                "head_branch": "main", "event": "push", "run_attempt": 1, "path": PROTECTED_PATH,
                "workflow_id": 479, "status": "in_progress", "conclusion": None,
                "created_at": stamp(-1), "run_started_at": stamp(0), "updated_at": stamp(1),
                "actor": deepcopy(OWNER), "triggering_actor": deepcopy(OWNER),
            },
            "main_ref": {"ref": "refs/heads/main", "url": f"{admission.API}/git/refs/heads/main",
                         "object": {"type": "commit", "sha": MARKER, "url": f"{admission.API}/git/commits/{MARKER}"}},
        }
        self.recheck = deepcopy(self.initial)
        self.recheck["observed_at"] = stamp(25)
        self.observations = {
            "schema": 6,
            "bundle_sha256": "",
            "initial": self.initial,
            "recheck": self.recheck,
            "rehearsal": {
                "pin": self.marker_pin,
                "current_run_id": RUN_ID,
                "event": {
                    "ref": "refs/heads/main", "before": CONTROL_PARENT, "after": MARKER,
                    "repository": repository(), "sender": deepcopy(OWNER), "created": False, "forced": False, "deleted": False,
                    "head_commit": {"id": MARKER, "message": ""},
                },
            },
        }
        self.rehearsal = self.observations["rehearsal"]

        clock = self.use_patch(admission, "datetime", wraps=datetime)
        clock.now.return_value = RUN_START + timedelta(seconds=120)
        self.plan = self.use_patch(admission, "plan_intake", side_effect=self.synthetic_intake)
        self.chain = self.use_patch(admission, "plan_chain", return_value={"stages": {"rehearsal": self.marker_pin}})
        self.use_patch(admission, "controls_digest", return_value=CONTROL_DIGEST)
        self.commit_times = {CONTROL_HEAD: -230, CONTROL_PARENT: -200, MARKER: -2}
        self.git = self.use_patch(admission, "git", side_effect=self.local_commit_metadata)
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
                "facts": dict(facts, author_ids=sorted(authors), base=base, head=head, tree=tree, diff_sha256=diff,
                              pull_request=deepcopy(self.pr_identities[kind])),
                "reviewer_id": reviewer, "report_sha256": sha256(report).hexdigest(),
                "verdict": "findings_resolved",
            }
            task_serial = "a" if kind == "controls" else "b"
            self.tasks[kind] = {
                "schema": 2, "kind": "separate_read_only_review",
                "task_url": f"https://chatgpt.com/c/{task_serial * 8}-1234-45ab-89ef-{'d' * 12}",
                "reviewer_id": reviewer, "implementation_author_ids": [author],
                "verdict": "findings_resolved", "completed_at": stamp(-220 if kind == "controls" else -40),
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

    def local_commit_metadata(self, repo, *args):
        self.assertEqual(repo, self.root)
        self.assertEqual(args[:2], ("show", "-s"))
        if args[2] == "--format=%ct":
            value = RUN_START + timedelta(seconds=self.commit_times[args[3]])
            return f"{int(value.timestamp())}\n".encode()
        self.assertEqual(args[2], "--format=%B")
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
        self.assertEqual(self.ci.call_args.kwargs["latest_focused"]["id"], 410)
        self.assertEqual(self.ci.call_args.kwargs["attempt_history"], {"focused": [], "full": []})
        self.assertEqual(self.ci.call_args.kwargs["run_inventory"]["captured_at"], stamp(-60))
        inventory = self.ci.call_args.kwargs["focused_artifact_inventory"]
        self.assertEqual(inventory, self.record["ci"]["focused_artifact_inventory"])
        self.assertEqual(inventory["artifacts"], [self.ci.call_args.kwargs["focused"].artifact])
        self.runtime.assert_called_once_with(self.root, full.archive, SOURCE, TREE, full.pin.sha256)
        self.baseline_metadata.assert_called_once_with({}, {})
        self.baseline_files.assert_called_once_with(self.root / "baseline", self.tools)

    def test_accepts_github_run_path_suffix_and_ref_object_metadata(self):
        for snapshot in (self.initial, self.recheck):
            snapshot["run"]["path"] += "@refs/heads/main"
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
        self.record["schema"] = 5
        with self.assertRaises(ValueError):
            self.verify()
        self.record["schema"] = 6
        self.record["pull_requests"] = self.initial["pull_requests"]
        with self.assertRaises(ValueError):
            self.verify()
        del self.record["pull_requests"]
        self.observations["schema"] = 5
        with self.assertRaises(ValueError):
            self.verify()
        self.ci.assert_not_called()

    def test_rejects_missing_focused_artifact_inventory_even_if_the_audit_is_repinned(self):
        del self.record["ci"]["focused_artifact_inventory"]
        self.receipts["candidate"]["facts"]["ci_bundle_sha256"] = self.ci_digest()
        self.write_audits()
        with self.assertRaisesRegex(ValueError, "Unexpected CI evidence fields"):
            self.verify()
        self.ci.assert_not_called()

    def test_rejects_wrong_merge_owner_stale_heads_and_wrong_base(self):
        prs = self.initial["pull_requests"]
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

    def test_controls_pr_identity_and_production_pr_choice_are_pinned(self):
        for capture in (self.initial, self.recheck):
            capture["pull_requests"]["control"]["snapshot"]["id"] = 5566
        with self.assertRaisesRegex(ValueError, "Wrong reviewed controls PR identity"):
            self.verify()
        for capture in (self.initial, self.recheck):
            capture["pull_requests"]["control"]["snapshot"]["id"] = admission.CONTROL_PR["id"]
            production = capture["pull_requests"]["production"]
            production["number"] = 108
            production["snapshot"].update(id=220, number=108, url=f"{admission.API}/pulls/108")
        with self.assertRaisesRegex(ValueError, "candidate audit facts differ"):
            self.verify()
        self.ci.assert_not_called()

    def test_requires_two_same_invocation_captures_and_ordering(self):
        missing = self.observations.pop("recheck")
        with self.assertRaisesRegex(ValueError, "Unexpected owner observations fields"):
            self.verify()
        self.observations["recheck"] = missing
        for observed_at, error in ((stamp(-50), "current run window"), (stamp(170), "current run window"),
                                   (self.initial["observed_at"], "must follow the initial capture")):
            with self.subTest(observed_at=observed_at), self.assertRaisesRegex(ValueError, error):
                self.recheck["observed_at"] = observed_at
                self.verify()
        self.ci.assert_not_called()

    def test_recheck_rejects_moved_and_partial_pr_data(self):
        snapshot = self.recheck["pull_requests"]["production"]["snapshot"]
        snapshot["draft"] = False
        with self.assertRaisesRegex(ValueError, "Pull request observations moved"):
            self.verify()
        snapshot["draft"] = True
        del snapshot["merged_at"]
        with self.assertRaisesRegex(ValueError, "Production PR must be open"):
            self.verify()
        self.ci.assert_not_called()

    def test_recheck_rejects_a_different_run_and_missing_head_tree(self):
        run = self.recheck["run"]
        run.update(id=RUN_ID + 1, url=f"{admission.API}/actions/runs/{RUN_ID + 1}")
        with self.assertRaisesRegex(ValueError, "exact first-attempt owner workflow"):
            self.verify()
        run.update(id=RUN_ID, url=f"{admission.API}/actions/runs/{RUN_ID}")
        run["head_commit"].pop("tree_id")
        with self.assertRaisesRegex(ValueError, "exact first-attempt owner workflow"):
            self.verify()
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
        event, run, ref = self.rehearsal["event"], self.initial["run"], self.initial["main_ref"]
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

    def test_allows_commit_and_task_in_the_same_git_timestamp_second(self):
        self.tasks["controls"]["completed_at"] = stamp(-199.75)
        self.tasks["candidate"]["completed_at"] = stamp(-1.75)
        for capture in (self.initial, self.recheck):
            capture["pull_requests"]["production"]["snapshot"]["created_at"] = stamp(-180)
        self.write_audits()
        self.assertEqual(self.verify()["release_authority"], "none")

    def test_rejects_controls_task_before_reviewed_head_or_after_owner_acceptance(self):
        for seconds in (-231, -199):
            with self.subTest(seconds=seconds):
                self.tasks["controls"]["completed_at"] = stamp(seconds)
                self.write_audits()
                with self.assertRaisesRegex(ValueError, "Controls audit and authenticated merge"):
                    self.verify()
        self.ci.assert_not_called()

    def test_rejects_controls_merge_reordered_with_acceptance_or_production_pr_opening(self):
        self.commit_times[CONTROL_PARENT] = -199
        with self.assertRaisesRegex(ValueError, "Controls audit and authenticated merge"):
            self.verify()
        self.commit_times[CONTROL_PARENT] = -200
        for capture in (self.initial, self.recheck):
            capture["pull_requests"]["production"]["snapshot"]["created_at"] = stamp(-201)
        with self.assertRaisesRegex(ValueError, "Controls audit and authenticated merge"):
            self.verify()
        self.ci.assert_not_called()

    def test_rejects_selected_run_or_attempt_that_predates_the_production_pr(self):
        ci = self.record["ci"]
        for lane, run in (("focused", ci["latest_focused"]), ("full", ci["latest_full"]), ("debug", ci["debug"]["run"])):
            with self.subTest(lane=lane):
                run["created_at"] = stamp(-191)
                self.receipts["candidate"]["facts"]["ci_bundle_sha256"] = self.ci_digest()
                self.write_audits()
                with self.assertRaisesRegex(ValueError, f"Selected {lane} CI must run after"):
                    self.verify()
                run["created_at"] = stamp(-180)
        self.runtime.assert_not_called()

    def test_rejects_inventory_capture_before_terminal_ci_or_after_candidate_review(self):
        inventory = self.record["ci"]["run_inventory"]
        for seconds, error in ((-66, "Selected full CI.*before inventory"), (-39.5, "Candidate audit must follow")):
            with self.subTest(seconds=seconds):
                inventory["captured_at"] = stamp(seconds)
                self.receipts["candidate"]["facts"]["ci_bundle_sha256"] = self.ci_digest()
                self.write_audits()
                with self.assertRaisesRegex(ValueError, error):
                    self.verify()
        self.runtime.assert_not_called()

    def test_rejects_audit_after_marker_or_marker_after_run_start(self):
        self.tasks["candidate"]["completed_at"] = stamp(-1)
        self.write_audits()
        with self.assertRaisesRegex(ValueError, "Candidate audit must precede"):
            self.verify()
        self.tasks["candidate"]["completed_at"] = stamp(-40)
        self.write_audits()
        self.commit_times[MARKER] = 1
        with self.assertRaisesRegex(ValueError, "Candidate audit must precede"):
            self.verify()
        self.ci.assert_not_called()

    def test_rejects_noncanonical_audit_timestamp_or_legacy_task_schema(self):
        task = self.tasks["controls"]
        completed_at = task["completed_at"]
        for value in (completed_at.replace("Z", "+00:00"), "2026-02-30T00:00:00Z", "2026-01-01T00:00:00.0000001Z"):
            with self.subTest(value=value):
                task["completed_at"] = value
                self.write_audits()
                with self.assertRaisesRegex(ValueError, "UTC timestamp for controls audit task completion"):
                    self.verify()
        task["completed_at"] = completed_at
        task["schema"] = 1
        self.write_audits()
        with self.assertRaisesRegex(ValueError, "Wrong controls task schema"):
            self.verify()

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

    def test_rejects_each_release_observation_outside_the_same_run_capture_window(self):
        for observation in self.record["baseline"].values():
            original = observation["observed_at"]
            for observed_at in (stamp(9), stamp(26)):
                with self.subTest(url=observation["url"], observed_at=observed_at):
                    observation["observed_at"] = observed_at
                    with self.assertRaisesRegex(ValueError, "within the owner capture window"):
                        self.verify()
            observation["observed_at"] = original
        self.baseline_files.assert_not_called()

    def test_rejects_a_tag_list_or_a_lookup_with_no_timestamp(self):
        baseline_record = self.record["baseline"]
        absence = baseline_record.pop("candidate_tag_ref")
        baseline_record["candidate_tag_refs"] = []
        with self.assertRaisesRegex(ValueError, "Unexpected Build 99 baseline fields"):
            self.verify()
        del baseline_record["candidate_tag_refs"]
        baseline_record["candidate_tag_ref"] = absence
        del baseline_record["baseline_tag_ref"]["observed_at"]
        with self.assertRaisesRegex(ValueError, "exact Build 99 tag endpoint GET observation"):
            self.verify()
        self.baseline_files.assert_not_called()

    def test_rejects_existing_candidate_tag_and_linked_archive(self):
        candidate_ref = self.record["baseline"]["candidate_tag_ref"]
        original = candidate_ref.copy()
        candidate_ref.update(status=200, response={"ref": f"refs/tags/{baseline.CANDIDATE_TAG}"})
        with self.assertRaisesRegex(ValueError, "exact Build 100 tag endpoint GET observation with HTTP 404"):
            self.verify()
        self.baseline_files.assert_not_called()
        self.record["baseline"]["candidate_tag_ref"] = original
        digest = self.record["intake"]["evidence"]["focused"]["sha256"]
        path = self.archives / f"{digest}.zip"
        redirected = self.archives / "redirected.zip"
        path.rename(redirected)
        path.symlink_to(redirected)
        with self.assertRaisesRegex(ValueError, "Missing or wrong-sized local focused archive"):
            self.verify()


if __name__ == "__main__":
    unittest.main()
