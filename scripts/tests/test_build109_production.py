"""Focused release controls only; no Android recompilation or repeated security cases."""
import sys
from pathlib import Path
from unittest import TestCase, mock
import tempfile
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import novaos_build109_production as production

class ReleaseTests(TestCase):
    def test_distinct_production_and_rehearsal(self):
        self.assertNotEqual(production.MARKER, ".novaos-build109-rehearsal-approval")
        self.assertEqual(production.REHEARSED_SIGNED, "045017e097ddcadab327cf1094a25f62f25ce6ccf3a374faea3c090fb55493e5")
        self.assertRegex(production.REHEARSAL.sha256, r"^[0-9a-f]{64}$")
        self.assertNotEqual(production.REHEARSED_SIGNED, production.APP_SHA256)
        self.assertEqual(production.MERGE, "147b9047f8ef54baa5580028cdefcda7f9871c36")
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

    def test_build109_requires_predecessor(self):
        with self.assertRaises(ValueError):
            production.stable.publish({"version_code": 109, "tag": "v2.6.6"}, Path("."))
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

