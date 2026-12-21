import importlib.util,json
from pathlib import Path
import tempfile
import unittest
spec=importlib.util.spec_from_file_location("e",Path(__file__).with_name("manifest-evidence.py"))
e=importlib.util.module_from_spec(spec);spec.loader.exec_module(e)
spec=importlib.util.spec_from_file_location("r",Path(__file__).with_name("verify-reviewed-manifest.py"))
r=importlib.util.module_from_spec(spec);spec.loader.exec_module(r)
def fixture():
    d="b"*64; package="uk.co.traynor.privategallery"
    row={"file":"artifact.aar","id":"org.example:artifact:1","sha256":d,"bytes":1}
    release={"schema":1,"status":"ordered-inputs-only-not-merged","product_commit":e.PRODUCT,
      "agp":"9.3.3","gradle":"9.5.0",
      "source":{"file":"source-main.xml","sha256":"88716c62f104493642cea87013cf62f49526e45d97d6735f4439413f29b3cefe","bytes":1},
      "overlays":[{"file":"overlay-0000.xml","sha256":"0417de3c236c8518a0abc62cb38fee1ab0e400fe4e72972e8e7506da24395053","bytes":1}],
      "properties":{"applicationId":package,"namespace":package,"packageOverride":package,
        "versionCode":107,"versionName":"2.6.0","minSdkVersion":"37","targetSdkVersion":"37","compileSdk":37,
        "maxSdkVersion":None,"profileable":False,"testOnly":False,"extractNativeLibs":False,
        "warningsAsErrors":False,"optionalFeatures":[],"disallowSdkVersionsInUsesSdkInManifest":True,"placeholders":{}},
      "ordered_dependency_manifests":[{**row,"file":"dependency-0000.xml","priority":0,"aar_sha256":d,"aar_file":"artifact.aar"}],
      "runtime_artifacts":[row],"merger_toolchain_artifacts":[row]}
    xml=b'<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="uk.co.traynor.privategallery" android:versionCode="107" android:versionName="2.6.0"><application android:allowBackup="false"/></manifest>'
    rr=json.dumps(release).encode()
    candidate={"schema":1,"status":"manifest-only-review-required-not-packaged","product_commit":e.PRODUCT,
      "candidate_commit":e.CANDIDATE,"release_input_receipt_sha256":e.digest(rr),
      "merged_manifest_sha256":e.digest(xml),"manifest_bytes":len(xml),"apk_generated":False}
    return dict(zip(e.NAMES,[rr,json.dumps(candidate).encode(),xml]))
class EvidenceTests(unittest.TestCase):
    def test_exact_static_inventory(self):
        d=fixture();self.assertEqual(e.validate(d),{k:e.digest(v) for k,v in d.items()})
    def test_reject_modified_xml(self):
        d=fixture();d[e.NAMES[2]]=d[e.NAMES[2]].replace(b'false',b'true')
        with self.assertRaises(ValueError):e.validate(d)
    def test_reject_private_path(self):
        d=fixture();row=json.loads(d[e.NAMES[0]]);row["runtime_artifacts"][0]["id"]="/home/runner/private"
        d[e.NAMES[0]]=json.dumps(row).encode()
        with self.assertRaises(ValueError):e.validate(d)
    def test_unbound_review_fails_before_fetch(self):
        with tempfile.TemporaryDirectory() as tmp:
            pin=Path(tmp)/"pin.json";pin.write_text('{"status":"UNBOUND"}')
            with self.assertRaises(ValueError):r.review(pin,Path(tmp)/"missing.xml")
if __name__=="__main__":unittest.main()
