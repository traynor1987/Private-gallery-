"""Verify that a PASS summary cannot substitute for the protected raw witnesses."""

from hashlib import sha256
from io import BytesIO
import json
from unittest import TestCase
from unittest.mock import patch
from zipfile import ZipFile

import novaos_build99_rehearsal as protected
import novaos_build100_runtime as runtime


SOURCE = "1" * 40
TREE = "2" * 40
APP = "4" * 64
TEST = "5" * 64
LIBRARIES = {abi: "6" * 64 for abi in protected.TOR_ABIS}


def packed(entries):
    buffer = BytesIO()
    with ZipFile(buffer, "w") as archive:
        for name, entry in entries.items():
            archive.writestr(name, json.dumps(entry) if isinstance(entry, dict) else entry)
    return buffer.getvalue()


class RuntimeArchiveTest(TestCase):
    def setUp(self):
        self.provenance = json.dumps({
            "native_sha256": LIBRARIES, "aar_sha256": protected.TOR_AAR_SHA256,
        }).encode()
        self.provenance_digest = sha256(self.provenance).hexdigest()
        actual_tor = {
            "source": SOURCE, "sdk": 37, "result": "PASS", "test": protected.JNI_REFUSAL,
            "package_primary_abi": "arm64-v8a", "arm64_16k_load_segments": 1,
            "process": {"abi": "arm64-v8a", "process_64_bit": True, "elf_machine": 183,
                        "libtor_sha256": LIBRARIES["arm64-v8a"]},
            "installed_apk_sha256": APP, "installed_test_apk_sha256": TEST,
            "provenance_sha256": self.provenance_digest, "aar_sha256": protected.TOR_AAR_SHA256,
        }
        self.entries = {
            "full99/receipt.json": {
                "source_sha": SOURCE, "source_tree": TREE, "version_code": 100, "version_name": "2.1.0",
                "api_level": 37, "decision": "PASS", "debug_apk_version_code": 71,
                "debug_apk_version_name": "1.7.38.7-TEST-ONLY", "debug_apk_sha256": APP,
                "tor_provenance_sha256": self.provenance_digest, "tor_aar_sha256": protected.TOR_AAR_SHA256,
                "arm64_runtime_receipt_sha256": sha256(json.dumps(actual_tor).encode()).hexdigest(),
                "arm64_libtor_sha256": LIBRARIES["arm64-v8a"],
                "tor_origin_completed_gets": dict.fromkeys(protected.TOR_LIVE_CASES, 1),
                "tor_refusal_cases": sorted(protected.TOR_REFUSALS),
            },
            "full99/source-sha.txt": SOURCE,
            "full99/source-tree.txt": TREE,
            "full99/sdk.txt": "37",
            "full99/runtime-exit-status.txt": "0",
            "full99/arm64/verified.json": actual_tor,
            "full99/tor-distribution.json": {
                "aar_sha256": protected.TOR_AAR_SHA256,
                "source_native_sha256": {f"jni/{abi}/libtor.so": digest for abi, digest in LIBRARIES.items()},
                "apk_native_sha256": {f"lib/{abi}/libtor.so": digest for abi, digest in LIBRARIES.items()},
            },
            "full99/debug-inputs.sha256": (
                APP + "  app/build/outputs/apk/debug/app-debug.apk\n"
                + TEST + "  app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk\n"
            ),
            "full99/tor-publication.json": {
                "ready": True, "outstanding_uploads": 0, "failures": 0, "directories": 2,
            },
        }
        for index, (case, (path, size, body_hash)) in enumerate(protected.TOR_LIVE_CASES.items(), 1):
            self.entries[f"full99/broad-results/batch-{index}/origin-receipt.json"] = {
                "case": case, "path": path, "observer_installed": True,
                "begin_utc_ns": 1, "end_utc_ns": 4, "fixture_gets": 1,
                "events": [
                    {"path": path, "pid": 1, "request": 1, "utc_ns": 2, "phase": "received"},
                    {"path": path, "pid": 1, "request": 1, "utc_ns": 3, "phase": "written",
                     "status": 200, "size": size, "sha256": body_hash},
                ],
            }
        self.enterContext(patch.object(runtime, "commit_tree", return_value=TREE))
        self.enterContext(patch.object(protected, "TOR_PROVENANCE_SHA256", self.provenance_digest))
        self.enterContext(patch.object(protected, "regular_blob", return_value=self.provenance))

    def check(self):
        data = packed(self.entries)
        return runtime.verify_archived_runtime(data, SOURCE, TREE, sha256(data).hexdigest())

    def test_uses_the_existing_protected_raw_verifier(self):
        # Exercise the original validator's raw origin/ARM64 checks with a
        # small parity fixture. Genuine device reports are validated separately.
        with patch.object(runtime, "verify_device_reports") as device:
            result = self.check()
            self.assertEqual(result["raw_runtime"], "PASS")
            device.assert_called_once()

    def test_pass_summary_rejects_missing_raw_origin_or_arm64(self):
        for path, message in (
            ("full99/broad-results/batch-1/origin-receipt.json", "raw controlled onion receipts"),
            ("full99/arm64/verified.json", "Missing unique full99/arm64/verified.json"),
        ):
            with self.subTest(path=path), patch.dict(self.entries, clear=False):
                del self.entries[path]
                with self.assertRaisesRegex(ValueError, message):
                    self.check()

    def test_pass_summary_rejects_missing_genuine_device_report(self):
        self.entries["full99/media-before.json"] = {
            "source_sha": SOURCE, "sdk": "37", "qemu": "1", "selinux": "Enforcing", "avcdec": "0",
        }
        with self.assertRaisesRegex(ValueError, "Missing unique full99/media-after.json"):
            self.check()

    def test_rejects_arm64_witness_for_a_different_installed_apk(self):
        arm = self.entries["full99/arm64/verified.json"]
        arm["installed_apk_sha256"] = "8" * 64
        self.entries["full99/receipt.json"]["arm64_runtime_receipt_sha256"] = sha256(json.dumps(arm).encode()).hexdigest()
        with self.assertRaisesRegex(ValueError, "ARM64 Android 17 execution or exact installed input differs"):
            self.check()

    def test_rejects_different_archive_bytes_before_reading_git(self):
        with patch.object(runtime, "commit_tree") as tree, self.assertRaisesRegex(ValueError, "exact full archive pin"):
            runtime.verify_archived_runtime(packed(self.entries), SOURCE, TREE, "a" * 64)
        tree.assert_not_called()
