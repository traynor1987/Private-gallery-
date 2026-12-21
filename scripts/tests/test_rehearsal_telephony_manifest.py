"""Ensure restricted phone/SMS removal markers do not impose hardware requirements."""
from pathlib import Path
import unittest
from xml.etree import ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
ANDROID = "{http://schemas.android.com/apk/res/android}"
TOOLS = "{http://schemas.android.com/tools}"
BLOCKED = {
    "INTERNET", "RECEIVE_BOOT_COMPLETED", "SET_WALLPAPER", "SYSTEM_ALERT_WINDOW",
    "PACKAGE_USAGE_STATS", "ACCESS_NOTIFICATION_POLICY", "POST_NOTIFICATIONS",
    "REQUEST_INSTALL_PACKAGES", "SEND_SMS", "RECEIVE_SMS", "READ_SMS", "RECEIVE_MMS",
    "RECEIVE_WAP_PUSH", "READ_CELL_BROADCASTS", "READ_PHONE_STATE",
}


class RehearsalTelephonyManifestTest(unittest.TestCase):
    def test_optional_telephony_hardware_without_permission_restoration(self):
        manifest = ET.parse(ROOT / "app/src/rehearsalEdition/AndroidManifest.xml").getroot()
        features = [feature for feature in manifest.findall("uses-feature")
                    if feature.get(ANDROID + "name") == "android.hardware.telephony"]
        self.assertEqual(len(features), 1)
        self.assertEqual(features[0].attrib, {
            ANDROID + "name": "android.hardware.telephony",
            ANDROID + "required": "false",
        })
        permissions = [node for node in manifest if node.tag.startswith("uses-permission")]
        names = {f"android.permission.{permission}" for permission in BLOCKED}
        for name in names:
            matching = [node for node in permissions if node.get(ANDROID + "name") == name]
            self.assertEqual(len(matching), 1, name)
            self.assertEqual(matching[0].attrib, {
                ANDROID + "name": name,
                TOOLS + "node": "remove",
            })


if __name__ == "__main__":
    unittest.main()
