"""Host tests for Build 109's separate Test Edition effective-manifest admission."""
import tempfile
import unittest
from pathlib import Path
from xml.etree import ElementTree as ET
import verify_novaos109_test_edition as verify

ANDROID=verify.ANDROID

def fixture():
    manifest=ET.Element("manifest",{"package":verify.PACKAGE,ANDROID+"versionCode":"109",
        ANDROID+"versionName":"2.6.6-Test-Edition"})
    app=ET.SubElement(manifest,"application",{ANDROID+"allowBackup":"false"})
    for name,exported in [("MainActivity","false"),("TestEditionLauncherActivity","true"),
                          ("launcher.NovaLauncherActivity","false")]:
        ET.SubElement(app,"activity",{ANDROID+"name":"uk.co.traynor.privategallery."+name,
                                     ANDROID+"exported":exported})
    ET.SubElement(app,"provider",{ANDROID+"authorities":verify.PACKAGE+".files"})
    return manifest

class IdentityTests(unittest.TestCase):
    def check(self,manifest):
        with tempfile.TemporaryDirectory() as directory:
            path=Path(directory)/"manifest.xml"
            ET.ElementTree(manifest).write(path,encoding="utf-8")
            verify.check(path)
    def test_exact_109_separate_manifest(self):
        self.check(fixture())
    def test_wrong_version_package_and_debug_refused(self):
        for key,value in [("package","uk.co.traynor.privategallery"),
                          (ANDROID+"versionCode","108"),(ANDROID+"versionName","2.6.5-Test-Edition")]:
            root=fixture();root.set(key,value)
            with self.assertRaises(AssertionError): self.check(root)
        root=fixture();root.find("application").set(ANDROID+"debuggable","true")
        with self.assertRaises(AssertionError): self.check(root)
    def test_outside_companion_and_guardian_refused(self):
        for service in ["CompanionOutsideService","GuardianNotificationListener","SanctuaryGuardianService"]:
            root=fixture();ET.SubElement(root.find("application"),"service",{ANDROID+"name":service})
            with self.assertRaises(AssertionError): self.check(root)
    def test_background_and_sms_components_refused_even_if_disabled(self):
        for tag,name in [("receiver","NovaReminderReceiver"),("receiver","NativeSmsDeliveryReceiver"),
                         ("receiver","NativeMmsNoticeReceiver"),("provider","NativeMmsPduProvider"),
                         ("activity","NativeSmsEntryActivity"),("service","BackupDueJob")]:
            root=fixture()
            ET.SubElement(root.find("application"),tag,{ANDROID+"name":name,ANDROID+"enabled":"false"})
            with self.assertRaises(AssertionError): self.check(root)
        for permission in ["RECEIVE_MMS","RECEIVE_WAP_PUSH","READ_CELL_BROADCASTS","READ_PHONE_STATE"]:
            root=fixture()
            ET.SubElement(root,"uses-permission",{ANDROID+"name":"android.permission."+permission})
            with self.assertRaises(AssertionError): self.check(root)
    def test_overlay_network_or_home_refused(self):
        for name in ["android.permission.SYSTEM_ALERT_WINDOW","android.permission.INTERNET","android.permission.POST_NOTIFICATIONS"]:
            root=fixture();ET.SubElement(root,"uses-permission",{ANDROID+"name":name})
            with self.assertRaises(AssertionError): self.check(root)
        root=fixture();intent=ET.SubElement(root.find("application/activity"),"intent-filter")
        ET.SubElement(intent,"category",{ANDROID+"name":"android.intent.category.HOME"})
        with self.assertRaises(AssertionError): self.check(root)

if __name__=="__main__": unittest.main()
