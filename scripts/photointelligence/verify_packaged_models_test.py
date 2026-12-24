import hashlib
from pathlib import Path
import tempfile
import unittest
import warnings
from zipfile import ZipFile
from verify_packaged_models import verify_zip_contents

def digest(data):
    return hashlib.sha256(data).hexdigest()

class PackagedModelsTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.aar = self.root / "ort.aar"
        self.apk = self.root / "candidate.apk"
        self.assets = {"semantic-uint8.onnx": b"model", "licenses/MIT.txt": b"licence"}
        self.native = {"arm64-v8a/libonnxruntime.so": b"native", "x86_64/libonnxruntime4j_jni.so": b"jni"}
        self.pins = {n: (len(v), len(v), digest(v)) for n,v in self.assets.items()}
        self.native_pins = {n: digest(v) for n,v in self.native.items()}
        self.make(self.aar, {"jni/"+n:v for n,v in self.native.items()})
        self.entries = {**{"assets/photointelligence/"+n:v for n,v in self.assets.items()},
                        **{"lib/"+n:v for n,v in self.native.items()}}
    @staticmethod
    def make(path, entries):
        with ZipFile(path, "w") as archive:
            for n,v in entries.items():
                archive.writestr(n,v)
    def verify(self):
        return verify_zip_contents(self.apk,self.aar,self.pins,self.native_pins)
    def test_exact_fixture(self):
        self.make(self.apk,self.entries)
        result=self.verify()
        self.assertEqual(len(result["assets"]),2)
        self.assertEqual(len(result["native"]),2)
    def test_missing_modified_and_extra_model_entries(self):
        name="assets/photointelligence/semantic-uint8.onnx"
        for altered in [{k:v for k,v in self.entries.items() if k!=name},
                        {**self.entries,name:b"wrong"},
                        {**self.entries,"assets/photointelligence/diagnostic.json":b"debug"}]:
            self.make(self.apk,altered)
            with self.assertRaises(ValueError): self.verify()
    def test_native_change_missing_extra_rejected(self):
        name="lib/arm64-v8a/libonnxruntime.so"
        for altered in [{k:v for k,v in self.entries.items() if k!=name},
                        {**self.entries,name:b"wrong"},
                        {**self.entries,"lib/armeabi-v7a/libonnxruntime.so":b"extra"}]:
            self.make(self.apk,altered)
            with self.assertRaises(ValueError): self.verify()
    def test_matching_but_unapproved_extra_abi_in_both_archives_refused(self):
        name = "armeabi-v7a/libonnxruntime.so"
        self.make(self.aar,{**{"jni/"+n:v for n,v in self.native.items()}, "jni/"+name:b"extra"})
        self.make(self.apk,{**self.entries,"lib/"+name:b"extra"})
        with self.assertRaises(ValueError):
            self.verify()
    def test_duplicate_zip_entry_refused(self):
        self.make(self.apk,self.entries)
        with warnings.catch_warnings():
            warnings.simplefilter("ignore",UserWarning)
            with ZipFile(self.apk,"a") as archive:
                archive.writestr("assets/photointelligence/semantic-uint8.onnx",b"model")
        with self.assertRaises(ValueError): self.verify()
    def test_raw_nul_in_model_path_refused(self):
        name="assets/photointelligence/semantic-uint8.onnx"
        altered={k:v for k,v in self.entries.items() if k!=name}
        altered[name+"ZZ"]=self.entries[name]
        self.make(self.apk,altered)
        raw=self.apk.read_bytes()
        old=(name+"ZZ").encode()
        self.assertEqual(raw.count(old),2)
        self.apk.write_bytes(raw.replace(old,name.encode()+bytes([0,90])))
        with self.assertRaises(ValueError): self.verify()
    def test_file_directory_collision_refused(self):
        self.make(self.apk,{**self.entries,"unrelated":b"file","unrelated/child":b"nested"})
        with self.assertRaises(ValueError): self.verify()
    def test_aar_receipt_mismatch_refused(self):
        self.make(self.apk,self.entries)
        self.native_pins["arm64-v8a/libonnxruntime.so"]="a"*64
        with self.assertRaises(ValueError): self.verify()

if __name__=="__main__":
    unittest.main()
