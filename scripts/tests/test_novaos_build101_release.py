import copy
from datetime import datetime, timezone
from hashlib import sha256
from io import BytesIO
from pathlib import Path
import unittest
from unittest.mock import Mock, patch
from urllib.error import HTTPError
from zipfile import ZipFile

from collect_novaos_whats_up_pr_first import API as API_URL, canonical
from novaos_build100_admission import REPO_ID
from novaos_build100_evidence import ArtifactPin
from novaos_build101_admission import check_shards, check_single_dispatch, dispatch_title, verify_rehearsal
from novaos_build101_approval_use import PREFIX, approval_record, claim, verify_use
from novaos_build101_receipts import PHASES, artifact, latest_job, paged_items, verify_upgrade
from novaos_build101_release_assets import BASELINE_CODE, BASELINE_SHA256, BASELINE_SOURCE, CODE, REPOSITORY
from novaos_build101_upgrade import fixture_sources
from novaos_release_dispatch import BRANCH, OWNER_ID, OWNER_LOGIN, PRODUCTION, REHEARSAL, WORKFLOW
from novaos_release_review import bind_review, review_header, verify_review
from rehearse_in_app_update85 import CERTIFICATE, PACKAGE, UPGRADE_IDENTITIES

ROOT = Path(__file__).resolve().parents[2]
COMMIT = "a" * 40
TREE = "b" * 40
DIGEST = "e" * 64
APK = "a" * 64
TEST = "b" * 64
COMPILED = "c" * 64
TIMESTAMP = "2026-12-01T10:00:00Z"
OWNER = {"id": OWNER_ID, "login": OWNER_LOGIN, "type": "User"}
AUTHORITY = {"stage": REHEARSAL, "controls": COMMIT, "controls_tree": TREE, "tree": TREE, "intent_sha256": DIGEST,
             "security_evidence_sha256": "1" * 64, "technical_audit_sha256": "2" * 64, "owner_id": OWNER_ID,
             "pull_request": 121, "pull_request_id": 1211, "source": COMMIT, "run_id": 81, "workflow_id": 71,
             "review_id": 123, "release_version": "2.1.1", "version_code": CODE, "previous_version_code": BASELINE_CODE}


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
    def test_duplicate_digest_in_other_run_is_rejected(self):
        title = dispatch_title(REHEARSAL, DIGEST)
        current = {"id": 81, "head_sha": COMMIT, "display_title": title, "run_attempt": 1,
                   "actor": OWNER, "triggering_actor": OWNER}
        endpoint = "actions/workflows/71/runs"
        check_single_dispatch(API({endpoint: inventory("workflow_runs", current)}), current, 71, title)
        duplicate = {**current, "id": 82}
        with self.assertRaisesRegex(ValueError, "replayed"):
            check_single_dispatch(API({endpoint: inventory("workflow_runs", current, duplicate)}), current, 71, title)

    def test_same_run_cannot_approve_rehearsal_and_production(self):
        current = {"id": 81, "workflow_id": 71, "created_at": "2026-12-02T10:00:00Z"}
        rehearsal = {"id": 81, "updated_at": TIMESTAMP}
        with patch("novaos_build101_admission.verified_run", return_value=rehearsal):
            with self.assertRaisesRegex(ValueError, "distinct owner"):
                verify_rehearsal(Mock(), {**AUTHORITY, "rehearsal_run": 81}, current, {}, 11)

    def test_previous_rehearsal_must_finish_before_production_dispatch(self):
        current = {"id": 82, "workflow_id": 71, "created_at": TIMESTAMP}
        rehearsal = {"id": 81, "updated_at": "2026-12-02T10:00:00Z"}
        with patch("novaos_build101_admission.verified_run", return_value=rehearsal):
            with self.assertRaisesRegex(ValueError, "distinct owner"):
                verify_rehearsal(Mock(), {**AUTHORITY, "rehearsal_run": 81}, current, {}, 11)

    def immutable_api(self):
        record = approval_record(AUTHORITY)
        tag = PREFIX + DIGEST
        rule = {"id": 11, "target": "tag", "source": REPOSITORY, "enforcement": "active", "bypass_actors": [],
                "conditions": {"ref_name": {"include": [f"refs/tags/{PREFIX}*"], "exclude": []}},
                "rules": [{"type": "update"}, {"type": "deletion"}]}
        annotated = {"tag": tag, "sha": COMMIT, "message": canonical(record), "object": {"type": "commit", "sha": BASELINE_SOURCE}}
        return API({"rulesets/11": rule, f"git/ref/tags/{tag}": {"ref": f"refs/tags/{tag}", "object": {"type": "tag", "sha": COMMIT}},
                    f"git/tags/{COMMIT}": annotated})

    def test_approval_ref_is_create_only_and_same_run(self):
        api = self.immutable_api()
        with patch("novaos_build101_approval_use.post", side_effect=[{"sha": COMMIT}, {}]) as post:
            claim(api, AUTHORITY, 11)
        self.assertEqual([call.args[0] for call in post.call_args_list], ["git/tags", "git/refs"])
        verify_use(api, AUTHORITY, 11)
        with self.assertRaisesRegex(ValueError, "different owner dispatch"):
            verify_use(api, {**AUTHORITY, "run_id": 82}, 11)
        with self.assertRaisesRegex(ValueError, "different owner dispatch"):
            verify_use(api, {**AUTHORITY, "stage": PRODUCTION}, 11)

    def test_tag_bypass_blocks_approval_before_write(self):
        api = self.immutable_api()
        api.endpoints["rulesets/11"]["bypass_actors"] = [{"actor_id": OWNER_ID}]
        with patch("novaos_build101_approval_use.post") as post:
            with self.assertRaisesRegex(ValueError, "immutable"):
                claim(api, AUTHORITY, 11)
        post.assert_not_called()

    def test_github_ref_conflict_has_no_update_or_signer_authority(self):
        with patch("novaos_build101_approval_use.post", side_effect=[{"sha": COMMIT}, ValueError("HTTP 422")]) as post:
            with self.assertRaisesRegex(ValueError, "HTTP 422"):
                claim(self.immutable_api(), AUTHORITY, 11)
        self.assertEqual([call.args[0] for call in post.call_args_list], ["git/tags", "git/refs"])


    def test_successful_tag_creation_allows_bounded_absence_readback(self):
        api = self.immutable_api()
        failure = HTTPError("tag readback", 404, "Not Found", {}, None)
        get = api.get
        misses = iter([failure, failure, None])

        def read(endpoint, **query):
            if endpoint.startswith("git/ref/") and (error := next(misses, None)):
                raise error
            return get(endpoint, **query)

        with patch.object(api, "get", side_effect=read), patch("novaos_build101_approval_use.time.sleep") as wait:
            with patch("novaos_build101_approval_use.post", side_effect=[{"sha": COMMIT}, {}]) as post:
                claim(api, AUTHORITY, 11)
        self.assertEqual([call.args for call in wait.call_args_list], [(1,), (2,)])
        self.assertEqual(post.call_count, 2)

    def test_exhausted_or_forbidden_readback_does_not_repeat_writes(self):
        for status, waits in [(404, 3), (403, 0)]:
            with self.subTest(status=status), patch("novaos_build101_approval_use.time.sleep") as wait:
                api = self.immutable_api()
                rule = api.get("rulesets/11")
                error = HTTPError("tag readback", status, "Read failed", {}, None)
                with patch.object(api, "get", side_effect=[rule] * 2 + [error] * (waits + 1)):
                    with patch("novaos_build101_approval_use.post", side_effect=[{"sha": COMMIT}, {}]) as post:
                        with self.assertRaises(HTTPError):
                            claim(api, AUTHORITY, 11)
                self.assertEqual(wait.call_count, waits)
                self.assertEqual(post.call_count, 2)


class NativeReviewTests(unittest.TestCase):
    def setUp(self):
        self.authority = dict(AUTHORITY)
        self.before = datetime(2026, 12, 2, tzinfo=timezone.utc)
        self.evidence_completed = datetime(2026, 11, 30, tzinfo=timezone.utc)
        self.reviewer = {"id": 789, "login": "release-reviewer", "type": "User"}
        self.product_author = 456
        self.reviewers = [self.reviewer["id"]]
        self.endpoint = f"pulls/{self.authority['pull_request']}/reviews"
        self.review_endpoint = f"{self.endpoint}/{self.authority['review_id']}"
        self.review = {"id": self.authority["review_id"], "state": "APPROVED", "user": self.reviewer,
                       "submitted_at": TIMESTAMP, "commit_id": self.authority["source"],
                       "pull_request_url": f"{API_URL}/pulls/{self.authority['pull_request']}",
                       "body": review_header(self.authority, DIGEST, COMMIT) + "Reviewed exact inputs. No blockers."}
        self.authority["technical_audit_sha256"] = sha256(self.review["body"].encode()).hexdigest()
        self.api = API({self.review_endpoint: self.review, self.endpoint: [self.review]})

    def verify(self):
        return verify_review(self.api, self.authority, DIGEST, COMMIT, self.reviewers, self.product_author,
                             self.evidence_completed, self.before)

    def test_native_approval_pins_exact_inputs_and_review_body(self):
        self.assertEqual(self.verify(), {"review_id": self.review["id"], "reviewer_id": self.reviewer["id"],
                                         "submitted_at": TIMESTAMP, "sha256": self.authority["technical_audit_sha256"]})
        self.authority["tree"] = COMMIT
        with self.assertRaisesRegex(ValueError, "exact release bindings"):
            self.verify()

    def test_review_response_generates_the_canonical_intent_fields(self):
        keys = set(self.authority) - {"owner_id", "run_id", "workflow_id", "intent_sha256", "review_id", "technical_audit_sha256"}
        draft = {key: self.authority[key] for key in keys}
        intent = bind_review(draft, self.review, DIGEST, COMMIT)
        self.assertEqual(intent["schema"], 2)
        self.assertEqual(intent["review_id"], self.review["id"])
        self.assertEqual(intent["technical_audit_sha256"], self.authority["technical_audit_sha256"])
        self.review["pull_request_url"] = f"{API_URL}/pulls/100"
        with self.assertRaisesRegex(ValueError, "does not approve this product PR"):
            bind_review(draft, self.review, DIGEST, COMMIT)

    def test_reviewer_must_be_authorized_and_independent(self):
        aliases = [(self.reviewer["id"], []), (OWNER_ID, [OWNER_ID]), (self.product_author, [self.product_author])]
        for identity, reviewers in aliases:
            with self.subTest(identity=identity), self.assertRaisesRegex(ValueError, "authorized independent reviewer"):
                self.reviewers = reviewers
                self.reviewer["id"] = identity
                self.verify()

    def test_approval_must_cover_current_head_and_postdate_evidence(self):
        self.review["commit_id"] = TREE
        with self.assertRaisesRegex(ValueError, "exact product commit"):
            self.verify()
        self.review["commit_id"] = COMMIT
        for outside in ("2026-11-28T10:00:00Z", "2026-12-03T10:00:00Z"):
            with self.subTest(submitted=outside), self.assertRaisesRegex(ValueError, "follow verified CI"):
                self.review["submitted_at"] = outside
                self.verify()

    def test_new_decision_or_missing_review_blocks_prior_approval(self):
        for state in ("DISMISSED", "CHANGES_REQUESTED", "APPROVED"):
            with self.subTest(state=state), self.assertRaisesRegex(ValueError, "superseded"):
                self.api.endpoints[self.endpoint] = [self.review, {**self.review, "id": 124, "state": state}]
                self.verify()
        self.api.endpoints[self.endpoint] = []
        with self.assertRaisesRegex(ValueError, "missing"):
            self.verify()

    def test_later_comment_does_not_replace_the_approval(self):
        self.api.endpoints[self.endpoint].append({**self.review, "id": 124, "state": "COMMENTED"})
        self.assertEqual(self.verify()["review_id"], self.review["id"])

    def test_edit_after_owner_approval_is_rejected(self):
        self.review["body"] += " Changed after the owner approved."
        with self.assertRaisesRegex(ValueError, "differs from the owner approval"):
            self.verify()


class ShardAdmissionTests(unittest.TestCase):
    def test_historical_jvm_count_alone_does_not_admit_build_101(self):
        report = {f"{field}_sha256": DIGEST for field in (
            "plan", "baseline", "discovery", "app", "instrumentation", "toolchain")}
        for count in (799, 805):
            with self.subTest(count=count), self.assertRaisesRegex(ValueError, "JVM case inventory regressed"):
                check_shards(Mock(), {}, {**report, "jvm_cases": count}, {})


class ReceiptTests(unittest.TestCase):
    def setUp(self):
        def installed(code):
            return {"app_sha256": BASELINE_SHA256 if code == BASELINE_CODE else APK, "instrumentation_sha256": TEST,
                    "version_code": code}

        authority_fields = ("stage", "run_id", "tree", "controls", "controls_tree", "owner_id", "intent_sha256",
                            "security_evidence_sha256", "technical_audit_sha256")
        self.receipt = {**{key: AUTHORITY[key] for key in authority_fields}, "schema": 1, "result": "PASS",
                        "source": COMMIT, "audit": {}, "certificate_sha256": CERTIFICATE, "baseline_sha256": BASELINE_SHA256,
                        "candidate_sha256": APK, "instrumentation_sha256": TEST, "compiled_fixture_sha256": COMPILED,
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

    def test_template_is_unregistered_and_only_one_step_references_signing_secrets(self):
        self.assertFalse((ROOT / WORKFLOW).exists())
        self.assertFalse((ROOT / "docs/novaos2/release-controls/build101-active-policy.json").exists())
        template = (ROOT / "docs/novaos2/release-controls/build101-release.template.yml").read_text()
        self.assertEqual(template.count("secrets.PRIVATE_GALLERY_SIGNING_"), 4)
        rehearsal_start = template.index("name: Retain only the populated rehearsal receipt")
        rehearsal_end = template.index("name: Stage verified production inputs")
        self.assertIn("path: ${{ runner.temp }}/novaos101-intake/receipt.json", template[rehearsal_start:rehearsal_end])
        self.assertIn("needs: protected_upgrade", template)
        self.assertIn("if: inputs.stage == 'production-release' && needs.protected_upgrade.result == 'success'", template)


if __name__ == "__main__":
    unittest.main()
