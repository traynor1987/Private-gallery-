"""Inactive draft tests: synthetic controls, not a Build107 approval receipt."""
import sys
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET
sys.path.insert(0,str(Path(__file__).resolve().parents[4]/"scripts"))
from novaos_build107_scope_evidence import *


def effective(rehearsal=False):
    root=ET.Element("manifest", {"package":PACKAGE+(".testedition" if rehearsal else ""),
                ANDROID+"versionCode":"107", ANDROID+"versionName":"2.6.0"+("-Test-Edition" if rehearsal else "")})
    app=ET.SubElement(root,"application",{ANDROID+"debuggable":"false"})
    if not rehearsal:
        for tag,names in COMPONENTS.items():
            for name in names:
                attrs={ANDROID+"name":PACKAGE+name,ANDROID+"enabled":"false"}
                if name in SMS_SIGNATURE_PERMISSIONS:
                    attrs[ANDROID+"permission"]=SMS_SIGNATURE_PERMISSIONS[name]
                if name.endswith("CompanionOutsideService"):
                    attrs.update({ANDROID+"exported":"false",ANDROID+"stopWithTask":"true",
                                  ANDROID+"foregroundServiceType":"specialUse"})
                ET.SubElement(app,tag,attrs)
    return root

class EffectiveBoundary(unittest.TestCase):
    def check(self,root,rehearsal=False):
        return verify_effective_manifest(ET.tostring(root),rehearsal=rehearsal)
    def test_both_critical_boundaries(self):
        self.assertEqual(self.check(effective())["package"],PACKAGE)
        self.assertEqual(self.check(effective(True),True)["package"],PACKAGE+".testedition")
    def test_debug_identity_and_edition_confusion_rejected(self):
        root=effective()
        root.find("application").set(ANDROID+"debuggable","true")
        with self.assertRaises(ValueError): self.check(root)
        with self.assertRaises(ValueError): self.check(effective(),True)
        with self.assertRaises(ValueError): self.check(effective(True))
    def test_sms_enabled_or_unprotected_rejected(self):
        for attr,value in ((ANDROID+"enabled","true"),(ANDROID+"permission","arbitrary")):
            root=effective()
            root.find("application").find("receiver").set(attr,value)
            with self.assertRaises(ValueError):self.check(root)
    def test_test_edition_role_or_permission_rejected(self):
        root=effective(True)
        ET.SubElement(root,"uses-permission-sdk-23",{ANDROID+"name":"android.permission.READ_SMS"})
        with self.assertRaises(ValueError):self.check(root,True)
        root=effective(True)
        ET.SubElement(root.find("application"),"activity",{ANDROID+"name":".launcher.NativeSmsEntryActivity"})
        with self.assertRaises(ValueError):self.check(root,True)
    def test_companion_export_and_duplicate_rejected(self):
        root=effective()
        c=[n for n in root.find("application") if n.get(ANDROID+"name").endswith("CompanionOutsideService")][0]
        c.set(ANDROID+"exported","true")
        with self.assertRaises(ValueError):self.check(root)
        root=effective()
        app=root.find("application")
        app.append(app[0])
        with self.assertRaises(ValueError):self.check(root)
    def test_opaque_and_doctype_denied(self):
        with self.assertRaises(ValueError):verify_effective_manifest(b"<!DOCTYPE manifest><manifest/>",rehearsal=True)
    def test_subcheck_has_no_full_approval(self):
        self.assertNotIn("PASS",str(self.check(effective())))

if __name__=="__main__":unittest.main()
