import io, json, unittest, zipfile
from copy import deepcopy
import v4_origin as subject

def members():
    p=subject.PIN
    cases=sorted(p["expected_cases"])
    out={
      "provenance.txt":("scope=SOURCE_ONLY_DEBUG_DIAGNOSTIC_NO_MODEL_RELEASE_CERTIFICATION\n"
                        f"product={p['source']}\nproduct_tree={p['tree']}\nworkflow_commit={p['wrapper']}\n"
                        f"run={p['run']}\nattempt=1\n").encode(),
      "android-inventory.json":json.dumps({"scope":"SYNTHETIC_DEBUG_DIAGNOSTIC_ONLY","expected":cases,
               "observed":[{"case":x,"status":"pass"} for x in cases],"count":36,"required_count":36,
               "exact":True,"pass":True}).encode(),
      "version-code.txt":b"108\n",
      "version-name.txt":b"2.6.5-TEST-ONLY\n",
      "network-scope.txt":b"fresh emulated device; airplane-mode on; wifi/data off; no API credentials\n",
      "android17-sdk.json":b"{}",
      "debug-apk-sha256.txt":("1"*64+"  app/build/outputs/apk/debug/app-debug.apk\n"+
                              "2"*64+"  app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk\n").encode(),
      "effective-debug-manifest-sha256.txt":("3"*64+"  /temp/app-debug.apk.manifest.xml\n"+
                              "4"*64+"  /temp/app-debug-androidTest.apk.manifest.xml\n").encode(),
    }
    cert=("Signer #1 certificate DN: CN=Android Debug\nSigner #1 certificate SHA-256 digest: "+"5"*64+"\n").encode()
    out["app-debug.apk.debug-certs.txt"]=cert
    out["app-debug-androidTest.apk.debug-certs.txt"]=cert
    return out

def zipped(m, addition=None):
    raw=io.BytesIO()
    with zipfile.ZipFile(raw,"w") as archive:
        for name,data in m.items(): archive.writestr(name,data)
        if addition: archive.writestr(*addition)
    return raw.getvalue()

class TestOrigin(unittest.TestCase):
    def test_partial_only(self):
        result=subject.verify_members(subject.unpack(zipped(members())))
        self.assertIs(result["full_security_prerequisite_satisfied"],False)
        self.assertEqual(len(result["android_cases"]),36)
    def test_unknown_artifact_bytes_rejected(self):
        with self.assertRaises(ValueError):subject.verify_content(zipped(members()))
    def test_duplicate_member_rejected(self):
        with self.assertRaises(ValueError):subject.unpack(zipped(members(),("version-name.txt",b"x")))
    def test_extra_member_rejected(self):
        with self.assertRaises(ValueError):subject.unpack(zipped(members(),("app.apk",b"x")))
    def test_duplicate_json_field_rejected(self):
        m=members()
        m["android-inventory.json"] = b'{"pass":true,'+m["android-inventory.json"][1:]
        with self.assertRaises(ValueError):subject.verify_members(m)
    def test_each_test_status_required(self):
        for status in ("skipped","failure","error"):
            with self.subTest(status=status):
                m=members(); r=json.loads(m["android-inventory.json"])
                r["observed"][0]["status"]=status
                m["android-inventory.json"]=json.dumps(r).encode()
                with self.assertRaises(ValueError):subject.verify_members(m)
    def test_removed_test_rejected(self):
        m=members(); r=json.loads(m["android-inventory.json"]);r["observed"].pop()
        m["android-inventory.json"]=json.dumps(r).encode()
        with self.assertRaises(ValueError):subject.verify_members(m)
    def test_wrong_scope_signer_or_network(self):
        for name in ("provenance.txt","network-scope.txt","app-debug.apk.debug-certs.txt","version-code.txt"):
            with self.subTest(name=name):
                m=members();m[name]=b"corrupt"
                with self.assertRaises(ValueError):subject.verify_members(m)
if __name__=="__main__": unittest.main()
