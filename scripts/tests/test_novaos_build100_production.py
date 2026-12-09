import copy
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import Mock, patch

import novaos_build100_production as release
from novaos_build100_hosted_intake import REPO_ID


class ProductionReceiptTest(unittest.TestCase):
    def setUp(self):
        self.source = "a" * 40
        self.apk = "b" * 64
        self.fixture = "c" * 64
        self.evidence = {"full": {"run": 123}}
        phases = {}
        for label, (method, code) in release.PHASES.items():
            installed = {"app_sha256": release.BASELINE_SHA256 if code == 99 else self.apk,
                         "instrumentation_sha256": self.fixture, "version_code": code}
            phases[label] = {"test": f"{release.PACKAGE}.upgrade.UpgradeFixtureTest#{method}",
                             "before": dict(installed), "after": dict(installed), "transcript_sha256": "d" * 64}
        self.receipt = {
            "result": "PASS", "source": self.source, "tree": release.TREE,
            "candidate_sha256": self.apk, "instrumentation_sha256": self.fixture,
            "compiled_fixture_sha256": "e" * 64, "baseline_sha256": release.BASELINE_SHA256,
            "certificate_sha256": release.CERTIFICATE, "verification_artifacts": self.evidence,
            "packaging": {"tor": {"status": "PASS"}, "ocr": {"status": "PASS"}},
            "updater": {"baseline_code": 99, "candidate_code": 100, "installed_code": 100, "result": "PASS",
                        "source": self.source, "apk_sha256": self.apk, "transport": "controlled-loopback",
                        "baseline_application": "authentic-unmodified", "discovery": "PASS",
                        "download_and_verification": "PASS", "android_installer": "confirmed"},
            "phases": phases, "after_downgrade": dict(phases["verify"]["after"]),
        }

    def verify(self, receipt):
        return release.verify_upgrade(receipt, source=self.source, evidence=self.evidence)

    def test_binds_exact_production_bytes(self):
        self.assertEqual(self.verify(self.receipt), self.apk)

    def test_rejects_mismatched_source_certificate_or_verified_evidence(self):
        for key, value in (("source", release.SOURCE), ("certificate_sha256", "f" * 64),
                           ("verification_artifacts", {}), ("tree", "0" * 40)):
            with self.subTest(key=key), self.assertRaisesRegex(ValueError, "release identity"):
                self.verify({**self.receipt, key: value})

    def test_rejects_wrong_updater_bytes_missing_restart_or_downgrade(self):
        for key, replacement, message in (
            ("updater", {**self.receipt["updater"], "apk_sha256": "f" * 64}, "exact signed APK"),
            ("phases", {key: v for key, v in self.receipt["phases"].items() if key != "after_restart"}, "upgrade phases"),
            ("after_downgrade", {"app_sha256": release.BASELINE_SHA256}, "Downgrade"),
        ):
            with self.subTest(key=key), self.assertRaisesRegex(ValueError, message):
                self.verify({**self.receipt, key: replacement})
        changed = copy.deepcopy(self.receipt)
        changed["phases"]["after_restart"]["after"]["app_sha256"] = release.BASELINE_SHA256
        with self.assertRaisesRegex(ValueError, "test witness"):
            self.verify(changed)


class ProductionMergeTest(unittest.TestCase):
    def test_requires_exact_owner_merge_and_tree(self):
        api = Mock()
        repo = {"id": REPO_ID, "full_name": release.REPOSITORY}
        merge = "a" * 40
        pr = {
            "id": release.PR_ID, "number": release.PR_NUMBER, "state": "closed", "merged": True,
            "merged_by": {"id": release.OWNER_ID, "login": release.OWNER_LOGIN, "type": "User"},
            "merge_commit_sha": merge,
            "head": {"sha": release.SOURCE, "ref": release.PR_BRANCH, "repo": repo},
            "base": {"ref": "main", "repo": repo},
        }
        api.get.return_value = pr
        with patch.object(release, "parents", return_value=[release.MAIN, release.SOURCE]) as parents, \
             patch.object(release, "commit_tree", return_value=release.TREE), patch.object(release, "ref"):
            release.verify_merge(Path("."), api, merge)
            with patch.dict(pr, {"merged_by": {"id": 200, "login": "other", "type": "User"}}), \
                 self.assertRaisesRegex(ValueError, "authenticated owner merge"):
                release.verify_merge(Path("."), api, merge)
            parents.return_value = [release.SOURCE, release.MAIN]
            with self.assertRaisesRegex(ValueError, "exact normal PR"):
                release.verify_merge(Path("."), api, merge)


class PublicationRecoveryTest(unittest.TestCase):
    def test_exact_draft_and_public_state_can_resume_but_asset_substitution_fails(self):
        with TemporaryDirectory() as directory:
            assets = Path(directory)
            for name in release.stable.ASSETS:
                (assets / name).write_text(name)
            manifest = [{"name": name, "digest": "sha256:" + release.stable.digest(assets / name)}
                        for name in sorted(release.stable.ASSETS)]
            baseline = {"tag_name": release.BASELINE_TAG}
            current = {"id": 101, "tag_name": release.CANDIDATE_TAG, "draft": True, "prerelease": False,
                       "assets": manifest[:1]}
            api = Mock()
            api.get.return_value = baseline
            candidate = {"tag": release.CANDIDATE_TAG, "source": "a" * 40}
            with patch.object(release.stable, "verify_tag", return_value=True), \
                 patch.object(release.stable, "find_release", return_value=current), \
                 patch.object(release, "verify_baseline_release"):
                release.verify_publication_state(api, candidate, assets)
                current.update(draft=False, assets=manifest)
                api.get.side_effect = lambda path: current if path == "releases/latest" else baseline
                release.verify_publication_state(api, candidate, assets)
                manifest[0]["digest"] = "sha256:" + "1" * 64
                with self.assertRaisesRegex(ValueError, "different assets"):
                    release.verify_publication_state(api, candidate, assets)


if __name__ == "__main__":
    unittest.main()
