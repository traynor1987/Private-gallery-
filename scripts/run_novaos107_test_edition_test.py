import tempfile
from pathlib import Path
import unittest
from run_novaos107_test_edition import CASES,certificate,verify_result,verify_test_manifest,PACKAGE,PRODUCTION_CERT

def fixture(case):
    cls,method=case.split("#")
    status=f"INSTRUMENTATION_STATUS: class={cls}\nINSTRUMENTATION_STATUS: test={method}\n"
    return status+"INSTRUMENTATION_STATUS_CODE: 1\n"+status+"INSTRUMENTATION_STATUS_CODE: 0\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n"

class JourneyGateTests(unittest.TestCase):
    def test_exact_method(self):
        for case in CASES: verify_result(fixture(case),case)
    def test_other_skipped_or_duplicate_refused(self):
        case=CASES[0]
        for output in (fixture(CASES[1]),fixture(case).replace("STATUS_CODE: 0","STATUS_CODE: -3"),fixture(case)*2,"OK (1 test)\nINSTRUMENTATION_CODE: -1"):
            with self.assertRaises(ValueError): verify_result(output,case)
    def test_signer(self):
        fmt=lambda value:f"Number of signers: 1\nSigner #1 certificate SHA-256 digest: {value}\n"
        self.assertEqual(certificate(fmt("a"*64)),"a"*64)
        for output in (fmt(PRODUCTION_CERT),fmt("a"*64).replace("signers: 1","signers: 2"),""):
            with self.assertRaises(ValueError): certificate(output)
    def test_instrumentation_identity(self):
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp)/"manifest.xml"
            xml=f'<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{PACKAGE}.test"><instrumentation android:targetPackage="{PACKAGE}" android:name="androidx.test.runner.AndroidJUnitRunner"/></manifest>'
            p.write_text(xml)
            verify_test_manifest(p)
            p.write_text(xml.replace(f'android:targetPackage="{PACKAGE}"','android:targetPackage="uk.co.traynor.privategallery"'))
            with self.assertRaises(ValueError): verify_test_manifest(p)

if __name__=="__main__": unittest.main()
