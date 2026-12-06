"""Synthetic tests for the offline Build 100 baseline checks."""
import copy
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import novaos_build100_baseline as baseline


class BaselineIdentityTest(unittest.TestCase):
    def setUp(self):
        self.candidate = {
            "tag": "v2.1.0",
            "version_code": 100,
            "baseline_code": 99,
            "baseline_sha256": baseline.BASELINE_SHA256,
        }
        self.tag = {
            "ref": "refs/tags/v2.0.0",
            "object": {
                "type": "commit", "sha": baseline.BASELINE_SOURCE,
                "url": f"https://api.github.com/repos/{baseline.REPOSITORY}/git/commits/{baseline.BASELINE_SOURCE}",
            },
        }
        self.release = {
            "id": baseline.BASELINE_RELEASE_ID,
            "tag_name": "v2.0.0",
            "draft": False,
            "prerelease": False,
            "assets": [
                {
                    "name": name, "id": asset_id, "state": "uploaded",
                    "digest": "sha256:" + digest, "size": baseline.BASELINE_SIZE,
                    "browser_download_url": f"https://github.com/{baseline.REPOSITORY}/releases/download/v2.0.0/{name}",
                }
                for name, (asset_id, digest) in baseline.BASELINE_ASSETS.items()
            ],
        }

    def test_only_build99_to_build100_identity_is_accepted(self):
        self.assertEqual(baseline.updater_identity(self.candidate), ("2.0.0", 99))
        for changed in (
            {"tag": "v2.0.0"}, {"version_code": 99}, {"version_code": 100.0},
            {"baseline_code": 97}, {"baseline_code": 99.0}, {"baseline_sha256": "0" * 64},
        ):
            with self.subTest(changed=changed), self.assertRaises(ValueError):
                baseline.updater_identity({**self.candidate, **changed})

    def test_pinned_release_with_all_three_assets(self):
        baseline.verify_baseline_release(self.release, self.tag)

    def test_refuses_changed_release_or_moved_tag(self):
        for changed in ({"id": 1}, {"draft": True}, {"prerelease": True}, {"tag_name": "v2.1.0"}):
            with self.subTest(changed=changed), self.assertRaises(ValueError):
                baseline.verify_baseline_release({**self.release, **changed}, self.tag)
        moved_tag = copy.deepcopy(self.tag)
        moved_tag["object"]["sha"] = "0" * 40
        with self.assertRaises(ValueError):
            baseline.verify_baseline_release(self.release, moved_tag)

    def test_refuses_wrong_asset_or_download_location(self):
        for changed in (
            {"digest": "sha256:" + "0" * 64}, {"id": 1}, {"state": "new"},
            {"size": 1}, {"browser_download_url": "https://example.invalid/test.apk"},
        ):
            with self.subTest(changed=changed), self.assertRaises(ValueError):
                release = copy.deepcopy(self.release)
                release["assets"][0].update(changed)
                baseline.verify_baseline_release(release, self.tag)

    def test_refuses_duplicate_missing_or_extra_assets(self):
        assets = self.release["assets"]
        for changed in (assets[:2], assets + assets[:1], assets[:2] + assets[:1]):
            with self.subTest(count=len(changed)), self.assertRaises(ValueError):
                baseline.verify_baseline_release({**self.release, "assets": changed}, self.tag)


class BaselineFileTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.folder = Path(self.directory.name)
        self.apk = self.folder / baseline.APK
        self.apk.write_bytes(b"synthetic apk")
        self.tools = self.folder / "tools"
        self.meta = self.folder / baseline.METADATA
        self.meta.write_text(json.dumps({
            "package": baseline.RECEIPT["package"], "versionName": "2.0.0", "versionCode": 99,
            "apkSha256": baseline.BASELINE_SHA256,
            "certificateSha256": baseline.RECEIPT["original_certificate_sha256"],
        }))
        (self.folder / baseline.CHECKSUM).write_text(f"{baseline.BASELINE_SHA256}  {baseline.APK}\n")

    def verify_with_synthetic_digests(self, inspected=None, aligned=None):
        with (
            patch.object(baseline, "BASELINE_SIZE", self.apk.stat().st_size),
            patch.object(baseline, "digest_file", side_effect=lambda path: baseline.BASELINE_ASSETS[path.name][1]),
            patch.object(baseline, "inspect", return_value=inspected or baseline.BASELINE_SHA256) as inspect,
            patch.object(baseline.subprocess, "run", side_effect=aligned) as run,
        ):
            result = baseline.verify_baseline_assets(self.folder, self.tools)
            inspect.assert_called_once_with(self.apk, self.tools, 99, "2.0.0")
            run.assert_called_once_with([str(self.tools / "zipalign"), "-c", "-P", "16", "4", str(self.apk)], check=True)
            return result

    def test_uses_existing_original_signer_inspector_and_alignment_check(self):
        self.assertEqual(self.verify_with_synthetic_digests(), baseline.BASELINE_SHA256)

    def test_rejects_changed_digest_before_apk_inspection(self):
        with patch.object(baseline, "inspect") as inspect, self.assertRaisesRegex(ValueError, "file is missing or differs"):
            baseline.verify_baseline_assets(self.folder, self.tools)
        inspect.assert_not_called()

    def test_rejects_wrong_original_key_witness_or_alignment(self):
        with self.assertRaisesRegex(ValueError, "original-key identity"):
            self.verify_with_synthetic_digests(inspected="0" * 64)
        with self.assertRaises(subprocess.CalledProcessError):
            self.verify_with_synthetic_digests(aligned=subprocess.CalledProcessError(1, "zipalign"))

    def test_rejects_wrong_release_metadata_even_when_hashes_are_supplied(self):
        payload = json.loads(self.meta.read_text())
        payload["certificateSha256"] = "0" * 64
        self.meta.write_text(json.dumps(payload))
        with self.assertRaisesRegex(ValueError, "metadata differs"):
            self.verify_with_synthetic_digests()


if __name__ == "__main__":
    unittest.main()
