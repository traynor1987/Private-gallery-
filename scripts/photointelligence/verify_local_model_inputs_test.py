import hashlib
from pathlib import Path
import tempfile
import unittest
from zipfile import ZipFile

from verify_local_model_inputs import verify_bundle


def pin(data):
    return len(data), len(data), hashlib.sha256(data).hexdigest()


class LocalModelInputsTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        model = self.root / "photointelligence"
        (model / "licenses").mkdir(parents=True)
        self.data = {"semantic.onnx": b"synthetic model", "licenses/notice.txt": b"synthetic notice"}
        for name, data in self.data.items():
            (model / name).write_bytes(data)
        self.pins = {name: pin(data) for name, data in self.data.items()}
        self.runtime = self.root / "runtime.aar"
        self.native = {"arm64-v8a/libonnxruntime.so": b"synthetic library"}
        self.write_runtime(self.native)
        self.native_pins = {name: pin(data)[2] for name, data in self.native.items()}

    def write_runtime(self, native):
        with ZipFile(self.runtime, "w") as out:
            for name, data in native.items():
                out.writestr("jni/" + name, data)
        self.runtime_pin = pin(self.runtime.read_bytes())

    def verify(self):
        return verify_bundle(self.root, self.pins, self.runtime_pin, self.native_pins)

    def test_exact_bundle_does_not_admit_storage_or_distribution(self):
        receipt = self.verify()
        self.assertEqual(receipt["scope"], "LOCAL_BYTE_INVENTORY_ONLY")
        self.assertFalse(receipt["storage_origin_admitted"])
        self.assertFalse(receipt["distribution_admitted"])
        self.assertEqual(receipt["assets"]["semantic.onnx"]["sha256"], self.pins["semantic.onnx"][2])

    def test_missing_extra_and_tampered_assets_fail_closed(self):
        path = self.root / "photointelligence/semantic.onnx"
        path.unlink()
        with self.assertRaises(ValueError):
            self.verify()
        path.write_bytes(b"x" * len(self.data["semantic.onnx"]))
        with self.assertRaises(ValueError):
            self.verify()
        path.write_bytes(self.data["semantic.onnx"])
        (self.root / "unexpected.txt").touch()
        with self.assertRaises(ValueError):
            self.verify()

    def test_symlink_notice_and_runtime_rejected(self):
        notice = self.root / "photointelligence/licenses/notice.txt"
        notice.unlink()
        notice.symlink_to(self.root / "photointelligence/semantic.onnx")
        with self.assertRaises(ValueError):
            self.verify()
        notice.unlink()
        notice.write_bytes(self.data["licenses/notice.txt"])
        self.runtime.unlink()
        self.runtime.symlink_to(notice)
        with self.assertRaises(ValueError):
            self.verify()

    def test_wrong_native_inventory_or_digest_rejected_even_with_new_bundle_pin(self):
        self.write_runtime({"x86_64/libonnxruntime.so": b"unexpected ABI"})
        with self.assertRaises(ValueError):
            self.verify()
        self.write_runtime({"arm64-v8a/libonnxruntime.so": b"wrong bytes"})
        with self.assertRaises(ValueError):
            self.verify()

    def test_runtime_byte_pin_rejected(self):
        self.runtime.write_bytes(b"bad")
        with self.assertRaises(ValueError):
            self.verify()


if __name__ == "__main__":
    unittest.main()
