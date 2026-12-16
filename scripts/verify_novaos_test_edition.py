"""Verify the signed Test Edition's effective Android manifest."""
import sys
from xml.etree import ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"
PACKAGE = "uk.co.traynor.privategallery.testedition"
DEVICE_FILTERS = {
    "android.intent.category.HOME",
    "android.service.notification.NotificationListenerService",
    "android.accessibilityservice.AccessibilityService",
    "android.telecom.CallScreeningService",
    "android.net.VpnService",
    "android.provider.Telephony.SMS_DELIVER",
    "android.provider.Telephony.WAP_PUSH_DELIVER",
}
BLOCKED_PERMISSIONS = {
    "INTERNET", "RECEIVE_BOOT_COMPLETED", "SET_WALLPAPER", "SYSTEM_ALERT_WINDOW",
    "PACKAGE_USAGE_STATS", "ACCESS_NOTIFICATION_POLICY", "POST_NOTIFICATIONS",
    "REQUEST_INSTALL_PACKAGES", "SEND_SMS", "RECEIVE_SMS", "READ_SMS",
}


def check(path):
    manifest = ET.parse(path).getroot()
    assert manifest.get("package") == PACKAGE
    assert manifest.get(ANDROID + "versionCode") == "106"
    assert manifest.get(ANDROID + "versionName") == "2.5.0-Test-Edition"
    assert not manifest.get(ANDROID + "sharedUserId")
    for element in manifest.findall("uses-permission"):
        assert element.get(ANDROID + "name") not in {
            f"android.permission.{permission}" for permission in BLOCKED_PERMISSIONS
        }
    app = manifest.find("application")
    assert app is not None
    assert app.get(ANDROID + "allowBackup") == "false"
    assert app.get(ANDROID + "debuggable") != "true"
    names = {element.get(ANDROID + "name") for element in app.findall(".//intent-filter/*")}
    assert not names & DEVICE_FILTERS, names & DEVICE_FILTERS
    for provider in app.findall("provider"):
        authorities = (provider.get(ANDROID + "authorities") or "").split(";")
        assert all(authority.startswith(PACKAGE + ".") for authority in authorities), authorities
    by_name = {component.get(ANDROID + "name", "").split(".")[-1]: component for component in app.findall("activity")}
    assert "LauncherActivity" not in by_name
    assert by_name["TestEditionLauncherActivity"].get(ANDROID + "exported") == "true"
    assert by_name["NovaLauncherActivity"].get(ANDROID + "exported") == "false"
    print("Build 106 Test Edition identity, private providers and device-role isolation verified.")


if __name__ == "__main__":
    check(sys.argv[1])
