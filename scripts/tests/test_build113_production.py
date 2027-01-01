"""Focused release controls only; no Android recompilation or repeated security cases."""
import sys
from pathlib import Path
from unittest import TestCase, mock
import tempfile
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import novaos_build113_production as production

class ReleaseTests(TestCase):
    def test_distinct_production_and_rehearsal(self):
        self.assertNotEqual(production.MARKER, ".novaos-build113-rehearsal-approval")
        self.assertEqual(production.REHEARSED_SIGNED, "9797e3f10d981994d45b8be49bb3404fe130053726e5d01cc3c3f46318f597fd")
        self.assertRegex(production.REHEARSAL.sha256, r"^[0-9a-f]{64}$")
        self.assertNotEqual(production.REHEARSED_SIGNED, production.APP_SHA256)
        self.assertEqual(production.MERGE, "2b6e0e8a4d68f2b69443f93846c271cd0a8cd25d")
    def test_mismatched_signed_bytes_never_stage(self):
        with tempfile.TemporaryDirectory() as d, mock.patch.object(production, "verify_unsigned"), \
             mock.patch.object(production, "verify_payload"), mock.patch.object(production, "check_original_signature"):
            root = Path(d)
            (root / "intake.json").write_text("{}")
            (root / "candidate.apk").write_bytes(b"different")
            with self.assertRaises(ValueError):
                production.stage(root, root)
            self.assertFalse((root / "publication").exists())
    def test_workflow_template_and_protected_boundaries(self):
        root = Path(__file__).resolve().parents[2]
        w = (root / production.WORKFLOW).read_text()
        self.assertEqual(w, (root / production.TEMPLATE).read_text())
        signer = w.split("  protected_upgrade:", 1)[1].split("  publish:", 1)[0]
        publisher = w.split("  publish:", 1)[1]
        self.assertIn("environment: novaos-build100-original-key-rehearsal", signer)
        self.assertIn("contents: read", signer)
        self.assertNotIn("contents: write", signer)
        self.assertIn("steps.authorize.outputs.authorized == 'true'", signer)
        self.assertIn("environment: novaos-production-publication", publisher)
        self.assertNotIn("PRIVATE_GALLERY_SIGNING_", publisher)
        self.assertIn("needs.protected_upgrade.result == 'success'", publisher)
        self.assertNotIn("gradlew", w)
        self.assertNotIn("Exercise populated", w)

    def test_build113_requires_predecessor(self):
        with self.assertRaises(ValueError):
            production.stable.publish({"version_code": 113, "tag": "v2.6.10"}, Path("."))
    def test_current_custody_cannot_predate_merge(self):
        from datetime import datetime, timezone
        from novaos_build104_admission import REPOSITORY_SIGNER_NAMES
        policy = {"controls_rulesets": {"updates": {"id": 29206715, "updated_at": "2026-12-10T15:55:02.081+00:00"},
                                         "history": {"id": 29206490, "updated_at": "2026-12-10T15:52:17.335+00:00"}}}
        custody = {"verified_at": "2026-12-24T01:11:45Z", "repository_id": 1374324372, "branch": production.BRANCH,
                   "active_rulesets": policy["controls_rulesets"],
                   "update_bypass_actors": [{"actor_id": 16270479, "actor_type": "User", "bypass_mode": "always"}],
                   "history_bypass_actors": [], "settings_snapshot_sha256": "a"*64,
                   "signer_custody_model": "existing-repository-secrets-with-owner-accepted-residual-risk",
                   "isolation_follow_up_issue": 118, "repository_signer_secret_names": REPOSITORY_SIGNER_NAMES,
                   "environment_shadowing_secret_names": []}
        merged = datetime(2026,12,24,1,6,11,tzinfo=timezone.utc)
        completed = datetime(2026,12,24,1,15,tzinfo=timezone.utc)
        production.verify_current_custody(custody, policy, merged, completed)
        custody["verified_at"] = "2026-12-23T19:00:00Z"
        with self.assertRaises(ValueError):
            production.verify_current_custody(custody, policy, merged, completed)


    def test_split_retained_artifacts_are_authenticated_before_unsigned_staging(self):
        from hashlib import sha256
        from contextlib import ExitStack
        app = b"synthetic unsigned package"
        digest = sha256(app).hexdigest()
        authority = {"stage": "production-release"}
        with tempfile.TemporaryDirectory() as d, ExitStack() as stack:
            root = Path(d)
            (root / "intake.json").write_text('{"stage":"production-release"}')
            stack.enter_context(mock.patch.object(production, "hosted", return_value=authority))
            stack.enter_context(mock.patch.object(production, "preparation", return_value=("run", "job", None, None)))
            archive = stack.enter_context(mock.patch.object(production, "artifact", side_effect=[
                {production.APP_REC_MEMBER: b"app receipt", production.PRODUCER_MEMBER: b"producer receipt"},
                {production.APP_MEMBER: app},
            ]))
            receipts = stack.enter_context(mock.patch.object(production, "verify_app_receipt"))
            stack.enter_context(mock.patch.object(production, "APP_SHA256", digest))
            unsigned = stack.enter_context(mock.patch.object(production, "verify_unsigned"))
            production.collect(None, root, root)
            receipts.assert_called_once_with(b"app receipt", b"producer receipt")
            self.assertEqual(archive.call_args_list[0].args[3].artifact, production.TEXT_ARTIFACT)
            self.assertEqual(archive.call_args_list[1].args[3].artifact, production.APP_ARTIFACT)
            self.assertEqual(archive.call_args_list[1].args[6], {production.APP_MEMBER})
            self.assertEqual((root / "app-unsigned.apk").read_bytes(), app)
            unsigned.assert_called_once_with(root / "app-unsigned.apk", root)

    def test_unsigned_mismatch_never_reaches_signing(self):
        from contextlib import ExitStack
        with tempfile.TemporaryDirectory() as d, ExitStack() as stack:
            root = Path(d)
            (root / "intake.json").write_text("{}")
            stack.enter_context(mock.patch.object(production, "hosted", return_value={}))
            stack.enter_context(mock.patch.object(production, "preparation", return_value=("run", "job", None, None)))
            stack.enter_context(mock.patch.object(production, "artifact", side_effect=[
                {production.APP_REC_MEMBER: b"app receipt", production.PRODUCER_MEMBER: b"producer receipt"},
                {production.APP_MEMBER: b"wrong bytes"},
            ]))
            stack.enter_context(mock.patch.object(production, "verify_app_receipt"))
            unsigned = stack.enter_context(mock.patch.object(production, "verify_unsigned"))
            with self.assertRaisesRegex(ValueError, "Changed rehearsed unsigned app"):
                production.collect(None, root, root)
            unsigned.assert_not_called()
            self.assertEqual((root / "app-unsigned.apk").stat().st_size, 0)

    def test_production_requires_unique_completed_marker_free_activation(self):
        from datetime import datetime, timezone
        before = datetime(2027, 1, 1, 15, 0, tzinfo=timezone.utc)
        run = {"id": 42, "updated_at": "2027-01-01T14:50:00Z"}
        rows = [{"name": production.PREFLIGHT_JOB, "status": "completed", "conclusion": "success"}]
        for name in ("Authenticate the exact owner approval commit", production.SIGN_JOB,
                     "Publish Build 113 and verify the live updater"):
            rows.append({"name": name, "status": "completed", "conclusion": "skipped"})
        with mock.patch.object(production, "paged_items", return_value=[{"id": 42}]) as listing, \
             mock.patch.object(production, "verified_run", return_value=run) as verified, \
             mock.patch.object(production, "check_single_push") as single, \
             mock.patch.object(production, "attempt_jobs", return_value={1:rows}), \
             mock.patch.object(production, "latest_job", return_value={"id": 43}) as job:
            self.assertEqual(production.activated_preflight(None, "a"*40, "b"*40, before),
                             {"activation_run": 42, "activation_job": 43, "activation_completed_at": run["updated_at"]})
            verified.assert_called_once_with(None, 42, production.WORKFLOW_ID, production.WORKFLOW,
                                             "a"*40, "b"*40, production.BRANCH, "push")
            single.assert_called_once()
            self.assertIn("Verify the deployed controls and reused evidence", job.call_args.args[3])
            listing.return_value = []
            with self.assertRaisesRegex(ValueError, "Missing or replayed"):
                production.activated_preflight(None, "a"*40, "b"*40, before)
            listing.return_value = [{"id":42}, {"id":44}]
            with self.assertRaisesRegex(ValueError, "Missing or replayed"):
                production.activated_preflight(None, "a"*40, "b"*40, before)
            listing.return_value = [{"id":42}]
            rows[2]["conclusion"] = "success"
            with self.assertRaisesRegex(ValueError, "marker-free"):
                production.activated_preflight(None, "a"*40, "b"*40, before)
            rows[2]["conclusion"] = "skipped"
            run["updated_at"] = "2027-01-01T15:01:00Z"
            with self.assertRaisesRegex(ValueError, "predates"):
                production.activated_preflight(None, "a"*40, "b"*40, before)
