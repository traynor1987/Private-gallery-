import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import novaos_build103_release_assets as assets


class Assets103(unittest.TestCase):
    def setUp(self):
        folder = TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        self.apk = self.root / assets.APK
        self.apk.write_bytes(b"synthetic fixture")
        self.digest = assets.digest_file(self.apk)
        self.tools = self.root / "tools"
        self.metadata = self.root / assets.METADATA
        self.metadata.write_text(json.dumps(assets.expected_metadata(self.digest, "2.2.1", 103)))
        (self.root / assets.CHECKSUM).write_text(f"{self.digest}  {assets.APK}\n")

    def test_both_versions_require_v2_and_alignment(self):
        with patch.object(assets, "inspect", return_value=self.digest) as inspect, patch.object(assets.subprocess, "run") as align:
            self.assertEqual(self.digest, assets.verify_assets(self.root, self.tools, self.digest))
            inspect.assert_called_once_with(self.apk, self.tools, 103, "2.2.1", signature_min_sdk=24)
            inspect.return_value = assets.PUBLISHED_SHA256
            assets.verify_apk(self.apk, self.tools, assets.PUBLISHED_SHA256, baseline=True)
            inspect.assert_called_with(self.apk, self.tools, 102, "2.2.0", signature_min_sdk=24)
            self.assertEqual(align.call_count, 2)

    def test_wrong_digest_or_extra_assets_rejected(self):
        with patch.object(assets, "inspect", return_value="0"*64), self.assertRaisesRegex(ValueError, "measured upgrade"):
            assets.verify_assets(self.root, self.tools, self.digest)
        (self.root / "extra").touch()
        with self.assertRaisesRegex(ValueError, "inventory"):
            assets.verify_assets(self.root, self.tools, self.digest)

    def test_wrong_certificate_or_version_metadata_rejected(self):
        original = json.loads(self.metadata.read_bytes())
        for change in ({"certificateSha256": "0"*64}, {"versionCode": 103.0}, {"versionName": "2.2.0"}):
            self.metadata.write_text(json.dumps({**original, **change}))
            with self.assertRaisesRegex(ValueError, "metadata"):
                assets.verify_assets(self.root, self.tools, self.digest)

    def test_baseline_requires_original_build102_tag_and_exact_assets(self):
        from novaos_build101_release_assets import url
        self.assertEqual(assets.CANDIDATE_TAG, "v2.2.1")
        tag = "v2.2.0"
        ref = {"ref": f"refs/tags/{tag}", "object": {"type": "commit", "sha": assets.PUBLISHED_SOURCE}}
        release = {"id": 479510827, "tag_name": tag, "draft": False, "prerelease": False, "assets": [
            {"id": identity, "name": name, "size": size, "state": "uploaded",
             "digest": f"sha256:{digest}", "browser_download_url": url(tag, name)}
            for name, (identity, size, digest) in assets.PUBLISHED_ASSETS.items()]}
        assets.published_release(release, ref)
        with self.assertRaisesRegex(ValueError, "Build 102 tag differs"):
            assets.published_release(release, {**ref, "ref": "refs/tags/v2.2.1"})
        release["assets"][0]["digest"] = "sha256:" + "0"*64
        with self.assertRaisesRegex(ValueError, "Build 102 .* differs"):
            assets.published_release(release, ref)
