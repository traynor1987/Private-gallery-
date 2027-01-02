"""Synthetic tests for the version-aware exact-source guard.

No actual repository, protected release, network or signing actions are touched.
"""
from pathlib import Path
import os
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import verify_hidden_space_115_preview_scope as scope

GRADLE_BYTES = b"""val novaosVersionCode = 113
val novaosVersionName = "2.6.10"
android { /* exact protected build config */ }
"""
MANIFEST = scope.SOURCE_DIR + "/AndroidManifest.xml"
PROTECTED = scope.CORE_PREFIX + "home2/SpacePreferences.kt"
COMPANION = scope.CORE_PREFIX + "companion/CompanionChat.kt"
NEW = scope.CORE_PREFIX + "companion/CompanionConsentScope.java"
NATIVE = "app/src/nativeMessaging/java/Notifications.kt"
RELEASE = "app/src/release/AndroidManifest.xml"
LIBRARY = "app/libs/verified.aar"
ROOT_CONFIG = "settings.gradle.kts"
EXTRA = {
    "app/src/debug/AndroidManifest.xml": b"debug manifest",
    RELEASE: b"release manifest",
    NATIVE: b"native messaging",
    "app/src/rehearsalEdition/AndroidManifest.xml": b"rehearsal manifest",
    LIBRARY: b"verified library",
    "gradle/wrapper/gradle-wrapper.properties": b"wrapper pins",
    **{path: b"build input" for path in scope.GUARDED_FILES if path != scope.GRADLE},
}
BASE_COUNT = 4 + len(EXTRA)


class CurrentScopeTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.repo = Path(self.temp.name)
        self.git("init", "-q")
        self.git("config", "user.email", "fixture@example.invalid")
        self.git("config", "user.name", "Synthetic fixture")
        for path, content in {
            scope.GRADLE: GRADLE_BYTES,
            MANIFEST: b"<manifest />",
            PROTECTED: b"encrypted scoped preferences",
            COMPANION: b"old companion",
            ".gitignore": b"*.ignored\n",
            **EXTRA,
        }.items():
            self.write(path, content)
        self.commit()
        self.baseline = self.git("rev-parse", "HEAD").strip().decode()
        tree = self.git("rev-parse", "HEAD^{tree}").strip().decode()
        self.pins = {
            COMPANION: (scope.git_blob(b"old companion"), scope.git_blob(b"new companion"),
                        scope.sha256(b"new companion")),
            NEW: (None, scope.git_blob(b"exact added companion"),
                  scope.sha256(b"exact added companion")),
        }
        patches = patch.multiple(scope, BASELINE=self.baseline,
                                 BASELINE_TREE=tree, BUILD113_GRADLE_BLOB=scope.git_blob(GRADLE_BYTES),
                                 pinned_changes=lambda: self.pins)
        patches.start()
        self.addCleanup(patches.stop)

    def git(self, *args):
        return subprocess.check_output(["git", "-C", str(self.repo), *args], stderr=subprocess.PIPE)

    def write(self, path, data):
        target = self.repo / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)

    def commit(self):
        self.git("add", "-A")
        self.git("commit", "-qm", "exact fixture")

    def candidate(self, version=True):
        self.write(COMPANION, b"new companion")
        self.write(NEW, b"exact added companion")
        if version:
            self.write(scope.GRADLE, scope.version_bytes(GRADLE_BYTES))
        self.commit()

    def test_explicit_surface_pin_accepts_only_exact_named_bytes(self):
        path = next(path for path in scope.EXACT_SURFACE_PINS if path != MANIFEST)
        value = (None, scope.git_blob(b"surface"), scope.sha256(b"surface"))
        self.pins[path] = value
        self.candidate()
        self.write(path, b"surface")
        self.commit()
        self.assertEqual(scope.verify(self.repo), ("114", BASE_COUNT + 2))
        self.write(path, b"altered surface")
        self.commit()
        with self.assertRaises(scope.ScopeError):
            scope.verify(self.repo)

    def test_unlisted_noncore_surface_pin_is_rejected(self):
        path = scope.SOURCE_DIR + "/java/unlisted.kt"
        self.pins[path] = (None, scope.git_blob(b"new"), scope.sha256(b"new"))
        self.candidate()
        self.write(path, b"new")
        self.commit()
        with self.assertRaises(scope.ScopeError):
            scope.verify(self.repo)

    def test_certified_113_exact_scope(self):
        self.assertEqual(scope.verify(self.repo), ("113", BASE_COUNT))
        # External reports and test/harness changes cannot be mistaken for product scope.
        self.write("docs/test-reports/readme.txt", b"test-only fixture")
        self.commit()
        self.assertEqual(scope.verify(self.repo), ("113", BASE_COUNT))

    def test_114_exact_version_only_gradle_and_pins(self):
        self.candidate()
        self.assertEqual(scope.verify(self.repo), ("114", BASE_COUNT + 1))

    def test_draft_not_admitted_as_113_and_requires_explicit_local_mode(self):
        self.candidate(version=False)
        with self.assertRaisesRegex(scope.ScopeError, "Committed source scope failed"):
            scope.verify(self.repo)
        self.assertEqual(scope.verify(self.repo, True), ("114-draft-local-only", BASE_COUNT + 1))

    def test_draft_forbidden_in_actions(self):
        with patch.dict(os.environ, {"GITHUB_ACTIONS": "true"}), patch.object(
            sys, "argv", ["verify_hidden_space_current_scope.py", "--draft"]
        ), self.assertRaisesRegex(scope.ScopeError, "Draft mode is forbidden"):
            scope.main()

    def test_changed_hidden_backup_wiring_rejected(self):
        self.candidate()
        self.write(PROTECTED, b"changed protected backup")
        self.commit()
        with self.assertRaisesRegex(scope.ScopeError, "SpacePreferences.kt"):
            scope.verify(self.repo)

    def test_exact_manifest_pin_rejects_unreviewed_permission_and_export_changes(self):
        before = b"<manifest />"
        reviewed = b'<manifest><uses-permission android:name="android.permission.ACCESS_WIFI_STATE"/></manifest>'
        self.pins[MANIFEST] = (scope.git_blob(before), scope.git_blob(reviewed), scope.sha256(reviewed))
        self.candidate()
        self.write(MANIFEST, reviewed)
        self.commit()
        self.assertEqual(scope.verify(self.repo), ("114", BASE_COUNT + 1))
        self.write(MANIFEST, reviewed.replace(b"ACCESS_WIFI_STATE", b"CHANGE_WIFI_STATE"))
        self.commit()
        with self.assertRaisesRegex(scope.ScopeError, "AndroidManifest.xml"):
            scope.verify(self.repo)

    def test_changed_manifest_rejected(self):
        self.candidate()
        self.write(MANIFEST, b'<manifest exported="true"/>')
        self.commit()
        with self.assertRaisesRegex(scope.ScopeError, "AndroidManifest.xml"):
            scope.verify(self.repo)

    def test_unreviewed_companion_bytes_and_additions_rejected(self):
        self.candidate()
        self.write(COMPANION, b"unexpected companion bytes")
        self.write(scope.CORE_PREFIX + "companion/Unlisted.kt", b"unexpected file")
        self.commit()
        with self.assertRaisesRegex(scope.ScopeError, "Unlisted.kt"):
            scope.verify(self.repo)

    def test_new_noncore_component_rejected(self):
        self.candidate()
        self.write(scope.SOURCE_DIR + "/java/OtherFeature.kt", b"new component")
        self.commit()
        with self.assertRaisesRegex(scope.ScopeError, "OtherFeature.kt"):
            scope.verify(self.repo)

    def test_variant_library_and_root_build_inputs_rejected(self):
        self.candidate()
        for path in (NATIVE, RELEASE, LIBRARY, ROOT_CONFIG,
                     "app/src/debug/AndroidManifest.xml", "app/src/rehearsalEdition/AndroidManifest.xml",
                     "gradle/wrapper/gradle-wrapper.properties"):
            self.write(path, b"modified build input")
            self.commit()
            with self.assertRaisesRegex(scope.ScopeError, "unexpected guarded paths"):
                scope.verify(self.repo)
            self.write(path, EXTRA[path])
            self.commit()
        self.assertEqual(scope.verify(self.repo), ("114", BASE_COUNT + 1))

    def test_ignored_file_in_variant_or_library_rejected(self):
        self.candidate()
        for path in ("app/src/nativeMessaging/untracked.ignored",
                     "app/libs/untracked.ignored", "gradle/untracked.ignored"):
            self.write(path, b"ignored build input")
            with self.assertRaisesRegex(scope.ScopeError, "untracked.ignored"):
                scope.verify(self.repo)
            (self.repo / path).unlink()

    def test_deleted_source_file_rejected(self):
        self.candidate()
        (self.repo / PROTECTED).unlink()
        self.commit()
        with self.assertRaisesRegex(scope.ScopeError, "SpacePreferences.kt"):
            scope.verify(self.repo)

    def test_unknown_version_and_changed_gradle_beyond_version_rejected(self):
        for data in (GRADLE_BYTES.replace(b"113", b"115"), scope.version_bytes(GRADLE_BYTES) + b"extra config"):
            self.write(scope.GRADLE, data)
            self.commit()
            with self.assertRaisesRegex(scope.ScopeError, "Unsupported version or unexpected build configuration"):
                scope.verify(self.repo)

    def test_extra_ignored_and_untracked_worktree_file_rejected(self):
        self.candidate()
        self.write(scope.SOURCE_DIR + "/extra.ignored", b"should be ignored by Git but not guard")
        with self.assertRaisesRegex(scope.ScopeError, "extra.ignored"):
            scope.verify(self.repo)

    def test_staged_change_even_if_worktree_restored_rejected(self):
        self.candidate()
        self.write(PROTECTED, b"altered")
        self.git("add", PROTECTED)
        self.write(PROTECTED, b"encrypted scoped preferences")
        with self.assertRaisesRegex(scope.ScopeError, "Staged changes"):
            scope.verify(self.repo)

    def test_unstaged_change_rejected(self):
        self.candidate()
        self.write(PROTECTED, b"altered")
        with self.assertRaisesRegex(scope.ScopeError, "Working-tree source scope failed"):
            scope.verify(self.repo)

    def test_symlink_and_executable_mode_rejected(self):
        self.candidate()
        path = self.repo / PROTECTED
        path.chmod(0o755)
        with self.assertRaisesRegex(scope.ScopeError, "Working-tree source scope failed"):
            scope.verify(self.repo)
        path.unlink()
        path.symlink_to(self.repo / scope.GRADLE)
        with self.assertRaisesRegex(scope.ScopeError, "Guarded non-regular file"):
            scope.verify(self.repo)

    def test_wrong_before_pin_rejected(self):
        self.candidate()
        _, new, digest = self.pins[COMPANION]
        self.pins[COMPANION] = ("0"*40, new, digest)
        with self.assertRaisesRegex(scope.ScopeError, "before-pin differs"):
            scope.verify(self.repo)

    def test_wrong_current_sha256_pin_rejected(self):
        self.candidate()
        old, new, _ = self.pins[COMPANION]
        self.pins[COMPANION] = (old, new, "0"*64)
        with self.assertRaisesRegex(scope.ScopeError, "SHA-256 pin differs"):
            scope.verify(self.repo)

    def test_wrong_frozen_tree_rejected(self):
        with patch.object(scope, "BASELINE_TREE", "0"*40):
            with self.assertRaisesRegex(scope.ScopeError, "tree identity differs"):
                scope.verify(self.repo)

    def test_preview_main_binds_release_base_and_exact_ci_ref(self):
        self.candidate()
        head = self.git("rev-parse", "HEAD").strip().decode()
        tree = self.git("rev-parse", f"{self.baseline}^{{tree}}").strip().decode()
        with patch.multiple(scope, RELEASED_114=self.baseline, RELEASED_114_TREE=tree,
                            __file__=str(self.repo / "scripts" / "verify_hidden_space_115_preview_scope.py")), patch.object(
                                sys, "argv", ["verify_hidden_space_115_preview_scope.py"]), patch.dict(
                                    os.environ, {"GITHUB_ACTIONS": "true", "GITHUB_REF": scope.PREVIEW_REF, "GITHUB_SHA": head}):
            scope.main()
            with patch.dict(os.environ, {"GITHUB_REF": "refs/heads/main"}), self.assertRaisesRegex(
                    scope.ScopeError, "Preview workflow ref differs"):
                scope.main()
            with patch.dict(os.environ, {"GITHUB_SHA": "0" * 40}), self.assertRaisesRegex(
                    scope.ScopeError, "Preview workflow source differs"):
                scope.main()
            with patch.object(scope, "RELEASED_114_TREE", "0" * 40), self.assertRaisesRegex(
                    scope.ScopeError, "Released Build114 tree identity differs"):
                scope.main()

    def test_non_descendant_rejected(self):
        self.git("checkout", "--orphan", "foreign")
        self.git("rm", "-rf", ".")
        self.write("foreign", b"unrelated history")
        self.commit()
        with self.assertRaisesRegex(scope.ScopeError, "does not descend"):
            scope.verify(self.repo)


if __name__ == "__main__":
    unittest.main()
