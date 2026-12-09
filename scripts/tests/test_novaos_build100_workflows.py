from pathlib import Path
import re
import unittest


REPOSITORY = Path(__file__).resolve().parents[2]
WORKFLOWS = REPOSITORY / ".github" / "workflows"


class Build100WorkflowTest(unittest.TestCase):
    def setUp(self):
        self.rehearsal = (REPOSITORY / "docs/novaos2/release-controls/hosted-rehearsal.template.yml").read_text()
        self.protected = (WORKFLOWS / "novaos-build100-protected.yml").read_text()
        self.publication = (WORKFLOWS / "novaos-build100-publication.yml").read_text()

    def test_only_owner_marker_push_can_start_rehearsal(self):
        self.assertIn("""\non:
  push:
    branches: [release-controls/novaos-build100]
    paths: ['.novaos-build100-rehearsal-authorization.json']
permissions: {}
""", self.rehearsal)
        for guard in (
            "github.event_name == 'push'", "github.ref == 'refs/heads/release-controls/novaos-build100'",
            "github.actor_id == '16270479'", "github.event.sender.id == 16270479",
            "github.triggering_actor == 'traynor1987'", "github.run_attempt == 1",
            "contains(github.event.head_commit.message, '[novaos-build100-rehearsal-authorization]')",
        ):
            self.assertIn(guard, self.rehearsal)
        self.assertNotRegex(self.rehearsal, r"(?m)^ +environment:|:\s*write(?:\s|$)")

    def test_secrets_appear_in_only_the_step_following_authorization(self):
        before, signer_and_after = self.rehearsal.split("      - name: Verify the original certificate", 1)
        signer, after = signer_and_after.split("      - name: Enable emulator acceleration", 1)
        self.assertNotIn("secrets.", before + after)
        self.assertCountEqual(re.findall(r"secrets\.(PRIVATE_GALLERY_SIGNING_[A-Z0-9_]+)", signer),
                              ["PRIVATE_GALLERY_SIGNING_KEYSTORE_BASE64", "PRIVATE_GALLERY_SIGNING_STORE_PASSWORD",
                               "PRIVATE_GALLERY_SIGNING_KEY_ALIAS", "PRIVATE_GALLERY_SIGNING_KEY_PASSWORD"])
        self.assertIn("if: steps.authorize.outputs.authorized == 'true'", signer)
        self.assertNotIn("github.token", signer)
        self.assertIn("--recheck", before)
        self.assertIn('sha256sum --check --status "$root/compiled-instrumentation.sha256"', before)
        self.assertEqual(self.rehearsal.count("actions/upload-artifact@"), 1)
        self.assertIn("path: ${{ runner.temp }}/novaos100-intake/receipt.json", after)

    def test_registered_rehearsal_stays_inert_until_activation(self):
        self.assertIn("\non:\n  workflow_call: {}\npermissions: {}\n", self.protected)
        self.assertEqual(re.findall(r"(?m)^    if: (.*)$", self.protected), ["${{ false }}"] * 3)
        self.assertNotIn("secrets.", self.protected)

    def test_publication_stays_inert(self):
        self.assertIn("\non:\n  workflow_call: {}\npermissions: {}\n", self.publication)
        self.assertEqual(re.findall(r"(?m)^    if: (.*)$", self.publication), ["${{ false }}"])
        self.assertIn("Build 100 publication is inactive.", self.publication)
        self.assertNotRegex(self.publication, r"\b(?:secrets\.|github\.token|GITHUB_TOKEN)\b|:\s*write(?:\s|$)")


if __name__ == "__main__":
    unittest.main()
