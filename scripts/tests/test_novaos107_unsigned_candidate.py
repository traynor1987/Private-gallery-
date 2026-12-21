#!/usr/bin/env python3
import importlib.util
import pathlib
import tempfile
import unittest
import zipfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("candidate", ROOT / "verify_novaos107_unsigned_candidate.py")
candidate = importlib.util.module_from_spec(spec)
spec.loader.exec_module(candidate)
XML = b'<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="uk.co.traynor.privategallery" android:versionCode="107" android:versionName="2.6.0"><application android:allowBackup="false"><activity android:name=".Example" android:exported="false"/></application></manifest>'


class UnsignedCandidateTest(unittest.TestCase):
    def test_exact_manifest_contract(self):
        self.assertEqual(len(candidate.manifest_contract(XML, XML)), 64)
        for changed in [XML.replace(b'107', b'106'), XML.replace(b'allowBackup="false"', b'allowBackup="true"'),
                        XML.replace(b'exported="false"', b'exported="true"'),
                        XML.replace(b'<application ', b'<application android:debuggable="true" '),
                        XML.replace(b'<application ', b'<application android:testOnly="true" ')]:
            with self.subTest(changed=changed), self.assertRaises(ValueError):
                candidate.manifest_contract(changed, XML)

    def test_source_contract_cannot_be_replaced_by_unreviewed_manifest(self):
        source = b'<manifest xmlns:android="http://schemas.android.com/apk/res/android"><application android:allowBackup="false"><activity android:name=".Example" android:exported="false"/></application></manifest>'
        self.assertEqual(candidate.verify_source_declarations(XML, [source]), 1)
        normalized = XML.replace(b'.Example', b'uk.co.traynor.privategallery.Example')
        self.assertEqual(candidate.verify_source_declarations(normalized, [source]), 1)
        with self.assertRaises(ValueError):
            candidate.verify_source_declarations(XML.replace(b'exported="false"', b'exported="true"'), [source])

    def test_generated_config_rejects_test_flags_and_extra_fields(self):
        fields = {"DEBUG": "false", "APPLICATION_ID": '"uk.co.traynor.privategallery"',
                  "BUILD_TYPE": '"unsignedProductionCandidate"', "VERSION_CODE": "107", "VERSION_NAME": '"2.6.0"',
                  "NOVAOS_SOURCE_BUILD": "107", "HIDDEN_PROTOTYPE": "false", "HIDDEN_ENABLED": "true",
                  "NOVAOS_TEST_EDITION": "false", "ACCEPTANCE_BROWSER_DIAGNOSTICS": "false"}
        text = "package uk.co.traynor.privategallery;\n" + "\n".join("public static final " +
            ("String" if value.startswith('"') else "boolean" if value in ("true", "false") else "int") +
            " " + key + " = " + value + ";" for key, value in fields.items())
        candidate.verify_generated_build_config(text)
        with self.assertRaises(ValueError):
            candidate.verify_generated_build_config(text.replace("NOVAOS_TEST_EDITION = false", "NOVAOS_TEST_EDITION = true"))
        with self.assertRaises(ValueError):
            candidate.verify_generated_build_config(text + "\npublic static final int EXTRA = 1;")

    def test_unsigned_zip_rejects_signature_and_extra_model(self):
        with tempfile.TemporaryDirectory() as directory:
            path = pathlib.Path(directory) / "synthetic.apk"
            def write(extra=None, bytes_=b""):
                with zipfile.ZipFile(path, "w") as archive:
                    for member in candidate.ALLOWED_WEIGHTS:
                        archive.writestr(member, b"fixture only")
                    archive.writestr("lib/arm64-v8a/sample.so", b"fixture")
                    if extra:
                        archive.writestr(extra, bytes_)
            write()
            self.assertEqual(candidate.verify_unsigned_zip(path), ["arm64-v8a"])
            for extra, data in [("META-INF/TEST.SF", b"signature"), ("META-INF/TEST.RSA", b"signature"),
                                ("bad.pt", b"unapproved"), ("lib/arm64-v8a/libprivate_gallery_ai.so", b"retired"),
                                ("anything.bin", candidate.MAGIC)]:
                write(extra, data)
                with self.subTest(extra=extra), self.assertRaises(ValueError):
                    candidate.verify_unsigned_zip(path)
            with zipfile.ZipFile(path, "w") as archive:
                archive.writestr("empty", b"fixture")
            with self.assertRaises(ValueError):
                candidate.verify_unsigned_zip(path)


if __name__ == "__main__":
    unittest.main()

