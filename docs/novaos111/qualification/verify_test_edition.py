"""Verify Build 111 Test Edition effective manifest; does not sign, install or certify."""
from pathlib import Path
import re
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
    "android.intent.action.RESPOND_VIA_MESSAGE",
}
BLOCKED_PERMISSIONS = {
    "INTERNET", "RECEIVE_BOOT_COMPLETED", "SET_WALLPAPER", "SYSTEM_ALERT_WINDOW",
    "PACKAGE_USAGE_STATS", "ACCESS_NOTIFICATION_POLICY", "POST_NOTIFICATIONS",
    "REQUEST_INSTALL_PACKAGES", "SEND_SMS", "RECEIVE_SMS", "READ_SMS", "RECEIVE_MMS",
    "RECEIVE_WAP_PUSH", "READ_CELL_BROADCASTS", "READ_PHONE_STATE",
}


def check(path):
    if not __debug__:
        raise RuntimeError("Manifest verification must not run with assertions disabled")
    manifest = ET.parse(path).getroot()
    assert manifest.get("package") == PACKAGE
    assert manifest.get(ANDROID + "versionCode") == "111"
    assert manifest.get(ANDROID + "versionName") == "2.6.8-Test-Edition"
    assert not manifest.get(ANDROID + "sharedUserId")
    for element in (node for node in manifest if node.tag.startswith("uses-permission")):
        assert element.get(ANDROID + "name") not in {
            f"android.permission.{permission}" for permission in BLOCKED_PERMISSIONS
        }
    app = manifest.find("application")
    assert app is not None
    assert app.get(ANDROID + "allowBackup") == "false"
    assert app.get(ANDROID + "debuggable") != "true"
    services = {service.get(ANDROID + "name", "").split(".")[-1] for service in app.findall("service")}
    assert not services & {"HiddenTorIsolationService", "SanctuaryGuardianService", "NativeSmsQuickReplyService",
                           "GuardianNotificationListener", "GuardianPhoneScreeningService", "GuardianCloudJob",
                           "SanctuaryAccessibilityService", "CompanionOutsideService"}
    prohibited = {"NativeSmsEntryActivity", "NativeSmsDeliveryReceiver", "NativeMmsNoticeReceiver",
                  "NativeMessagingRoleChangeReceiver", "NativeMmsPduProvider", "NovaReminderReceiver",
                  "GuardianReviewLaterReceiver", "SanctuaryBootReceiver", "SanctuaryDndCleanupReceiver",
                  "BackupDueJob"}
    components = {c.get(ANDROID + "name", "").split(".")[-1] for c in app}
    assert not components & prohibited, components & prohibited
    names = {element.get(ANDROID + "name") for element in app.findall(".//intent-filter/*")}
    assert not names & DEVICE_FILTERS, names & DEVICE_FILTERS
    for provider in app.findall("provider"):
        authorities = (provider.get(ANDROID + "authorities") or "").split(";")
        assert all(authority.startswith(PACKAGE + ".") for authority in authorities), authorities
    by_name = {component.get(ANDROID + "name", "").split(".")[-1]: component for component in app.findall("activity")}
    assert "LauncherActivity" not in by_name
    voice = by_name.get("CompanionOutsideVoiceActivity")
    if voice is not None:
        assert voice.get(ANDROID + "exported") == "false"
        assert voice.get(ANDROID + "excludeFromRecents") == "true"
        assert voice.find("intent-filter") is None
    workspace = by_name["MainActivity"]
    assert workspace.get(ANDROID + "name") == "uk.co.traynor.privategallery.MainActivity"
    assert workspace.get(ANDROID + "exported") == "false"
    assert workspace.get(ANDROID + "enabled") != "false"
    assert by_name["TestEditionLauncherActivity"].get(ANDROID + "exported") == "true"
    assert by_name["NovaLauncherActivity"].get(ANDROID + "exported") == "false"
    print("Build 111 Test Edition identity, private providers and device-role isolation verified.")


def verify_variant_lint(report, log_path, gradle_status):
    """Allow only missing-permission findings from the deliberately restricted variant."""
    logs = Path(log_path).read_text()
    failed_tasks = re.findall(r"^> Task (\S+) FAILED\s*$", logs, re.MULTILINE)
    if gradle_status == 0:
        assert not failed_tasks
        return
    assert failed_tasks == [":app:lintRehearsalEdition"], failed_tasks
    assert "> Task :app:assembleRehearsalEdition" in logs
    errors = [issue for issue in ET.parse(report).getroot().findall("issue")
              if issue.get("severity") in {"Error", "Fatal"}]
    assert errors, "Missing Test Edition lint errors"
    disabled_notifications = {
        "GuardianNotificationListener.kt", "GuardianSafeNotifications.kt",
        "NativeSmsQuickReplyService.kt", "NovaReminderReceiver.kt", "CompanionOutsideService.kt",
    }
    omitted_services = {"HiddenTorIsolationService.kt", "SanctuaryGuardianService.kt", "CompanionOutsideService.kt"}
    seen = []
    for issue in errors:
        assert issue.get("severity") == "Error", issue.attrib
        locations = [location.get("file", "") for location in issue.findall("location")]
        assert len(locations) == 1 and "/app/src/" in locations[0], issue.attrib
        file = Path(locations[0]).name
        rule = issue.get("id")
        message = issue.get("message", "")
        allowed = (
            rule == "NotificationPermission" and file in disabled_notifications and "POST_NOTIFICATIONS" in message
            or rule == "ForegroundServiceType" and file in omitted_services and "startForeground()" in message
            # The overlay contains a removal marker for this otherwise protected permission.
            or rule == "ProtectedPermissions" and locations[0].endswith("/app/src/rehearsalEdition/AndroidManifest.xml")
        )
        assert allowed, (rule, locations, message)
        seen.append((rule, file))
    for rule, file in seen:
        print(f"Restricted Test Edition component: {rule} ({file})")
    print("Test Edition lint contains only the reviewed isolation findings.")


if __name__ == "__main__":
    if sys.argv[1] == "--lint":
        verify_variant_lint(sys.argv[2], sys.argv[3], int(sys.argv[4]))
    else:
        check(sys.argv[1])
