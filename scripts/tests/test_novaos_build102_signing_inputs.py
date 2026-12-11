from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from zipfile import ZipFile

from novaos_build100_intake import git
from novaos_build102_debug_upgrade import SOURCE as BASELINE_SOURCE
from novaos_build102_signing_inputs import SIGNER_ASSERTION, unsigned_apk, unsigned_build_file
from rehearse_in_app_update85 import PACKAGE

ROOT = Path(__file__).resolve().parents[2]


class SigningInputTests(unittest.TestCase):
    def test_unsigned_build_removes_only_the_exact_ephemeral_signer_guard(self):
        original = git(ROOT, "show", f"{BASELINE_SOURCE}:app/build.gradle.kts")
        stripped = unsigned_build_file(original)
        self.assertEqual(stripped, original.replace(SIGNER_ASSERTION, b"", 1))
        self.assertIn(b'signingConfigs.findByName("release")', stripped)
        with self.assertRaisesRegex(ValueError, "signer assertion differs"):
            unsigned_build_file(stripped)

    def test_original_key_step_is_isolated_from_the_unsigned_gradle_job(self):
        template = (ROOT / "docs/novaos2/release-controls/build102-release.template.yml").read_text()
        start = template.index("  prepare_unsigned:\n")
        protected = template.index("  protected_upgrade:\n")
        cleanup = template.index("  cleanup_transfer:\n")
        self.assertNotIn("secrets.", template[start:protected])
        self.assertNotIn("environment:", template[start:protected])
        self.assertIn("prepare_novaos_build102_hosted_inputs.sh build", template[start:protected])
        self.assertIn("prepare_compose()", template[start:protected])
        self.assertIn("prepare_novaos_build102_hosted_inputs.sh runtime", template[protected:cleanup])
        self.assertIn("apksigner", template[protected:cleanup])
        self.assertIn("Verify both signed payloads", template[protected:cleanup])
        self.assertNotIn("./gradlew", template[protected:cleanup])
        self.assertNotIn("prepare_compose()", template[protected:cleanup])
        self.assertNotIn("ORG_GRADLE_PROJECT_PRIVATE_GALLERY", template[protected:cleanup])

    def test_credential_free_input_rejects_prep_signed_or_debug_apk(self):
        badging = f"package: name='{PACKAGE}' versionCode='102' versionName='2.2.0'\nsdkVersion:'37'\ntargetSdkVersion:'37'\n"
        with TemporaryDirectory() as tmp:
            apk = Path(tmp) / "test.apk"
            with ZipFile(apk, "w") as archive:
                archive.writestr("AndroidManifest.xml", b"manifest")
                archive.writestr("classes.dex", b"classes")
            with patch("novaos_build102_signing_inputs.subprocess.check_output", return_value=badging):
                unsigned_apk(apk, Path(tmp))
                with ZipFile(apk, "a") as archive:
                    archive.writestr("META-INF/SIGNER.SF", b"signature")
                with self.assertRaisesRegex(ValueError, "already JAR-signed"):
                    unsigned_apk(apk, Path(tmp))
            with patch("novaos_build102_signing_inputs.subprocess.check_output", return_value=badging + "application-debuggable\n"):
                with self.assertRaisesRegex(ValueError, "non-debuggable"):
                    unsigned_apk(apk, Path(tmp))


if __name__ == "__main__":
    unittest.main()
