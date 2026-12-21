"""Host-only synthetic tests; separately test actual V17 manifest blobs."""
import json
from pathlib import Path
import unittest
from unittest.mock import patch
import novaos_build107_prerequisites as p

def encoded(o):return json.dumps(o,sort_keys=True).encode()

class ReleaseReceiptTests(unittest.TestCase):
    def setUp(self):
        self.scope={"product_source":p.PRODUCT,"runtime_aar_sha256":"a"*64}
        self.xml=b'<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="uk.co.traynor.privategallery" android:versionCode="107" android:versionName="2.6.0"><application android:allowBackup="false"/></manifest>'
        self.ordered={"schema":1,"status":"ordered-inputs-only-not-merged","product_commit":p.PRODUCT}
        self.merge={"schema":1,"status":"manifest-only-review-required-not-packaged","product_commit":p.PRODUCT,
            "candidate_commit":p.RELEASE_DERIVATIVE,"release_input_receipt_sha256":p.sha(encoded(self.ordered)),
            "merged_manifest_sha256":p.sha(self.xml),"manifest_bytes":len(self.xml),"apk_generated":False}
        self.identity={"sha256":"b"*64,"bytes":100,"package":"uk.co.traynor.privategallery","versionCode":107,
            "versionName":"2.6.0","merged_manifest_contract_sha256":p.sha(repr(p.canonical_node(p.ET.fromstring(self.xml))).encode()),
            "expected_manifest_sha256":p.sha(self.xml),"source_manifest_declarations_checked":1,
            "native_abis":["arm64-v8a","armeabi-v7a","x86","x86_64"],"signed":False}
        self.package={"status":"unsigned-candidate-verified-not-retained","product_commit":p.PRODUCT,
            "derivative_commit":p.RELEASE_DERIVATIVE,"identity":self.identity,"runtime_aar_sha256":"a"*64,
            "checks":list(p.RELEASE_CHECKS),"apk_retained":False}
    def check(self):return p.verify_unsigned_candidate(encoded(self.package),encoded(self.merge),encoded(self.ordered),self.xml,self.xml,self.scope)
    def test_bounded_release_evidence_content(self):
        self.assertFalse(self.check()["signed"])
    def test_reject_wrong_scope_signing_lint_and_model(self):
        for obj,k,v in ((self.package,"product_commit","wrong"),(self.identity,"signed",True),
          (self.package,"checks",p.RELEASE_CHECKS[:-1]),(self.package,"runtime_aar_sha256","x"),
          (self.merge,"candidate_commit","wrong"),(self.merge,"apk_generated",True),(self.package,"apk_retained",True)):
            old=obj[k];obj[k]=v
            with self.assertRaises(ValueError):self.check()
            obj[k]=old
    def test_separate_decoded_manifest_not_substituted(self):
        decoded=self.xml.replace(b"<application",b"  <application")
        self.identity["expected_manifest_sha256"]=p.sha(decoded)
        self.identity["merged_manifest_contract_sha256"]=p.sha(repr(p.canonical_node(p.ET.fromstring(decoded))).encode())
        result=p.verify_unsigned_candidate(encoded(self.package),encoded(self.merge),encoded(self.ordered),self.xml,decoded,self.scope)
        self.assertNotEqual(result["merged_manifest_sha256"],result["decoded_manifest_sha256"])
        with self.assertRaises(ValueError):self.check()
    def test_reject_wrong_full_manifest_digest(self):
        self.identity["merged_manifest_contract_sha256"]="0"*64
        with self.assertRaises(ValueError):self.check()
    def test_partial_preview_not_admission(self):
        class MockRepo:
            def __truediv__(self,path):
                class File:
                    def read_bytes(self):
                        if path==p.ADMISSION:
                            return encoded({"approval":{"review_receipt_sha256":p.sha(b"{}")}})
                        return b"{}"
                return File()
        with patch.object(p,"authenticate_partial_preview_content",return_value={"scope":"PARTIAL_QUALIFICATION_CONTENT_ONLY"}):
            with self.assertRaisesRegex(ValueError,"full prerequisite awaits"):
                p.authenticate_precertification(None,None,None,MockRepo(),{},{"preview":b"mock"})
    def test_static_wrong_source_rejected_before_git(self):
        with self.assertRaises(ValueError):
            p.verify_static(Path("."),{"product_source":"wrong","product_tree":p.PRODUCT_TREE},None)

if __name__=="__main__":unittest.main()
