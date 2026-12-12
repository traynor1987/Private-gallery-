from copy import deepcopy
from pathlib import Path
import unittest
from unittest.mock import patch

from novaos_build101_receipts import upgrade_phases
from novaos_build101_release_assets import PUBLISHED_SHA256 as BUILD_101_SHA256
from novaos_build103_release_assets import PUBLISHED_SHA256 as BUILD_102_SHA256
from novaos_build101_upgrade import BUILD_PATH, FIXTURE_PATH
from novaos_build103_upgrade import fixture_sources, verify_upgrade
from novaos_release_dispatch import PRODUCTION, REHEARSAL
from rehearse_in_app_update85 import CERTIFICATE, PACKAGE, UPGRADE_IDENTITIES

ROOT = Path(__file__).resolve().parents[2]
SOURCE = "a" * 40
APK = "a" * 64
TEST = "b" * 64
COMPILED = "c" * 64


class Build103UpgradeTests(unittest.TestCase):
    def setUp(self):
        self.authority = {
            "stage": REHEARSAL, "controls": "1" * 40, "controls_tree": "2" * 40, "tree": "3" * 40,
            "intent_sha256": "1" * 64, "security_evidence_sha256": "2" * 64, "technical_audit_sha256": "3" * 64,
            "owner_commit": "4" * 40, "owner_tree": "5" * 40,
            "owner_id": 843, "run_id": 1011, "build_source": SOURCE, "release_version": "2.2.1", "version_code": 103,
            "previous_version_code": 102, "audit": {"review_id": 381}, "rehearsal": None,
        }

        def installed(code):
            return {"app_sha256": BUILD_102_SHA256 if code == 102 else APK, "instrumentation_sha256": TEST,
                    "version_code": code}

        authority_fields = ("owner_commit", "owner_tree", "stage", "run_id", "tree", "controls", "controls_tree", "owner_id", "intent_sha256",
                            "security_evidence_sha256", "technical_audit_sha256", "audit", "rehearsal")
        self.receipt = {
            **{field: self.authority[field] for field in authority_fields},
            "schema": 1, "result": "PASS", "source": SOURCE, "certificate_sha256": CERTIFICATE,
            "baseline_sha256": BUILD_102_SHA256, "candidate_sha256": APK, "instrumentation_sha256": TEST,
            "signing_inputs": {"unsigned_apk_sha256": "e" * 64, "compiled_fixture_sha256": COMPILED,
                               "signed_apk_sha256": APK, "signed_fixture_sha256": TEST},
            "compiled_fixture_sha256": COMPILED, "packaging": {"tor": True, "ocr": True, "backup_exclusions": True},
            "updater": {"schema": 1, "baseline_code": 102, "candidate_code": 103, "installed_code": 103,
                        "result": "PASS", "source": SOURCE, "apk_sha256": APK, "transport": "controlled-loopback",
                        "baseline_application": "authentic-unmodified", "discovery": "PASS",
                        "download_and_verification": "PASS", "android_installer": "confirmed",
                        "live_github_discovery": "requires_postpublication_confirmation"},
            "phases": {label: {"test": f"{PACKAGE}.upgrade.UpgradeFixtureTest#{method}", "before": installed(code),
                               "after": installed(code), "transcript_sha256": "d" * 64}
                       for label, (method, code) in upgrade_phases(102, 103).items()},
            "downgrade": "INSTALL_FAILED_VERSION_DOWNGRADE", "after_downgrade": installed(103),
        }
        self.receipt["audit"] = deepcopy(self.authority["audit"])

    def test_build102_to_103_requires_exact_authorization_and_candidate(self):
        self.assertEqual(verify_upgrade(self.receipt, self.authority), APK)
        self.assertEqual(UPGRADE_IDENTITIES[103], (102, "2.2.1"))
        self.assertEqual(UPGRADE_IDENTITIES[102], (101, "2.2.0"))
        with self.assertRaisesRegex(ValueError, "exact Build 103 upgrade authority"):
            verify_upgrade(self.receipt, {**self.authority, "version_code": 102})
        with self.assertRaisesRegex(ValueError, "authorization"):
            verify_upgrade(self.receipt, {**self.authority, "build_source": "b" * 40})
        with self.assertRaisesRegex(ValueError, "authorization"):
            verify_upgrade({**self.receipt, "baseline_sha256": BUILD_101_SHA256}, self.authority)

    def test_rehearsal_binds_owner_and_unsigned_preparation(self):
        with self.assertRaisesRegex(ValueError, "authorization"):
            verify_upgrade({**self.receipt, "owner_commit": "6" * 40}, self.authority)
        self.receipt["signing_inputs"]["compiled_fixture_sha256"] = "f" * 64
        with self.assertRaisesRegex(ValueError, "prepared unsigned"):
            verify_upgrade(self.receipt, self.authority)

    def test_rehearsal_requires_every_phase_and_original_signer(self):
        wrong = deepcopy(self.receipt)
        wrong["certificate_sha256"] = "f" * 64
        with self.assertRaisesRegex(ValueError, "original certificate"):
            verify_upgrade(wrong, self.authority)
        del self.receipt["phases"]["default_restart"]
        with self.assertRaisesRegex(ValueError, "Missing populated upgrade phases"):
            verify_upgrade(self.receipt, self.authority)

    def test_rehearsal_rejects_changed_restart_bytes_and_downgrade_outcome(self):
        wrong = deepcopy(self.receipt)
        wrong["phases"]["after_restart"]["after"]["instrumentation_sha256"] = "f" * 64
        with self.assertRaisesRegex(ValueError, "installed bytes"):
            verify_upgrade(wrong, self.authority)
        self.receipt["after_downgrade"]["version_code"] = 102
        with self.assertRaisesRegex(ValueError, "rejection did not retain"):
            verify_upgrade(self.receipt, self.authority)

    def test_production_receipt_requires_same_independently_authorized_rehearsal(self):
        rehearsal = {"run": 936, "job": 22, "artifact": 226, "sha256": "6" * 64}
        authority = {**self.authority, "stage": PRODUCTION, "rehearsal": rehearsal}
        receipt = {**self.receipt, "stage": PRODUCTION, "rehearsal": deepcopy(rehearsal)}
        self.assertEqual(verify_upgrade(receipt, authority), APK)
        with self.assertRaisesRegex(ValueError, "authorized audit"):
            verify_upgrade({**receipt, "audit": {"review_id": 8}}, authority)
        with self.assertRaisesRegex(ValueError, "protected rehearsal"):
            verify_upgrade({**receipt, "rehearsal": None}, authority)

    def test_fixture_targets_build102_abi_and_reads_layout_on_build103(self):
        sources = fixture_sources(ROOT)
        self.assertEqual(sources.keys(), {FIXTURE_PATH, BUILD_PATH})
        fixture = sources[FIXTURE_PATH]
        self.assertIn(b"baselineCode == 102 && candidateCode == 103", fixture)
        self.assertIn(b"v2.2.1/", fixture)
        self.assertIn(b"val novaosVersionCode = 102", sources[BUILD_PATH])
        self.assertIn(b'val novaosVersionName = "2.2.0"', sources[BUILD_PATH])
        self.assertIn(b"versionCode = novaosVersionCode", sources[BUILD_PATH])
        self.assertIn(b"versionName = novaosVersionName", sources[BUILD_PATH])
        self.assertNotIn(b"applicationIdSuffix =", sources[BUILD_PATH])
        block = fixture.split(b"private fun launcherLayouts(seed: Boolean)", 1)[1].split(b"/** Seed one authentic", 1)[0]
        before_seed, seed = block.split(b"if (seed)", 1)
        seed, after_seed = seed.split(b'assertFalse("Preserve the launcher reminder opt-out"', 1)
        for constructor in (b"LauncherLayout(", b"NovaLauncherState(", b"LauncherWidget("):
            self.assertIn(constructor, seed)
            self.assertNotIn(constructor, before_seed + after_seed)
        for expected in (b"actual.cover.pages", b"actual.cover.dock", b"actual.cover.favourites", b"actual.inner.pages",
                         b"actual.inner.dock", b"actual.inner.favourites", b"listOf(it.id, it.provider, it.wide, it.page)"):
            self.assertIn(expected, after_seed)
        with patch("novaos_build103_upgrade.commit_tree", return_value="0" * 40):
            with self.assertRaisesRegex(ValueError, "Published Build 102 fixture tree differs"):
                fixture_sources(ROOT)


if __name__ == "__main__":
    unittest.main()
