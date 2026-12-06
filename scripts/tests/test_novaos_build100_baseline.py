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


def get_observation(url, status, response):
    return {"method": "GET", "url": url, "status": status, "response": response, "observed_at": "2026-12-06T12:00:19Z"}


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
            "url": f"{baseline.API}/git/refs/tags/v2.0.0",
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
        self.latest = get_observation(baseline.LATEST_RELEASE_URL, 200, self.release)
        self.baseline_ref = get_observation(baseline.BASELINE_TAG_URL, 200, self.tag)
        self.candidate_ref = get_observation(baseline.CANDIDATE_TAG_URL, 404, {
            "message": "Not Found", "documentation_url": baseline.REF_DOCUMENTATION, "status": "404",
        })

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

    def test_pins_the_exact_latest_stable_endpoint(self):
        baseline.verify_latest_baseline_release(self.latest, self.tag)
        for changes in (
            {"url": baseline.LATEST_RELEASE_URL + "?per_page=1"},
            {"url": f"{baseline.API}/releases/tags/v2.0.0"},
            {"url": f"{baseline.API}/releases/{baseline.BASELINE_RELEASE_ID}"},
            {"method": "HEAD"}, {"status": 304}, {"status": 200.0},
        ):
            with self.subTest(changes=changes), self.assertRaisesRegex(ValueError, "exact Build 99 latest stable endpoint"):
                baseline.verify_latest_baseline_release(self.latest | changes, self.tag)

    def test_stable_endpoint_must_still_point_to_build99(self):
        observation = self.latest | {"response": {**self.release, "id": 1, "tag_name": "v2.1.0"}}
        with self.assertRaisesRegex(ValueError, "pinned Build 99 release and tag"):
            baseline.verify_latest_baseline_release(observation, self.tag)

    def test_requires_both_exact_tag_gets_with_expected_statuses(self):
        baseline.verify_release_observations(self.latest, self.baseline_ref, self.candidate_ref)
        minimal = self.candidate_ref | {"response": {"message": "Not Found"}}
        baseline.verify_release_observations(self.latest, self.baseline_ref, minimal)
        for changes in (
            {"url": baseline.BASELINE_TAG_URL.replace("/git/ref/", "/git/refs/")},
            {"url": baseline.BASELINE_TAG_URL + "?ref=v2.0.0"}, {"method": "HEAD"}, {"status": 404},
        ):
            with self.subTest(changes=changes), self.assertRaisesRegex(ValueError, "exact Build 99 tag endpoint"):
                baseline.verify_release_observations(self.latest, self.baseline_ref | changes, self.candidate_ref)
        for changes in (
            {"url": baseline.CANDIDATE_TAG_URL + "-rc"}, {"url": baseline.CANDIDATE_TAG_URL.replace("/ref/", "/matching-refs/")},
            {"method": "HEAD"}, {"status": 200}, {"status": 403}, {"status": 409}, {"status": 429}, {"status": "404"},
        ):
            with self.subTest(changes=changes), self.assertRaisesRegex(ValueError, "exact Build 100 tag endpoint"):
                baseline.verify_release_observations(self.latest, self.baseline_ref, self.candidate_ref | changes)

    def test_rejects_nonstandard_404_bodies_even_at_the_exact_endpoint(self):
        for response in (
            {"message": "Resource not accessible by integration"}, {"message": "Not Found", "status": "403"},
            {"message": "Not Found", "documentation_url": "https://docs.github.com/rest/releases"},
            {"message": "Not Found", "ref": "refs/tags/v2.1.0"}, {},
        ):
            with self.subTest(response=response), self.assertRaisesRegex(ValueError, "GitHub Not Found response"):
                baseline.verify_release_observations(self.latest, self.baseline_ref, self.candidate_ref | {"response": response})

    def test_refuses_changed_release_or_moved_tag(self):
        for changed in ({"id": 1}, {"id": float(baseline.BASELINE_RELEASE_ID)}, {"draft": True},
                        {"prerelease": True}, {"tag_name": "v2.1.0"}):
            with self.subTest(changed=changed), self.assertRaises(ValueError):
                baseline.verify_baseline_release({**self.release, **changed}, self.tag)
        moved_tag = copy.deepcopy(self.tag)
        moved_tag["object"]["sha"] = "0" * 40
        with self.assertRaises(ValueError):
            baseline.verify_baseline_release(self.release, moved_tag)
        for changed in ({"ref": "refs/tags/v2.0.0-rc"}, {"url": baseline.CANDIDATE_TAG_URL},
                        {"object": self.tag["object"] | {"url": "https://example.invalid/commit"}},
                        {"object": self.tag["object"] | {"type": "tag"}}):
            with self.subTest(changed=changed), self.assertRaisesRegex(ValueError, "pinned Build 99 release and tag"):
                baseline.verify_release_observations(self.latest, self.baseline_ref | {"response": self.tag | changed}, self.candidate_ref)

    def test_refuses_wrong_asset_or_download_location(self):
        for changed in (
            {"digest": "sha256:" + "0" * 64}, {"id": 1}, {"state": "new"},
            {"size": 1}, {"size": float(baseline.BASELINE_SIZE)},
            {"id": float(baseline.BASELINE_ASSETS[baseline.APK][0])},
            {"browser_download_url": "https://example.invalid/test.apk"},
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
