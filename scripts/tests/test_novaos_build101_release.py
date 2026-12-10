import base64
import copy
from datetime import datetime, timezone
from hashlib import sha1, sha256
from io import BytesIO
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock, patch
from zipfile import ZipFile

from collect_novaos_whats_up_pr_first import canonical
from novaos_build100_admission import REPO_ID
from novaos_build100_evidence import ArtifactPin
from novaos_build100_intake import git
from novaos_build101_admission import (
    AUDIT_SCOPE, BINDINGS, EVIDENCE_PATH, LANES, POLICY_PATH, SIGNER_ENVIRONMENT_SECRET_NAMES, STATIC_BINDINGS, TEMPLATE_PATH,
    check_single_push, compare_companion, load_evidence_plan, preflight, protected_controls, verify_audit, verify_rehearsal,
)
from novaos_build101_receipts import PHASES, artifact, latest_job, paged_items, verified_run, verify_upgrade
from novaos_build101_release_assets import BASELINE_CODE, BASELINE_SHA256, CODE, REPOSITORY
from novaos_build101_upgrade import fixture_sources
from novaos_release_dispatch import BRANCH, MARKERS, OWNER_ID, OWNER_LOGIN, PRODUCTION, REF, REHEARSAL, WORKFLOW, marker
from rehearse_in_app_update85 import CERTIFICATE, PACKAGE, UPGRADE_IDENTITIES

ROOT = Path(__file__).resolve().parents[2]
COMMIT = "a" * 40
TREE = "b" * 40
DIGEST = "e" * 64
APK = "a" * 64
TEST = "b" * 64
COMPILED = "c" * 64
TIMESTAMP = "2026-12-01T10:00:00Z"
RULESET_REVISIONS = {"updates": {"id": 11, "updated_at": "2026-12-01T09:43:10.845+00:00"},
                     "history": {"id": 12, "updated_at": "2026-12-01T09:43:01.719+00:00"}}
OWNER = {"id": OWNER_ID, "login": OWNER_LOGIN, "type": "User"}
AUTHORITY = {"stage": REHEARSAL, "controls": COMMIT, "controls_tree": TREE, "tree": TREE, "intent_sha256": DIGEST,
             "security_evidence_sha256": "1" * 64, "technical_audit_sha256": "2" * 64, "owner_id": OWNER_ID,
             "pull_request": 121, "pull_request_id": 1211, "source": COMMIT, "run_id": 81, "workflow_id": 71,
             "owner_commit": "0" * 40, "owner_tree": "1" * 40}


def completed_job(attempt=1, conclusion="success"):
    return {"id": 91 + attempt, "run_id": 81, "run_attempt": attempt, "head_sha": COMMIT, "head_branch": BRANCH,
            "name": "Review receipts", "status": "completed", "conclusion": conclusion,
            "started_at": f"2026-12-10T12:0{attempt}:00Z", "completed_at": f"2026-12-10T12:0{attempt}:30Z",
            "steps": [{"name": "Upload", "status": "completed", "conclusion": conclusion}]}


class API:
    def __init__(self, endpoints, downloads=None):
        self.endpoints = endpoints
        self.downloads = downloads or {}

    def get(self, endpoint, **query):
        return copy.deepcopy(self.endpoints[endpoint])

    def download(self, endpoint, limit):
        return self.downloads[endpoint]


def inventory(field, *items):
    return {"total_count": len(items), field: list(items)}


class OwnerApprovalTests(unittest.TestCase):
    def test_first_push_can_use_github_registration_without_a_default_branch_workflow(self):
        repository = {"full_name": REPOSITORY, "id": REPO_ID}
        run = {"id": 81, "workflow_id": 71, "path": WORKFLOW, "head_sha": COMMIT,
               "head_commit": {"tree_id": TREE}, "head_branch": BRANCH, "event": "push", "status": "in_progress",
               "repository": repository, "head_repository": repository}
        registration = {"id": 71, "path": WORKFLOW, "state": "active"}
        api = API({"actions/runs/81": run, "actions/workflows/71": registration})
        self.assertEqual(verified_run(api, 81, None, WORKFLOW, COMMIT, TREE, BRANCH, "push", running=True), run)
        registration["path"] = ".github/workflows/other.yml"
        with self.assertRaisesRegex(ValueError, "workflow registration"):
            verified_run(api, 81, None, WORKFLOW, COMMIT, TREE, BRANCH, "push", running=True)

    def test_duplicate_marker_push_run_is_rejected(self):
        current = {"id": 81, "head_sha": COMMIT, "run_attempt": 1, "actor": OWNER, "triggering_actor": OWNER}
        endpoint = "actions/workflows/71/runs"
        check_single_push(API({endpoint: inventory("workflow_runs", current)}), current, 71)
        duplicate = {**current, "id": 82}
        with self.assertRaisesRegex(ValueError, "replayed"):
            check_single_push(API({endpoint: inventory("workflow_runs", current, duplicate)}), current, 71)

    def test_same_run_cannot_approve_rehearsal_and_production(self):
        current = {"id": 81, "workflow_id": 71, "created_at": "2026-12-02T10:00:00Z"}
        rehearsal = {"id": 81, "updated_at": TIMESTAMP}
        previous = {"stage": REHEARSAL, "parent": COMMIT, "owner_commit": COMMIT, "owner_tree": TREE}
        with patch("novaos_build101_admission.verified_run", return_value=rehearsal), \
             patch("novaos_build101_admission.marker", return_value=previous):
            with self.assertRaisesRegex(ValueError, "distinct owner"):
                verify_rehearsal(Mock(), ROOT, {**AUTHORITY, "rehearsal_run": 81}, current, {"parent": COMMIT}, {}, TIMESTAMP)

    def test_owner_merge_requires_completed_rehearsal_and_precedes_production_push(self):
        completed = "2026-12-02T09:00:00Z"
        approved = "2026-12-02T10:00:00Z"
        current = {"id": 82, "workflow_id": 71, "created_at": approved}
        rehearsal = {"id": 81, "updated_at": completed}
        previous = {"stage": REHEARSAL, "parent": COMMIT, "owner_commit": COMMIT, "owner_tree": TREE}
        for merged_at in ("2026-12-02T08:59:59Z", completed, "2026-12-02T10:00:01Z"):
            with (
                self.subTest(merged_at=merged_at),
                patch("novaos_build101_admission.verified_run", return_value=rehearsal),
                patch("novaos_build101_admission.marker", return_value=previous),
                self.assertRaisesRegex(ValueError, "owner merge must follow"),
            ):
                verify_rehearsal(Mock(), ROOT, {**AUTHORITY, "rehearsal_run": 81},
                                 current, {"parent": COMMIT}, {}, merged_at)

    def test_owner_adds_one_plain_marker_per_stage_in_order(self):
        with TemporaryDirectory() as directory:
            repo = Path(directory)
            git(repo, "init", "-q")
            git(repo, "config", "user.name", "Release contract fixture")
            git(repo, "config", "user.email", "example@invalid.example")

            def commit():
                git(repo, "add", ".")
                git(repo, "commit", "-qm", "A normal GitHub file commit")
                return git(repo, "rev-parse", "HEAD").decode().strip()

            (repo / "control.txt").write_text("reviewed controls")
            controls = commit()
            approval = repo / MARKERS[REHEARSAL]
            approval.write_text("approve " + DIGEST + "\n")
            rehearsal = commit()
            early = marker(repo, rehearsal)
            self.assertEqual((early["stage"], early["parent"], early["intent_sha256"]), (REHEARSAL, controls, DIGEST))
            (repo / MARKERS[PRODUCTION]).write_text("approve " + "d" * 64)
            production = commit()
            self.assertEqual((marker(repo, production)["stage"], marker(repo, production)["parent"]), (PRODUCTION, rehearsal))
            approval.write_text("approve " + "b" * 64 + "\n")
            changed = commit()
            with self.assertRaisesRegex(ValueError, "exactly one new approval"):
                marker(repo, changed)

    def test_runtime_reads_effective_rules_without_admin_bypass_metadata(self):
        rules = [{"ruleset_id": identity, "type": kind, "ruleset_source_type": "Repository", "ruleset_source": REPOSITORY}
                 for identity, kind in ((11, "update"), (12, "deletion"), (12, "non_fast_forward"))]
        branch = BRANCH.replace("/", "%2F")
        access = {"protected_branches": False, "custom_branch_policies": True}
        api = API({f"branches/{branch}": {"name": BRANCH, "protected": True, "commit": {"sha": COMMIT}},
                   f"rules/branches/{branch}": rules})
        policy = {"controls_rulesets": RULESET_REVISIONS, "signer_environment": "signing",
                  "publication_environment": "publication"}
        for revision in RULESET_REVISIONS.values():
            api.endpoints[f"rulesets/{revision['id']}"] = {
                **revision, "target": "branch", "enforcement": "active", "source": REPOSITORY,
                "source_type": "Repository", "conditions": {"ref_name": {"include": [REF], "exclude": []}},
            }
        for env, names in (("signing", [BRANCH]),
                           ("publication", [BRANCH, "release-controls/novaos-build100", "main"])):
            api.endpoints[f"environments/{env}"] = {"name": env, "can_admins_bypass": False, "deployment_branch_policy": access,
                                                   "protection_rules": [{"type": "branch_policy"}]}
            api.endpoints[f"environments/{env}/deployment-branch-policies"] = inventory(
                "branch_policies", *({"id": i, "name": name, "type": "branch"} for i, name in enumerate(names, 1)))
        protected_controls(api, policy, COMMIT)
        signer_policies = api.endpoints["environments/signing/deployment-branch-policies"]
        api.endpoints["environments/signing/deployment-branch-policies"] = inventory(
            "branch_policies", *signer_policies["branch_policies"],
            {"id": 2, "name": "release-controls/novaos-build100", "type": "branch"})
        with self.assertRaisesRegex(ValueError, "Unexpected deployable refs for signing"):
            protected_controls(api, policy, COMMIT)
        api.endpoints["environments/signing/deployment-branch-policies"] = signer_policies
        api.endpoints["rulesets/11"]["updated_at"] = "2026-12-01T09:43:11.845+00:00"
        with self.assertRaisesRegex(ValueError, "ruleset revision"):
            protected_controls(api, policy, COMMIT)
        api.endpoints["rulesets/11"]["updated_at"] = RULESET_REVISIONS["updates"]["updated_at"]
        rules[0]["parameters"] = {"update_allows_fetch_and_merge": True}
        with self.assertRaisesRegex(ValueError, "Effective branch protection"):
            protected_controls(api, policy, COMMIT)


class AuditTests(unittest.TestCase):
    def setUp(self):
        self.authority = dict(AUTHORITY)
        self.before = datetime(2026, 12, 2, tzinfo=timezone.utc)
        self.policy = {"controls_rulesets": RULESET_REVISIONS}
        self.report = {"schema": 1, "kind": "build101-independent-ai-technical-audit", "verdict": "PASS",
                       "main_base": COMMIT, "activation_policy_sha256": DIGEST, "blocking_findings": [],
                       "checks": dict.fromkeys(AUDIT_SCOPE, "PASS"), "findings": ["Reviewed exact release inputs and authority."],
                       "task_url": "https://chatgpt.com/c/e458c20a-2987-4b46-b8d7-84ffc1cff2a8", "performed_read_only": True,
                       "completed_at": TIMESTAMP, "out_of_band_custody": {"verified_at": TIMESTAMP, "repository_id": REPO_ID,
                           "branch": BRANCH, "active_rulesets": self.policy["controls_rulesets"],
                           "update_bypass_actors": [{"actor_id": OWNER_ID, "actor_type": "User", "bypass_mode": "always"}],
                           "history_bypass_actors": [], "settings_snapshot_sha256": DIGEST,
                           "signer_environment_secret_names": SIGNER_ENVIRONMENT_SECRET_NAMES.copy(),
                           "repository_signer_secret_names": []},
                       **{key: self.authority[key] for key in STATIC_BINDINGS}}
        self.set_report()

    def set_report(self):
        raw = canonical(self.report).encode()
        self.blob = sha1(f"blob {len(raw)}\0".encode() + raw, usedforsecurity=False).hexdigest()
        self.endpoint = f"git/blobs/{self.blob}"
        self.authority["technical_audit_sha256"] = sha256(raw).hexdigest()
        self.api = API({self.endpoint: {"encoding": "base64", "sha": self.blob, "size": len(raw),
                                       "content": base64.b64encode(raw).decode()}})

    def verify(self):
        return verify_audit(self.api, self.authority, self.policy, DIGEST, COMMIT, self.blob, self.before)

    def test_owner_accepts_exact_independent_ai_audit_without_a_second_github_account(self):
        self.assertEqual(self.verify()["task_url"], self.report["task_url"])
        self.authority["tree"] = COMMIT
        with self.assertRaisesRegex(ValueError, "tested release bindings"):
            self.verify()

    def test_audit_must_cover_read_only_scope_and_predate_owner_action(self):
        self.report["performed_read_only"] = False
        self.set_report()
        with self.assertRaisesRegex(ValueError, "separate read-only AI task"):
            self.verify()
        self.report["performed_read_only"] = True
        self.report["completed_at"] = "2026-12-03T10:00:00Z"
        self.set_report()
        with self.assertRaisesRegex(ValueError, "separate read-only AI task"):
            self.verify()

    def test_edited_audit_bytes_do_not_match_the_owner_approval(self):
        original_digest = self.authority["technical_audit_sha256"]
        self.report["findings"].append("Different report adopted without an owner approval.")
        self.set_report()
        self.authority["technical_audit_sha256"] = original_digest
        with self.assertRaisesRegex(ValueError, "changed independent technical audit"):
            self.verify()

    def test_missing_gate_or_blocker_cannot_be_accepted_as_passing_audit(self):
        self.report["checks"].pop("signer_custody")
        self.set_report()
        with self.assertRaisesRegex(ValueError, "covering the release controls"):
            self.verify()

    def test_alternate_ruleset_bypass_cannot_pass_independent_custody_check(self):
        self.report["out_of_band_custody"]["update_bypass_actors"][0]["bypass_mode"] = "pull_request"
        self.set_report()
        with self.assertRaisesRegex(ValueError, "exact bypass configuration"):
            self.verify()

    def test_audit_rejects_missing_environment_secret_and_both_repository_secret_name_sets(self):
        for field, names in (
            ("signer_environment_secret_names", SIGNER_ENVIRONMENT_SECRET_NAMES[1:]),
            ("repository_signer_secret_names", ["PRIVATE_GALLERY_SIGNING_KEYSTORE_BASE64"]),
            ("repository_signer_secret_names", ["NOVAOS_BUILD101_SIGNING_KEYSTORE_BASE64"]),
        ):
            with self.subTest(field=field, names=names):
                self.setUp()
                self.report["out_of_band_custody"][field] = names
                self.set_report()
                with self.assertRaisesRegex(ValueError, "no repository fallback"):
                    self.verify()


class ReceiptTests(unittest.TestCase):
    def setUp(self):
        def installed(code):
            return {"app_sha256": BASELINE_SHA256 if code == BASELINE_CODE else APK, "instrumentation_sha256": TEST,
                    "version_code": code}

        authority_fields = ("stage", "run_id", "tree", "controls", "controls_tree", "owner_id", "intent_sha256",
                            "security_evidence_sha256", "technical_audit_sha256", "owner_commit", "owner_tree")
        self.receipt = {**{key: AUTHORITY[key] for key in authority_fields}, "schema": 1, "result": "PASS",
                        "source": COMMIT, "audit": {}, "certificate_sha256": CERTIFICATE, "baseline_sha256": BASELINE_SHA256,
                        "candidate_sha256": APK, "instrumentation_sha256": TEST, "compiled_fixture_sha256": COMPILED,
                        "signing_inputs": {"unsigned_apk_sha256": DIGEST, "compiled_fixture_sha256": COMPILED,
                                           "signed_apk_sha256": APK, "signed_fixture_sha256": TEST},
                        "packaging": {"tor": True, "ocr": True, "backup_exclusions": True}, "rehearsal": None,
                        "updater": {"schema": 1, "baseline_code": BASELINE_CODE, "candidate_code": CODE, "installed_code": CODE,
                                    "result": "PASS", "source": COMMIT, "apk_sha256": APK, "transport": "controlled-loopback",
                                    "baseline_application": "authentic-unmodified", "discovery": "PASS",
                                    "download_and_verification": "PASS", "android_installer": "confirmed",
                                    "live_github_discovery": "requires_postpublication_confirmation"},
                        "phases": {key: {"test": f"{PACKAGE}.upgrade.UpgradeFixtureTest#{method}", "before": installed(code),
                                         "after": installed(code), "transcript_sha256": DIGEST} for key, (method, code) in PHASES.items()},
                        "downgrade": "INSTALL_FAILED_VERSION_DOWNGRADE", "after_downgrade": installed(CODE)}

    def verify(self):
        return verify_upgrade(self.receipt, AUTHORITY, run_id=81, source=COMMIT, stage=REHEARSAL)

    def test_exact_original_key_build_100_to_101_populated_receipt(self):
        self.assertEqual(self.verify(), APK)
        self.assertEqual(UPGRADE_IDENTITIES[CODE], (BASELINE_CODE, "2.1.1"))

    def test_signed_output_must_match_the_prepared_upgrade_bytes(self):
        self.receipt["signing_inputs"]["signed_apk_sha256"] = DIGEST
        with self.assertRaisesRegex(ValueError, "prepared unsigned and exact original-key signed APKs"):
            self.verify()

    def test_wrong_certificate_or_extra_rehearsal_payload_is_rejected(self):
        self.receipt["certificate_sha256"] = DIGEST
        with self.assertRaisesRegex(ValueError, "original certificate"):
            self.verify()
        self.receipt["certificate_sha256"] = CERTIFICATE
        self.receipt["extra_payload"] = "not a receipt"
        with self.assertRaisesRegex(ValueError, "authorization"):
            self.verify()

    def test_wrong_updater_route_or_missing_phase_is_rejected(self):
        self.receipt["updater"]["baseline_code"] = 99
        with self.assertRaisesRegex(ValueError, "authentic Build 100"):
            self.verify()
        self.receipt["updater"]["baseline_code"] = BASELINE_CODE
        del self.receipt["phases"]["after_restart"]
        with self.assertRaisesRegex(ValueError, "Missing populated"):
            self.verify()

    def test_receipt_must_match_installed_bytes_before_and_after_restart(self):
        self.receipt["phases"]["after_restart"]["after"]["app_sha256"] = BASELINE_SHA256
        with self.assertRaisesRegex(ValueError, "installed bytes"):
            self.verify()

    def test_fixture_generated_from_published_build_100_source(self):
        sources = fixture_sources(ROOT)
        fixture = next(raw for name, raw in sources.items() if name.endswith("UpgradeFixtureTest.kt"))
        self.assertIn(b"baselineCode == 100 && candidateCode == 101", fixture)
        self.assertIn(b"v2.1.1/", fixture)
        self.assertIn(b"verifySelectedDefaultHome", fixture)
        self.assertIn(b"prepareInAppUpdate", fixture)
        self.assertNotIn(b"uk.co.traynor.privategallery.hiddenprototype", fixture)


class CompanionTests(unittest.TestCase):
    def test_raw_companion_receipt_must_share_security_run_and_prepared_inputs(self):
        shared = {key: DIGEST for key in (*BINDINGS, "plan_sha256")}
        shared["run_id"] = 81
        for lane in ("final_four", "focused_companion", "focused_comparison"):
            receipt = {**shared, "attempt": 3}
            compare_companion(receipt, shared, 81, 3, lane)
            for field in ("plan_sha256", "instrumentation_sha256", "toolchain_sha256", "run_id", "attempt"):
                with self.subTest(lane=lane, field=field), self.assertRaisesRegex(ValueError, "exact security run"):
                    compare_companion({**receipt, field: "different"}, shared, 81, 3, lane)

    def test_audited_plan_must_bind_all_three_distinct_companion_jobs(self):
        evidence = {"schema": 1, "source": COMMIT, "tree": TREE, "main_base": COMMIT}
        for index, lane in enumerate(sorted(LANES), 1):
            evidence[lane] = {"workflow_id": 71, "workflow": ".github/workflows/test.yml", "workflow_sha256": DIGEST,
                              "branch": "review/novaos-build101-security", "run": 81, "job": index, "attempt": 1,
                              "id": 100 + index, "sha256": DIGEST, "job_name": lane, "artifact_name": lane,
                              "upload_step": "Retain", "required_steps": ["Verify", "Retain"]}

        def load():
            raw = canonical(evidence).encode()
            return load_evidence_plan(raw, {**AUTHORITY, "security_evidence_sha256": sha256(raw).hexdigest()})

        self.assertEqual(load(), evidence)
        evidence["focused_companion"]["run"] += 1
        with self.assertRaisesRegex(ValueError, "authenticated security run"):
            load()
        del evidence["focused_companion"]
        with self.assertRaisesRegex(ValueError, "evidence plan fields"):
            load()


class ArtifactTests(unittest.TestCase):
    def test_complete_paged_catalog_and_duplicate_rejection(self):
        rows = [{"id": identity} for identity in range(1, 102)]
        api = Mock()
        api.get.side_effect = [{"total_count": 101, "artifacts": rows[:100]},
                               {"total_count": 101, "artifacts": rows[100:]}]
        self.assertEqual(paged_items(api, "artifacts", "artifacts"), rows)
        api.get.side_effect = [{"total_count": 101, "artifacts": rows[:100]}, {"total_count": 101, "artifacts": [rows[0]]}]
        with self.assertRaisesRegex(ValueError, "duplicate identity"):
            paged_items(api, "artifacts", "artifacts")

    def test_failed_latest_attempt_blocks_previous_success(self):
        run = {"id": 81, "run_attempt": 2, "head_sha": COMMIT, "head_branch": BRANCH}
        api = API({"actions/runs/81/attempts/1/jobs": inventory("jobs", completed_job()),
                   "actions/runs/81/attempts/2/jobs": inventory("jobs", completed_job(2, "failure"))})
        with self.assertRaisesRegex(ValueError, "failed Actions job"):
            latest_job(api, run, "Review receipts", {"Upload"})

    def test_relisted_upload_keeps_original_job_and_attempt(self):
        run = {"id": 81, "run_attempt": 2, "head_sha": COMMIT, "head_branch": BRANCH}
        original = completed_job()
        relisted = dict(original, id=103, run_attempt=2)
        api = API({"actions/runs/81/attempts/1/jobs": inventory("jobs", original),
                   "actions/runs/81/attempts/2/jobs": inventory("jobs", relisted)})
        self.assertEqual(latest_job(api, run, "Review receipts", {"Upload"}), original)

    def verify_archive(self, members):
        buffer = BytesIO()
        with ZipFile(buffer, "w") as archive:
            for name in members:
                archive.writestr(name, "synthetic receipt")
        raw = buffer.getvalue()
        digest = sha256(raw).hexdigest()
        run = {"id": 81, "run_attempt": 1, "head_sha": COMMIT, "head_branch": BRANCH}
        item = {"id": 90, "name": "rehearsal", "expired": False, "digest": f"sha256:{digest}", "size_in_bytes": len(raw),
                "workflow_run": {"id": 81, "head_sha": COMMIT, "head_branch": BRANCH,
                                 "head_repository_id": REPO_ID, "repository_id": REPO_ID}}
        api = API({"actions/runs/81/artifacts": inventory("artifacts", item), "actions/artifacts/90": item,
                   "actions/runs/81": run}, {"actions/artifacts/90/zip": raw, "actions/jobs/92/logs": b""})
        pin = ArtifactPin(81, 1, 92, 90, digest)
        with patch("novaos_build101_receipts.verify_upload_log") as log:
            result = artifact(api, run, completed_job(), pin, "rehearsal", "Upload", {"receipt.json"}, 4096, exact_catalog=True)
        log.assert_called_once()
        return result

    def test_rehearsal_artifact_only_contains_authenticated_receipt(self):
        self.assertEqual(self.verify_archive(["receipt.json"]), {"receipt.json": b"synthetic receipt"})
        for extra in ("candidate.apk", "../escaped.apk"):
            with self.subTest(extra=extra), self.assertRaisesRegex(ValueError, "Unexpected contents"):
                self.verify_archive(["receipt.json", extra])

    def test_dormant_or_exact_staged_workflow_has_one_protected_signing_step(self):
        workflow, policy, evidence = (ROOT / path for path in (WORKFLOW, POLICY_PATH, EVIDENCE_PATH))
        self.assertEqual([path.exists() for path in (workflow, policy, evidence)], [workflow.exists()] * 3)
        template = (ROOT / TEMPLATE_PATH).read_text()
        if workflow.exists():
            self.assertEqual(workflow.read_bytes(), (ROOT / TEMPLATE_PATH).read_bytes())
            self.assertTrue(all(not (ROOT / path).exists() for path in MARKERS.values()))
        signing = template.split("name: Sign with the original production certificate", 1)[1].split("        run:", 1)[0]
        self.assertNotIn("secrets.PRIVATE_GALLERY_SIGNING_", template)
        for name in SIGNER_ENVIRONMENT_SECRET_NAMES:
            reference = "secrets." + name
            self.assertEqual(template.count(reference), 1)
            self.assertIn(reference, signing)
        self.assertIn("if: steps.authorize.outputs.authorized == 'true'", signing)
        self.assertIn("environment: novaos-build100-original-key-rehearsal", template)
        rehearsal_start = template.index("name: Retain only the populated rehearsal receipt")
        rehearsal_end = template.index("name: Stage verified production inputs")
        self.assertIn("path: ${{ runner.temp }}/novaos101-intake/receipt.json", template[rehearsal_start:rehearsal_end])
        self.assertIn("needs: [protected_upgrade, cleanup_transfer, authenticate_owner]", template)
        self.assertIn("if: needs.authenticate_owner.outputs.stage == 'production-release' && needs.protected_upgrade.result == 'success'", template)
        self.assertIn("branches: [release-controls/novaos-build101]", template)
        self.assertNotIn("workflow_dispatch", template)
        activation = template.split("  preflight:\n", 1)[1].split("  authenticate_owner:\n", 1)[0]
        self.assertIn("--preflight", activation)
        self.assertNotIn("environment:", activation)
        self.assertNotIn("secrets.", activation)
        self.assertIn("git ls-tree --name-only HEAD -- " + " ".join(MARKERS.values()), activation)
        self.assertIn("if: steps.route.outputs.owner_marker_present == 'false'", activation)
        authentication = template.split("  authenticate_owner:\n", 1)[1].split("  prepare_unsigned:\n", 1)[0]
        self.assertIn("needs: preflight", authentication)
        self.assertIn("needs.preflight.outputs.owner_marker_present == 'true'", authentication)

    def test_preflight_rejects_either_approval_marker_before_hosted_api_calls(self):
        for approval in MARKERS.values():
            with self.subTest(approval=approval), patch("novaos_build101_admission.git", return_value=COMMIT.encode()), \
                    patch("novaos_build101_admission.commit_tree", return_value=TREE), \
                    patch("novaos_build101_admission.tree_entries", return_value={approval: "blob"}):
                api = Mock()
                with self.assertRaisesRegex(ValueError, "before either owner approval marker"):
                    preflight(api, ROOT, 1)
                api.get.assert_not_called()


if __name__ == "__main__":
    unittest.main()
