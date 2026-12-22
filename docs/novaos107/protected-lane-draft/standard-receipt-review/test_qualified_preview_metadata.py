import copy
import io
import json
import unittest
from zipfile import ZipFile
from qualified_preview_metadata import *

A="1"*64; B="2"*64; C="3"*64; D="4"*64
N={"arm64-v8a/libonnxruntime.so":18226400,"arm64-v8a/libonnxruntime4j_jni.so":100632,
   "x86_64/libonnxruntime.so":21892080,"x86_64/libonnxruntime4j_jni.so":90712}
def js(v): return json.dumps(v).encode()
def fixture():
    model={k:{"asset":n,"sha256":A,"size_bytes":10,"source_checkpoint_sha256":B} for k,n in
      (("semantic","semantic-uint8.onnx"),("sensitive","sensitive.onnx"),("tokenizer","tokenizer.json"))}
    receipts=[{"name":f"notice{i}.txt","sha256":B,"size_bytes":12} for i in range(30)]
    adm={"status":"approved","approval":{"owner_all_temporary_qualification_artifact_recipients_confirmed":True},
        "runtime":{"aar_sha256":C},"model_sources":model,"required_notices":{r["name"]:r["sha256"] for r in receipts}}
    pin={"status":"reviewed","aar_sha256":C,"native_sha256":{n:D for n in N}}
    receipt={"owned_runtime":copy.deepcopy(pin),"notice_inventory":receipts}
    assets={r["asset"]:{"bytes":10,"sha256":A} for r in model.values()}
    assets.update({"licenses/"+r["name"]:{"bytes":12,"sha256":B} for r in receipts})
    pack={"apk_sha256":A,"aar_sha256":C,"assets":assets,"native":{n:{"bytes":size,"sha256":D} for n,size in N.items()}}
    kwargs={"source":"1"*40,"tree":"2"*40,"wrapper":"3"*40,"run":1,"admission":adm,"engineering_receipt":receipt,"runtime_pin":pin}
    m={n:b"synthetic fixture only\n" for n in MEMBERS}
    m["provenance.txt"]=f"scope=TEMPORARY_MODEL_EQUIPPED_QUALIFICATION_PREVIEW_ONLY\nrun=1\nattempt=1\nwrapper={kwargs['wrapper']}\nsource={kwargs['source']}\nsource_tree={kwargs['tree']}\n".encode()
    m["debug-package.json"]=m["rehearsal-package.json"]=js(pack)
    m["debug-apk-sha256.txt"]=(f"{A}  app/build/outputs/apk/debug/app-debug.apk\n{B}  app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk\n").encode()
    m["android-inventory.json"]=js({"count":len(CASES),"cases":sorted(CASES),"failures":0,"errors":0,"skipped":0})
    acts="".join(f'<intent-filter><action android:name="androidx.profileinstaller.action.{x}"/></intent-filter>' for x in ("INSTALL_PROFILE","SKIP_FILE","SAVE_PROFILE","BENCHMARK_OPERATION"))
    manifest=f'''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{PACKAGE}" android:versionCode="107" android:versionName="2.6.0-Test-Edition"><application android:allowBackup="false">
<activity android:name="uk.co.traynor.privategallery.MainActivity" android:exported="false"/>
<activity android:name="uk.co.traynor.privategallery.launcher.NovaLauncherActivity" android:exported="false"/>
<activity android:name="uk.co.traynor.privategallery.TestEditionLauncherActivity" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity>
<receiver android:name="androidx.profileinstaller.ProfileInstallReceiver" android:exported="true" android:permission="android.permission.DUMP" android:enabled="true" android:directBootAware="false">{acts}</receiver></application></manifest>'''
    m["rehearsal-effective-manifest.xml"]=manifest.encode()
    m["rehearsal-unsigned.txt"]=b"No V1 signature material or APK signing block\n"
    m["debug-app-signer.txt"]=m["debug-test-signer.txt"]=f"CN=Android Debug\nSigner #1 certificate SHA-256 digest: {A}\n".encode()
    m["lint-scope.txt"]=b"debug_lint=PASS\nrehearsal_lint=PASS_EXISTING_STRICT_POLICY\nactual_release_lint=NOT_RUN_EXISTING_CREDENTIAL_GATE\n"
    m["cleanup.txt"]=b"runner-local binaries and source inputs disposed\n"
    m["device/sdk.txt"]=b"37\n";m["device/android-release.txt"]=b"17\n";m["device/build-fingerprint.txt"]=b"synthetic fingerprint\n"
    m["runtime-evidence.txt"]=b"Owned runtime evidence verified; no AAR emitted\n"
    m["rehearsal-manifest-check.txt"]=b"Build 107 Test Edition identity, private providers and device-role isolation verified.\n"
    for mode,quant,fp_sha,fp_size,key in (
      ("semantic","uint8","41dd51c1d0f7e2fdd829ce0ca4ec5782d8b0c135801c9cb9adea55f8b4184623",94140445,"source_sha256"),
      ("sensitive","int8","9d22d35b12239410b320425179ce3c1fd2a2ff0455254cc0e47ff00404fb6367",22472582,"source_pin")):
        e={"fp32":{"sha256":fp_sha,"bytes":fp_size},quant:{"sha256":A,"bytes":10}}
        m[mode+".json"]=js({"release_admitted":False,"same_run_repeat_fp32":True,"same_run_repeat_"+quant:True,key:B,"exports":[e,e]})
    return m,kwargs

def zipdata(m,duplicate=False):
    f=io.BytesIO()
    with ZipFile(f,"w") as z:
        for n,b in m.items():z.writestr(n,b)
        if duplicate:z.writestr("provenance.txt",m["provenance.txt"])
    return f.getvalue()

class Tests(unittest.TestCase):
    def check(self,m,kw,full=False,duplicate=False):
        raw=zipdata(m,duplicate)
        return (require_full_precertification if full else verify_partial)(raw,expected_artifact_sha256=sha(raw),**kw)
    def test_partial_never_full(self):
        m,k=fixture(); r=self.check(m,k)
        self.assertIs(r["full_security_prerequisite_satisfied"],False)
        with self.assertRaises(ValueError):self.check(m,k,full=True)
    def test_missing_extra_duplicate(self):
        m,k=fixture()
        with self.assertRaises(ValueError):self.check(m,k,duplicate=True)
        m["app.apk"]=b"binary"
        with self.assertRaises(ValueError):self.check(m,k)
        del m["app.apk"];del m["cleanup.txt"]
        with self.assertRaises(ValueError):self.check(m,k)
    def test_wrong_origin_and_attempt(self):
        m,k=fixture(); k["wrapper"]="f"*40
        with self.assertRaises(ValueError):self.check(m,k)
        m,k=fixture();m["provenance.txt"]=m["provenance.txt"].replace(b"attempt=1",b"attempt=2")
        with self.assertRaises(ValueError):self.check(m,k)
    def test_tampered_asset_and_rebuild(self):
        m,k=fixture(); p=parse(m["debug-package.json"]);p["assets"]["semantic-uint8.onnx"]["sha256"]=D
        m["debug-package.json"]=js(p)
        with self.assertRaises(ValueError):self.check(m,k)
        m,k=fixture(); p=parse(m["semantic.json"]);p["exports"][0]["uint8"]["sha256"]=D;m["semantic.json"]=js(p)
        with self.assertRaises(ValueError):self.check(m,k)
    def test_skipped_duplicate_tests(self):
        m,k=fixture(); p=parse(m["android-inventory.json"]);p["skipped"]=1;m["android-inventory.json"]=js(p)
        with self.assertRaises(ValueError):self.check(m,k)
        m,k=fixture();p=parse(m["android-inventory.json"]);p["cases"].append(p["cases"][0]);m["android-inventory.json"]=js(p)
        with self.assertRaises(ValueError):self.check(m,k)
    def test_bad_export_and_permission(self):
        m,k=fixture(); m["rehearsal-effective-manifest.xml"]=m["rehearsal-effective-manifest.xml"].replace(b"</application>",b'<provider android:name="Evil" android:exported="true" android:authorities="other"/></application>')
        with self.assertRaises(ValueError):self.check(m,k)
        m,k=fixture();m["rehearsal-effective-manifest.xml"]=m["rehearsal-effective-manifest.xml"].replace(b"<application ",b'<uses-permission android:name="android.permission.INTERNET"/><application ')
        with self.assertRaises(ValueError):self.check(m,k)
    def test_wrong_signer_cleanup_and_lint(self):
        for n,b in (("debug-test-signer.txt",f"CN=Android Debug\nSigner #1 certificate SHA-256 digest: {B}\n".encode()),("cleanup.txt",b"not verified"),("lint-scope.txt",b"actual_release_lint=PASS")):
            m,k=fixture();m[n]=b
            with self.assertRaises(ValueError):self.check(m,k)
    def test_admission_scope_and_notice(self):
        m,k=fixture();k["admission"]["status"]="pending"
        with self.assertRaises(ValueError):self.check(m,k)
        m,k=fixture();del k["admission"]["required_notices"]["notice1.txt"]
        with self.assertRaises(ValueError):self.check(m,k)

if __name__=="__main__": unittest.main()
