"""Independent verifier for model-free Restore Only probe, not admitted Test Edition."""
from pathlib import Path
from zipfile import ZipFile
import hashlib
import re
import sys
from xml.etree import ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"
PACKAGE = "uk.co.traynor.privategallery.restoreedition"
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
    if sys.flags.optimize: raise ValueError("Optimized verification forbidden")
    manifest = ET.parse(path).getroot()
    assert manifest.get("package") == PACKAGE
    assert manifest.get(ANDROID + "versionCode") == "107"
    assert manifest.get(ANDROID + "versionName") == "2.6.0-Restore-Only"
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
    workspace = by_name["MainActivity"]
    assert workspace.get(ANDROID + "name") == "uk.co.traynor.privategallery.MainActivity"
    assert workspace.get(ANDROID + "exported") == "false"
    assert workspace.get(ANDROID + "enabled") != "false"
    assert by_name["TestEditionLauncherActivity"].get(ANDROID + "exported") == "true"
    assert by_name["NovaLauncherActivity"].get(ANDROID + "exported") == "false"
    print("Build 107 Restore Only identity, private providers and device-role isolation verified.")


def check_apk(path):
    if sys.flags.optimize: raise ValueError("Optimized verification forbidden")
    if path.is_symlink() or not path.is_file(): raise ValueError("Invalid APK")
    seen=set()
    with ZipFile(path) as archive:
        for entry in archive.infolist():
            name=entry.filename
            parts=name.rstrip("/").split("/")
            if name.startswith("/") or "\\" in name or name.rstrip("/") in seen or any(p in ("", ".", "..") for p in parts) or entry.orig_filename != name:
                raise ValueError("Ambiguous ZIP entry")
            seen.add(name.rstrip("/"))
            lower=name.lower()
            if (lower.startswith("assets/photointelligence/") or lower.endswith((".onnx",".traineddata",".tflite",".safetensors",".gguf"))
                or "onnxruntime" in lower):
                raise ValueError("Forbidden runtime or model payload: "+name)
            if re.fullmatch(r"classes(?:[0-9]+)?\.dex",name):
                if entry.file_size > 100_000_000: raise ValueError("DEX exceeds validation bound")
                if b"Lai/onnxruntime/" in archive.read(entry):
                    raise ValueError("Forbidden ORT API in DEX")
        if not any(re.fullmatch(r"classes(?:[0-9]+)?\.dex",name) for name in seen):
            raise ValueError("Missing application DEX")
    with path.open("rb") as stream:
        return hashlib.file_digest(stream,"sha256").hexdigest()

def verify_variant_lint(report, log_path, gradle_status):
    """Allow only missing-permission findings from the deliberately restricted variant."""
    logs = Path(log_path).read_text()
    failed_tasks = re.findall(r"^> Task (\S+) FAILED\s*$", logs, re.MULTILINE)
    if gradle_status == 0:
        assert not failed_tasks
        return
    assert failed_tasks == [":app:lintRestoreEdition"], failed_tasks
    assert "> Task :app:assembleRestoreEdition" in logs
    errors = [issue for issue in ET.parse(report).getroot().findall("issue")
              if issue.get("severity") in {"Error", "Fatal"}]
    assert errors, "Missing Restore Only lint errors"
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
        print(f"Restricted Restore Only component: {rule} ({file})")
    print("Restore Only lint contains only the reviewed isolation findings.")


if __name__=="__main__":
    if sys.flags.optimize: raise ValueError("Optimized verification forbidden")
    if sys.argv[1]=="--lint": verify_variant_lint(sys.argv[2],sys.argv[3],int(sys.argv[4]))
    else: raise ValueError("Unsupported verifier invocation")
