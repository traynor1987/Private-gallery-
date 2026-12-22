from hashlib import sha256
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

import novaos_build107_package_receipt as proof
import verify_packaged_models as checks


def digest(raw):
    return sha256(raw).hexdigest()


class PackageReceiptTests(unittest.TestCase):
    def setUp(self):
        self.temp = TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.apk = Path(self.temp.name) / "synthetic.apk"
        self.aar = Path(self.temp.name) / "synthetic.aar"
        self.asset = {"small.onnx": b"SYNTHETIC"}
        self.native = {name: name.encode() for name in sorted(proof.ABI_LIBRARIES)}
        self.pins = {n: (len(v), len(v), digest(v)) for n, v in self.asset.items()}
        self.native_pins = {n: digest(v) for n, v in self.native.items()}
        self.write_apk()
        with ZipFile(self.aar, "w") as archive:
            for name, raw in self.native.items():
                archive.writestr("jni/" + name, raw)
        self.aar_sha = checks.file_digest(self.aar)
        self.receipt = {"apk_sha256": checks.file_digest(self.apk), "aar_sha256": self.aar_sha,
                        **checks.verify_zip_contents(self.apk, self.aar, self.pins, self.native_pins)}

    def write_apk(self, extra=None):
        with ZipFile(self.apk, "w") as archive:
            for name, raw in self.asset.items():
                archive.writestr(checks.ASSETS + name, raw)
            for name, raw in self.native.items():
                archive.writestr("lib/" + name, raw)
            if extra:
                archive.writestr(*extra)

    def check(self, receipt=None, **kwargs):
        return proof.verify_receipt(self.apk, json.dumps(self.receipt if receipt is None else receipt).encode(),
                                    kwargs.get("aar", self.aar_sha), self.pins,
                                    kwargs.get("native_pins", self.native_pins), checks)

    def test_exact_canonical_producer_receipt(self):
        self.assertEqual(self.check(), self.receipt)

    def test_wrong_aar(self):
        with self.assertRaisesRegex(ValueError, "receipt or APK"):
            self.check(aar="f"*64)

    def test_wrong_apk_digest(self):
        with self.assertRaisesRegex(ValueError, "receipt or APK"):
            self.check({**self.receipt, "apk_sha256": "f"*64})

    def test_wrong_asset_bytes(self):
        self.asset["small.onnx"] = b"NOT MODEL"
        self.write_apk()
        with self.assertRaises(ValueError):
            self.check()

    def test_extra_asset(self):
        self.write_apk((checks.ASSETS+"extra.onnx", b"not admitted"))
        with self.assertRaisesRegex(ValueError, "inventory differs"):
            self.check()

    def test_unadmitted_weight_outside_photo_directory(self):
        for path in ("assets/other.onnx", "assets/OTHER.GGUF",
                     "res/raw/extra.pt", "small.onnx"):
            with self.subTest(path=path):
                self.write_apk((path, b"not admitted"))
                with self.assertRaisesRegex(ValueError, "Unexpected unadmitted model"):
                    self.check()

    def test_retired_runtime_rejected(self):
        self.write_apk(("lib/arm64-v8a/libprivate_gallery_ai.so", b"retired"))
        with self.assertRaisesRegex(ValueError, "Retired native AI runtime"):
            self.check()

    def test_wrong_native_bytes(self):
        self.native[next(iter(self.native))] = b"modified"
        self.write_apk()
        with self.assertRaisesRegex(ValueError, "digest mismatch"):
            self.check()

    def test_extra_abi(self):
        self.write_apk(("lib/x86/libonnxruntime.so", b"not reviewed"))
        with self.assertRaisesRegex(ValueError, "native inventory differs"):
            self.check()

    def test_missing_pin(self):
        pins = dict(self.native_pins); pins.pop(next(iter(pins)))
        with self.assertRaisesRegex(ValueError, "two-ABI"):
            self.check(native_pins=pins)

    def test_duplicate_receipt_key(self):
        raw = b'{"apk_sha256":1,"apk_sha256":2}'
        with self.assertRaisesRegex(ValueError, "Duplicate"):
            proof.verify_receipt(self.apk, raw, self.aar_sha, self.pins, self.native_pins, checks)


if __name__ == "__main__":
    unittest.main()
