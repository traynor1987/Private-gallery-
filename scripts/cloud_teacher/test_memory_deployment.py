"""C02 deployment-source contracts plus real local process restart qualification.

Does not execute Docker, NGINX or a deployment; no existing token or VPS access.
"""
import importlib.util
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parent


def module(name, file):
    spec = importlib.util.spec_from_file_location(name, ROOT / file)
    result = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(result)
    return result


qualifier = module("synthetic_memory_qualifier", "qualify-memory-local.py")
verifier = module("read_only_memory_verifier", "verify-memory-status.py")


class MemoryDeploymentTest(unittest.TestCase):
    def test_actual_process_restart_retains_terminal_receipt_without_paid_config(self):
        result = qualifier.qualify()
        self.assertEqual({"local_process_restart": True, "default_and_staging_denied": True,
                          "authenticated_sealed_receipt": True, "terminal_revocation": True,
                          "no_paid_ai_configured": True, "vps_deployed": False}, result)

    def test_existing_proxy_limits_and_isolated_memory_volume_remain_scoped(self):
        nginx = (ROOT / "nginx-brain.conf").read_text()
        self.assertIn("client_max_body_size 32k;", nginx)
        self.assertIn("location ~ ^/(health|guardian/(status|analyze)|assistant/ask)$", nginx)
        self.assertIn("location = /memory/status {", nginx)
        self.assertIn("location = /memory/sync {", nginx)
        self.assertEqual(1, nginx.count("client_max_body_size 300k;"))
        self.assertEqual(3, nginx.count("proxy_set_header Authorization $http_authorization;"))
        self.assertEqual(3, nginx.count("limit_req zone=nova_teacher_per_ip burst=6 nodelay;"))
        self.assertIn("location / { return 404; }", nginx)
        compose = (ROOT / "compose.yaml").read_text()
        self.assertIn("NOVA_CLOUD_BUDGET_DB: /state/budget.db", compose)
        self.assertIn("NOVA_CLOUD_MEMORY_SYNC_DB: /memory-state/primary-memory.db", compose)
        self.assertIn("- memory-state:/memory-state", compose)
        self.assertIn("- state:/state", compose)
        self.assertIn("  memory-state:\n", compose)
        self.assertNotIn("NOVA_CLOUD_MEMORY_SYNC_APPROVED:", compose)
        staging = (ROOT / "compose.staging.yaml").read_text()
        self.assertNotIn("memory-state", staging)
        self.assertNotIn("OPENAI_API_KEY", staging)
        self.assertIn("/state /memory-state", (ROOT / "Dockerfile").read_text())

    def test_deploy_and_rollback_source_admission_not_weakened(self):
        deploy = (ROOT / "deploy.sh").read_text()
        rollback = (ROOT / "rollback.sh").read_text()
        self.assertIn("ubuntu:24.04", deploy)
        self.assertIn("ubuntu:26.04", deploy)
        self.assertIn("CREDIT_CYCLE|MEMORY_SYNC_APPROVED", deploy)
        self.assertIn("memory_sync.py", deploy)
        self.assertIn("memory_sync.py", (ROOT / "deploy-staging.sh").read_text())
        self.assertIn("NOVA_CLOUD_MEMORY_SYNC_APPROVED", rollback)
        self.assertIn("docker exec", rollback)
        self.assertNotIn("down -v", rollback)
        self.assertNotIn("volume rm", rollback)

    def test_status_verifier_refuses_unknown_destination_and_does_not_read_token_on_404(self):
        with self.assertRaises(ValueError):
            verifier.verify("https://unsupported.invalid", Path("not-opened"), "enabled")
        with patch.object(verifier, "get", return_value=(404, None)), \
                patch.object(verifier, "private_token", side_effect=AssertionError("Token read")):
            result = verifier.verify(verifier.ORIGINS[0], Path("not-opened"), "disabled")
            self.assertFalse(result["route_reachable"])
            self.assertFalse(result["authenticated"])
            self.assertFalse(result["memory_sent"])

    def test_status_verifier_requires_exact_typed_capability_and_no_redirect(self):
        self.assertIsNone(verifier.NoRedirect().redirect_request(None, None, 302, None, None, None))
        with patch.object(verifier, "private_token", return_value="synthetic-only-fixture"), \
                patch.object(verifier, "get", side_effect=[(401, None), (200, verifier.CAPABILITY)]):
            result = verifier.verify(verifier.ORIGINS[0], Path("not-opened"), "enabled")
            self.assertTrue(result["authenticated"])
            self.assertTrue(result["capability_enabled"])
            self.assertFalse(result["memory_sent"])
        for wrong in ({**verifier.CAPABILITY, "protocol": True},
                      {**verifier.CAPABILITY, "enabled": 1},
                      {**verifier.CAPABILITY, "paid_ai": True},
                      {**verifier.CAPABILITY, "extra": "data"}):
            with patch.object(verifier, "private_token", return_value="synthetic-only-fixture"), \
                    patch.object(verifier, "get", side_effect=[(401, None), (200, wrong)]):
                with self.assertRaises(ValueError):
                    verifier.verify(verifier.ORIGINS[0], Path("not-opened"), "enabled")

    def test_token_reader_denies_public_file_and_symbolic_link(self):
        with TemporaryDirectory() as name:
            root = Path(name)
            path = root / "fixture-token"
            path.write_text("x" * 40)
            path.chmod(0o644)
            with self.assertRaises(ValueError):
                verifier.private_token(path)
            path.chmod(0o600)
            self.assertEqual("x" * 40, verifier.private_token(path))
            link = root / "link"
            link.symlink_to(path)
            with self.assertRaises(OSError):
                verifier.private_token(link)


if __name__ == "__main__":
    unittest.main()
