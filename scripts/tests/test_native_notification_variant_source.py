"""Source-level guard for the restricted native message notification boundary."""
from pathlib import Path
import re
import subprocess
import tempfile
import unittest
from xml.etree import ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
NAME = "uk/co/traynor/privategallery/core/messaging/NativeMessagingNotification.kt"
ANDROID = "{http://schemas.android.com/apk/res/android}"
TOOLS = "{http://schemas.android.com/tools}"


class RestrictedNativeNotificationTest(unittest.TestCase):
    def test_implementation_is_only_in_intended_variants(self):
        gradle = (ROOT / "app/build.gradle.kts").read_text()
        mappings = re.findall(
            r'sourceSets\.named\("([^"]+)"\) \{ kotlin\.directories \+= "src/nativeMessaging/java" \}',
            gradle,
        )
        self.assertEqual(mappings, ["debug", "release"])
        self.assertEqual(gradle.count('"src/nativeMessaging/java"'), 2)
        actual = {p.relative_to(ROOT / "app/src").as_posix()
                  for p in (ROOT / "app/src").rglob("NativeMessagingNotification.kt")}
        self.assertEqual(actual, {"nativeMessaging/java/" + NAME, "rehearsalEdition/java/" + NAME})

    def test_restricted_implementation_is_inert(self):
        source = (ROOT / "app/src/rehearsalEdition/java" / NAME).read_text()
        code = re.sub(r"/\*\*.*?\*/", "", source, flags=re.S)
        self.assertEqual(code.split(), (
            "package uk.co.traynor.privategallery.core.messaging "
            "import android.content.Context "
            "internal fun notifyNativeMessage(app: Context) = Unit "
            "internal fun clearNativeMessageReminder(app: Context) = Unit"
        ).split())

    def test_production_posting_guards_precede_notification_side_effects(self):
        source = (ROOT / "app/src/nativeMessaging/java" / NAME).read_text()
        guards = (
            "app.packageName != NOVA_PACKAGE",
            "app.getSystemService(UserManager::class.java)?.isUserUnlocked != true",
            "app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED",
            ") return",
            "SanctuaryStore.get(app).refresh() != null || !NativeSms(app).hasRole()",
            "if (!manager.areNotificationsEnabled()) return",
            "manager.createNotificationChannel(",
            "manager.notify(",
        )
        positions = [source.index(guard) for guard in guards]
        self.assertEqual(positions, sorted(positions))
        self.assertEqual(source.count("manager.notify("), 1)

    def test_production_vpn_audit_scans_the_moved_source_root(self):
        audit = ROOT / "scripts/verify_production_vpn_path.sh"
        with tempfile.TemporaryDirectory() as scratch:
            fixture = Path(scratch)
            paths = ("app/src/main", "app/src/nativeMessaging", "gradle", ".github/workflows", "docs")
            for path in paths:
                (fixture / path).mkdir(parents=True, exist_ok=True)
            (fixture / "app/build.gradle.kts").write_text("// fixture")
            (fixture / "gradle/libs.versions.toml").write_text('wireguard = "com.wireguard.android:tunnel"')
            (fixture / "NOTICE").touch()
            (fixture / "docs/WIREGUARD_DEPENDENCIES.md").touch()
            clean = subprocess.run(["bash", str(audit)], cwd=fixture, capture_output=True, text=True)
            self.assertEqual(clean.returncode, 0, clean.stdout + clean.stderr)
            # An adversarial synthetic source in the new production root must
            # still trigger the existing scanner, not evade it by being moved.
            (fixture / "app/src/nativeMessaging/probe.kt").write_text("// private-gallery-openvpn2")
            rejected = subprocess.run(["bash", str(audit)], cwd=fixture, capture_output=True, text=True)
            self.assertNotEqual(rejected.returncode, 0)
            self.assertIn("FAIL: OpenVPN or AGPL material", rejected.stdout + rejected.stderr)

    def test_manifest_still_removes_notification_and_native_role_components(self):
        main = ET.parse(ROOT / "app/src/main/AndroidManifest.xml").getroot()
        restricted = ET.parse(ROOT / "app/src/rehearsalEdition/AndroidManifest.xml").getroot()
        permission = "android.permission.POST_NOTIFICATIONS"
        self.assertIn(permission, {e.get(ANDROID + "name") for e in main.findall("uses-permission")})
        self.assertIn(permission, {e.get(ANDROID + "name") for e in restricted.findall("uses-permission")
                                   if e.get(TOOLS + "node") == "remove"})
        app = restricted.find("application")
        self.assertIsNotNone(app)
        removed = {e.get(ANDROID + "name") for e in app if e.get(TOOLS + "node") == "remove"}
        self.assertTrue({
            ".launcher.NativeSmsEntryActivity", ".core.messaging.NativeSmsQuickReplyService",
            ".core.messaging.NativeSmsDeliveryReceiver", ".core.messaging.NativeMmsNoticeReceiver",
            ".core.messaging.NativeMessagingRoleChangeReceiver", ".core.messaging.NativeMmsPduProvider",
        } <= removed)


if __name__ == "__main__":
    unittest.main()
