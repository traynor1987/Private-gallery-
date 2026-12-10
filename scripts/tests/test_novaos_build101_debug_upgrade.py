from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

from novaos_build100_intake import git
from novaos_build100_upgrade_receipts import BUILD101_WORKSPACE, DEBUG_PACKAGE
from novaos_build101_debug_upgrade import RAW_REPORTS, materialize_fixture, prepare_sources, runtime_summary, verify
from novaos_build101_release_assets import BASELINE_SOURCE
from test_novaos_build100_upgrade_receipts import BASELINE, CANDIDATE, SIGNER, SOURCE, TEST, TREE, synthetic_debug_phase_reports

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = DEBUG_PACKAGE
SCREENS = ["cover-conversations.png", "cover-hidden.png", "cover-revealed.png", "cover-thread.png", "inner-dark.png"]


def encoded(value):
    return json.dumps(value, sort_keys=True).encode()


def raw_fixture():
    files = {name: data.encode() for name, data in synthetic_debug_phase_reports(SOURCE, TREE, BUILD101_WORKSPACE).items()}
    sdk = b"AndroidVersion.ApiLevel=37.1\n"
    refusal = b"adb: failed to install: Failure [INSTALL_FAILED_VERSION_DOWNGRADE]\n"
    files.update({
        "android17-sdk-source.properties": sdk,
        "android17-sdk.json": encoded({"platform": "android-37.1", "api_level": 37, "preview": False,
                                        "metadata_sha256": sha256(sdk).hexdigest()}),
        "baseline-badging.txt": f"package: name='{PACKAGE}' versionCode='100' versionName='2.1.0'\n".encode(),
        "candidate-badging.txt": f"package: name='{PACKAGE}' versionCode='101' versionName='2.1.1'\n".encode(),
        "test-badging.txt": f"package: name='{PACKAGE}.test' versionCode='100' versionName='2.1.0'\n".encode(),
        "test-manifest.txt": ("    E: instrumentation (line=23)\n"
                              '      A: android:name(0x01010003)="androidx.test.runner.AndroidJUnitRunner"\n'
                              f'      A: android:targetPackage(0x01010021)="{PACKAGE}"\n').encode(),
        "restart.json": encoded({"package": PACKAGE, "operation": "force-stop", "pidof_exit": 1, "pidof_stdout": ""}),
        "installed-version.txt": b"    versionCode=101 minSdk=37 targetSdk=37\n    versionName=2.1.1\n",
        "downgrade.txt": refusal,
        "after-downgrade.json": encoded({"version_code": 101, "app_sha256": CANDIDATE, "instrumentation_sha256": TEST,
                                         "signer_sha256": SIGNER, "downgrade_sha256": sha256(refusal).hexdigest()}),
        "focused-preview.json": encoded({"source": SOURCE, "tree": TREE, "run_id": 10, "job_id": 11, "artifact_id": 12,
                                         "artifact_digest": "sha256:" + "a" * 64, "screenshots": SCREENS}),
    })
    return files


def with_receipt(files):
    buffer = BytesIO()
    with ZipFile(buffer, "w") as archive:
        for name in RAW_REPORTS:
            archive.writestr(name, files[name])
    with ZipFile(buffer) as archive:
        summary = runtime_summary(archive, SOURCE, TREE, 82)
    return {**files, "receipt.json": encoded(summary)}


class DebugUpgradeTests(unittest.TestCase):
    def test_all_five_raw_phases_prove_the_exact_debug_apks(self):
        result = verify(with_receipt(raw_fixture()), SOURCE, TREE, 82)
        self.assertEqual(result["baseline"]["version_code"], 100)
        self.assertEqual(result["version_code"], 101)
        self.assertEqual(result["apk_sha256"], {"baseline": BASELINE, "candidate": CANDIDATE, "test": TEST})
        self.assertEqual(result["signer_sha256"], SIGNER)

    def test_summary_cannot_replace_missing_or_failed_raw_phase(self):
        files = with_receipt(raw_fixture())
        files["hidden-restart.txt"] = files["hidden-verify.txt"]
        with self.assertRaisesRegex(ValueError, "transcript binding for hidden-restart"):
            verify(files, SOURCE, TREE, 82)
        del files["hidden-restart.txt"]
        with self.assertRaisesRegex(ValueError, "all exact raw reports"):
            verify(files, SOURCE, TREE, 82)

    def test_rejected_downgrade_commits_exact_post_refusal_installed_bytes(self):
        files = with_receipt(raw_fixture())
        files["after-downgrade.json"] = files["after-downgrade.json"].replace(CANDIDATE.encode(), BASELINE.encode())
        with self.assertRaisesRegex(ValueError, "differ after the rejected downgrade"):
            verify(files, SOURCE, TREE, 82)
        files = with_receipt(raw_fixture())
        files["downgrade.txt"] = b"Success\n"
        with self.assertRaisesRegex(ValueError, "downgrade rejection is missing"):
            verify(files, SOURCE, TREE, 82)

    def test_android_instrumentation_must_target_the_isolated_debug_package(self):
        files = with_receipt(raw_fixture())
        files["test-manifest.txt"] = files["test-manifest.txt"].replace(PACKAGE.encode(), b"uk.co.traynor.privategallery")
        with self.assertRaisesRegex(ValueError, "isolated debug package"):
            verify(files, SOURCE, TREE, 82)

    def test_wrong_preview_tree_is_rejected(self):
        files = with_receipt(raw_fixture())
        files["focused-preview.json"] = files["focused-preview.json"].replace(TREE.encode(), SOURCE.encode())
        with self.assertRaisesRegex(ValueError, "authenticated exact-source focused preview"):
            verify(files, SOURCE, TREE, 82)

    def test_temporary_source_transform_preserves_fixture_and_changes_only_expected_versions(self):
        baseline_gradle = git(ROOT, "show", f"{BASELINE_SOURCE}:app/build.gradle.kts").decode()
        candidate_gradle = baseline_gradle.replace("versionCode = 100", "versionCode = 101", 1).replace('versionName = "2.1.0"', 'versionName = "2.1.1"', 1)
        with TemporaryDirectory() as tmp:
            work = Path(tmp)
            for role, build in (("baseline", baseline_gradle), ("candidate", candidate_gradle)):
                path = work / role / "app/build.gradle.kts"
                path.parent.mkdir(parents=True)
                path.write_text(build)
            fixtures = work / "baseline/scripts/fixtures"
            fixtures.mkdir(parents=True)
            for name in ("Build100HiddenUpgrade94Test.kt", "Build100LauncherProcess70Test.kt", "Build100InstalledApkWitness.kt"):
                (fixtures / name).write_bytes(git(ROOT, "show", f"{BASELINE_SOURCE}:scripts/fixtures/{name}"))
            prepare_sources(work)
            materialize_fixture(work)
            output = work / "baseline/app/src/androidTest/java/uk/co/traynor/privategallery"
            self.assertEqual((output / "core/hidden/HiddenUpgrade94Test.kt").read_bytes(), (fixtures / "Build100HiddenUpgrade94Test.kt").read_bytes())
            self.assertEqual((output / "launcher/LauncherProcess70Test.kt").read_bytes(), (fixtures / "Build100LauncherProcess70Test.kt").read_bytes())
            witness = (output / "upgrade/Build100InstalledApkWitness.kt").read_text()
            self.assertIn('Triple("baseline", 100L, "2.1.0")', witness)
            self.assertIn('Triple("candidate", 101L, "2.1.1")', witness)
            self.assertIn("output.versionCode.set(101)", (work / "candidate/app/build.gradle.kts").read_text())

    def test_unsigned_workflow_is_gated_by_exact_preview_inputs_without_signing_access(self):
        workflow = (ROOT / ".github/workflows/novaos-build101-debug-upgrade.yml").read_text()
        self.assertIn("github.sha == vars.NOVAOS_BUILD101_SOURCE", workflow)
        self.assertIn("vars.NOVAOS_BUILD101_PREVIEW_SHA256 != ''", workflow)
        self.assertNotIn("secrets.", workflow)
        self.assertNotIn("contents: write", workflow)


if __name__ == "__main__":
    unittest.main()
