"""Synthetic domain linkage tests only; no hosted origin is authenticated."""
import json
import unittest
from unittest.mock import Mock
import novaos107_domain_semantics as d

def encoded(value): return json.dumps(value,sort_keys=True).encode()

class DomainSemantics(unittest.TestCase):
    def setUp(self):
        self.engineering=b'{"notice_inventory":[]}'
        self.runtime=encoded({"aar_sha256":"r"*64})
        self.admission=encoded({"runtime":{"aar_sha256":"r"*64},
                 "approval":{"review_receipt_sha256":d.sha(self.engineering)}})
        self.scope={"product_source":"a"*40,"product_tree":"b"*40,
          "baseline_source":"c"*40,"baseline_tree":"d"*40,
          "runtime_aar_sha256":"r"*64,"model_admission_sha256":d.sha(self.admission)}
        self.facts={"scope":"SOURCE_MANIFEST_STRUCTURE_ONLY_NOT_EFFECTIVE_APK_OR_CERTIFICATION",
                    "old_sha256":{"main":"old"}}
        self.preview={"scope":"PARTIAL_QUALIFICATION_CONTENT_ONLY","source":self.scope["product_source"],
          "tree":self.scope["product_tree"],"artifact_sha256":"e"*64,
          "full_security_prerequisite_satisfied":False,"actual_restricted_manifest":True,
          "exact_model_runtime_and_notice_package_bytes":True}
        self.release={"scope":"AUTHENTICATED_UNSIGNED_PACKAGE_ONLY","artifact_sha256":"f"*64,
                      "result":{"signed":False,"checks":["no-signer"]}}
        self.members={name:name.encode() for name in (
          "rehearsal-effective-manifest.xml","rehearsal-manifest-check.txt","rehearsal-package.json",
          "producer-reuse.json","runtime-evidence.txt","semantic.json","sensitive.json","debug-package.json",
          "debug-app-signer.txt","debug-test-signer.txt","rehearsal-unsigned.txt","cleanup.txt")}
        self.release_members={"unsigned-producer-reuse.json":self.members["producer-reuse.json"],
          "unsigned-package-receipt.json":encoded({"status":"unsigned-candidate-verified-not-retained",
             "identity":{"signed":False},"apk_retained":False})}
        self.git=Mock(return_value=b"")

    def derive(self):
        return d.derive(".",self.scope,self.facts,self.preview,self.members,self.release,self.release_members,
                        self.admission,self.engineering,self.runtime,self.git)

    def evidence(self,expected):
        # Unresolved domains not satisfied, whatever their placeholder content.
        return {k:encoded(expected.get(k,{"decision":"PASS"})) for k in d.BOUNDARIES}

    def test_bounded_verified_domains_and_exact_pending_inventory(self):
        expected=self.derive()
        result=d.verify_reviewed(expected,self.evidence(expected))
        self.assertEqual(set(result["verified_domains"]),d.SUPPORTED)
        self.assertEqual(set(result["pending_domains"]),{
          "encrypted-backup-compatibility","guardian-camera-sms-notification","recovery","ai-local-authority-no-paid"})
        self.assertFalse(result["full_security_prerequisite_satisfied"])
        self.assertFalse(result["inherited_browser_vpn_runtime_test_claim"])
        self.git.assert_called_once_with(".","diff","--raw","--no-abbrev","--no-renames","-z",
          self.scope["baseline_source"],self.scope["product_source"],"--",*d.BROWSER_PATHS)

    def test_generic_pass_for_any_supported_domain_rejected(self):
        expected=self.derive()
        for name in expected:
            evidence=self.evidence(expected);evidence[name]=encoded({"decision":"PASS"})
            with self.subTest(name=name),self.assertRaisesRegex(ValueError,"facts differ"):
                d.verify_reviewed(expected,evidence)

    def test_changed_git_or_source_or_invalid_preceding_result_rejected(self):
        self.git.return_value=b"changed"
        with self.assertRaisesRegex(ValueError,"source changed"):self.derive()
        self.git.return_value=b""
        for key,value in (("source","bad"),("actual_restricted_manifest",False),
                          ("exact_model_runtime_and_notice_package_bytes",False)):
            old=self.preview[key];self.preview[key]=value
            with self.subTest(key=key),self.assertRaisesRegex(ValueError,"Wrong authenticated focused"):
                self.derive()
            self.preview[key]=old
        self.release["result"]["signed"]=True
        with self.assertRaisesRegex(ValueError,"unsigned package proof"):self.derive()

    def test_swapped_artifact_member_and_canonical_pins_rejected(self):
        expected=self.derive();evidence=self.evidence(expected)
        self.members["semantic.json"]=b"changed"
        with self.assertRaisesRegex(ValueError,"facts differ"):
            d.verify_reviewed(self.derive(),evidence)
        self.release_members["unsigned-producer-reuse.json"]=b"wrong"
        with self.assertRaisesRegex(ValueError,"producer reuse differs"):self.derive()
        self.release_members["unsigned-producer-reuse.json"]=self.members["producer-reuse.json"]
        self.runtime=encoded({"aar_sha256":"wrong"})
        with self.assertRaisesRegex(ValueError,"canonical domain"):self.derive()

if __name__=="__main__":unittest.main()
