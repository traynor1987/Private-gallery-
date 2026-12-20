"""Source-contract regression checks; the actual no-signing preflight is in CI."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]

class ReleaseSigningBoundaryTests(unittest.TestCase):
    def test_only_exact_non_signing_admission_task_exempt(self):
        source = (ROOT / "app/build.gradle.kts").read_text()
        guarded = 'if (name.contains("release", ignoreCase = true) && name != "verifyReleasePhotoModelAdmission") {'
        self.assertEqual(source.count(guarded), 1)
        body = source.split(guarded, 1)[1].split("compileOptions", 1)[0]
        self.assertIn("check(releaseSigningConfigured)", body)
        self.assertIn("Release builds require the permanent Private Gallery signing credentials", body)
        self.assertNotIn("name.startsWith", body)

    def test_rehearsal_still_depends_on_real_admission_verifier(self):
        source = (ROOT / "app/build.gradle.kts").read_text()
        self.assertIn('val verifyReleasePhotoModelAdmission = tasks.register("verifyReleasePhotoModelAdmission")', source)
        self.assertIn('dependsOn(verifyReleasePhotoModelAdmission)', source)
        task = source.split('val verifyReleasePhotoModelAdmission =', 1)[1].split("\nandroid {", 1)[0]
        self.assertIn("verifyApprovedPhotoAssets()", task)
        self.assertIn("verifyOwnedRuntimeArchive()", task)
        self.assertIn('"releaseRuntimeClasspath","rehearsalEditionRuntimeClasspath"', task)
        self.assertNotIn("signingConfig", task)
        self.assertNotIn("releaseSigningConfigured", task)

    def test_builder_runs_preflight_after_credentials_refusal_before_assemble(self):
        source = (ROOT / "scripts/build_novaos107_test_edition.sh").read_text()
        gate = source.index("scripts/verify_novaos107_owned_runtime.py gate")
        credentials = source.index('${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_STORE_FILE:-}')
        preflight = source.index('./gradlew :app:verifyReleasePhotoModelAdmission "${args[@]}"')
        assemble = source.index('./gradlew :app:assembleRehearsalEdition :app:assembleRehearsalEditionAndroidTest')
        test_signer = source.index("keytool -genkeypair")
        self.assertLess(gate, credentials)
        self.assertLess(credentials, preflight)
        self.assertLess(preflight, assemble)
        self.assertLess(assemble, test_signer)
        self.assertIn('cat "$tmp/admission-preflight.log" "$tmp/assemble.log"', source)

if __name__ == "__main__":
    unittest.main()
