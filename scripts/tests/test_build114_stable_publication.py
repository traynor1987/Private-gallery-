"""Exercise Build 114's strict stable publication path without GitHub writes."""
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import Mock, call, patch

import publish_verified_novaos as release


TAG = "v2.6.11"
SOURCE = "2b6e0e8a4d68f2b69443f93846c271cd0a8cd25d"
PREDECESSOR = 506643551
DRAFT_ID = 123
CANDIDATE = {
    "version_code": 114,
    "tag": TAG,
    "source": SOURCE,
    "previous_release_id": PREDECESSOR,
}
URL = f"https://github.com/{release.REPO}/releases/tag/{TAG}"


class Build114StablePublication(unittest.TestCase):
    def fixture(self, root):
        # Local synthetic bytes only; production APK verification is separate.
        for name in release.ASSETS:
            (root / name).write_text(name)
        (root / "notes.md").write_text("Synthetic host-test notes")
        assets = [
            {
                "name": name,
                "id": index,
                "state": "uploaded",
                "digest": "sha256:" + release.digest(root / name),
                "browser_download_url":
                    f"https://github.com/{release.REPO}/releases/download/{TAG}/{name}",
            }
            for index, name in enumerate(sorted(release.ASSETS), 601)
        ]
        predecessor = dict(id=PREDECESSOR, draft=False, prerelease=False, tag_name="v2.6.10")
        draft = dict(id=DRAFT_ID, draft=True, prerelease=False, tag_name=TAG, assets=[])
        full = dict(draft, assets=assets)
        stable = dict(full, draft=False, html_url=URL)
        return predecessor, draft, full, stable

    def test_build114_and_tag_independently_require_a_pinned_predecessor(self):
        for candidate in ({"version_code": 114, "tag": TAG},
                          {"version_code": 114, "tag": "v0.0.0"},
                          {"version_code": 1, "tag": TAG}):
            with self.subTest(candidate=candidate), patch.object(release, "gh") as network, \
                    patch.object(release, "find_release") as listing, \
                    patch.object(release, "digest") as digest:
                with self.assertRaisesRegex(ValueError, "exact stable predecessor"):
                    release.publish(candidate, Path("unused"))
                network.assert_not_called()
                listing.assert_not_called()
                digest.assert_not_called()

    def test_build114_tag_readback_is_bounded_and_never_force_pushes(self):
        with patch.object(release, "verify_tag", side_effect=[False, False, False, False, True]) as check, \
                patch.object(release.os, "environ", {}), \
                patch.object(release.subprocess, "run") as push, \
                patch.object(release.time, "sleep") as sleep:
            release.ensure_tag(dict(CANDIDATE))
        push.assert_called_once()
        command = push.call_args.args[0]
        self.assertEqual(command[-1], f"{SOURCE}:refs/tags/{TAG}")
        self.assertNotIn("--force", command)
        self.assertEqual(check.call_count, 5)
        self.assertEqual(sleep.call_args_list, [call(1), call(2), call(4)])

    def test_build114_persists_release_id_only_after_confirmed_strict_publication(self):
        candidate = dict(CANDIDATE)
        events = []
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            previous, draft, full, stable = self.fixture(root)
            reads = iter([previous, RuntimeError("HTTP 404"), draft, previous, previous,
                          full, previous, stable])
            writes = iter([draft, *full["assets"], stable])

            def read(path):
                events.append(("read", path))
                response = next(reads)
                if isinstance(response, Exception):
                    raise response
                return response

            def write(*args):
                self.assertNotIn("release_id", candidate)
                events.append(("write", args[1:4]))
                return json.dumps(next(writes))

            def guard():
                self.assertNotIn("release_id", candidate)
                events.append(("guard",))

            with patch.object(release, "api", side_effect=read) as api, \
                    patch.object(release, "find_release", return_value=None) as listing, \
                    patch.object(release, "gh", side_effect=write) as gh, \
                    patch.object(release, "verify_tag") as tag, \
                    patch.object(release.time, "sleep") as sleep:
                self.assertEqual(URL, release.publish(candidate, root, before_promote=guard))
            self.assertEqual(candidate["release_id"], DRAFT_ID)
            listing.assert_called_once_with(TAG)
            self.assertEqual([c.args[0] for c in api.call_args_list],
                             ["releases/latest", f"releases/{DRAFT_ID}", f"releases/{DRAFT_ID}",
                              "releases/latest", "releases/latest", f"releases/{DRAFT_ID}",
                              "releases/latest", "releases/latest"])
            self.assertEqual(gh.call_args_list[0].args[:4],
                             ("api", "--method", "POST", f"repos/{release.REPO}/releases"))
            endpoint = f"repos/{release.REPO}/releases/{DRAFT_ID}"
            self.assertEqual([c.args[3] for c in gh.call_args_list[1:-1]],
                             [f"https://uploads.github.com/{endpoint}/assets?name={a['name']}"
                              for a in full["assets"]])
            self.assertEqual(gh.call_args_list[-1].args[:4], ("api", "--method", "PATCH", endpoint))
            self.assertEqual(tag.call_count, 3)
            self.assertEqual(sleep.call_args_list, [call(1), call(1)])
            self.assertLess(events.index(("guard",)),
                            events.index(("write", ("--method", "PATCH", endpoint))))
            self.assertEqual(events[events.index(("guard",)) + 1:
                                    events.index(("write", ("--method", "PATCH", endpoint)))],
                             [("read", "releases/latest"), ("read", f"releases/{DRAFT_ID}")])

    def test_build114_never_adopts_existing_release_or_conflicting_predecessor(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            previous, draft, _, _ = self.fixture(root)
            with patch.object(release, "find_release", return_value=draft), \
                    patch.object(release, "verify_tag"), patch.object(release, "gh") as gh:
                with self.assertRaisesRegex(ValueError, "separately authorized pinned recovery"):
                    release.publish(dict(CANDIDATE), root)
                gh.assert_not_called()
            with patch.object(release, "find_release", return_value=None), \
                    patch.object(release, "verify_tag"), patch.object(release, "gh") as gh, \
                    patch.object(release, "api", return_value=dict(previous, id=PREDECESSOR + 1)):
                with self.assertRaisesRegex(ValueError, "expected predecessor"):
                    release.publish(dict(CANDIDATE), root)
                gh.assert_not_called()

    def test_build114_guard_failure_does_not_promote(self):
        candidate = dict(CANDIDATE, release_id=DRAFT_ID)
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            previous, _, full, _ = self.fixture(root)
            with patch.object(release, "api", side_effect=[full, previous]), \
                    patch.object(release, "verify_tag"), patch.object(release, "gh") as gh:
                guard = Mock(side_effect=ValueError("admission changed"))
                with self.assertRaisesRegex(ValueError, "admission changed"):
                    release.publish(candidate, root, before_promote=guard)
                guard.assert_called_once()
                gh.assert_not_called()

    def test_build114_no_release_id_on_unconfirmed_promotion(self):
        candidate = dict(CANDIDATE)
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            previous, draft, full, _ = self.fixture(root)
            with patch.object(release, "find_release", return_value=None), \
                    patch.object(release, "api", side_effect=[previous, draft, previous, previous, full]), \
                    patch.object(release, "verify_tag"), patch.object(release.time, "sleep") as sleep, \
                    patch.object(release, "gh", side_effect=[json.dumps(row) for row in
                                                            [draft, *full["assets"]]] +
                                 [RuntimeError("HTTP 503")]) as gh:
                with self.assertRaisesRegex(ValueError, "draft promotion.*separately authorized pinned recovery"):
                    release.publish(candidate, root)
                self.assertNotIn("release_id", candidate)
                self.assertEqual(gh.call_count, 5)
                sleep.assert_not_called()


if __name__ == "__main__":
    unittest.main()

