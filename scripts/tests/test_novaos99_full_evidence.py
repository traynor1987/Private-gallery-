from pathlib import Path
import copy
import hashlib
import json
import sys
import tempfile
import unittest
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from build99_tor_origin import (LIFECYCLE, PACKAGE, PRIVATE_APP_CHECKS, PRIVATE_APP_RESULT, collect_private_apps,
                                validate as validate_origin)
from verify_novaos99_full_evidence import discovered_cases, exact_cases, integrated_tor_binary_evidence, sha256_file, xml_cases


class CompleteAndroidEvidenceTest(unittest.TestCase):
    name = "uk.co.traynor.privategallery.ExampleTest"

    def result(self, *names, declared=None):
        records = []
        for name in names:
            records.extend((f"INSTRUMENTATION_STATUS: class={self.name}",
                            f"INSTRUMENTATION_STATUS: test={name}",
                            "INSTRUMENTATION_STATUS_CODE: 1"))
        return "\n".join([*records, f"OK ({declared or len(names)} tests)", "INSTRUMENTATION_CODE: -1"])

    def test_discovery_requires_complete_unique_test_inventory(self):
        self.assertEqual(discovered_cases(self.result("first", "second")),
                         {self.name + "#first", self.name + "#second"})
        with self.assertRaisesRegex(ValueError, "count mismatch"):
            discovered_cases(self.result("first", "second", declared=3))
        with self.assertRaisesRegex(ValueError, "Duplicate discovered"):
            discovered_cases(self.result("first", "first"))
        with self.assertRaisesRegex(ValueError, "Incomplete"):
            discovered_cases(self.result("first", "second").replace("INSTRUMENTATION_CODE: -1", ""))

    def test_controlled_origin_requires_exact_response_on_observed_request(self):
        case = LIFECYCLE + "#realMainVpnTorVpnSwitchRetiresOldProcessAndDoesNotRestoreCookies"
        received = dict(pid=7, request=37, utc_ns=20, path="/script-probe", phase="received")
        written = dict(received, phase="written", utc_ns=21, status=200, size=86,
                       sha256="5494e1b646a7931609dc8eeb4857c76e8bab5d3336709d8e27aac0ea8c944bc0")
        receipt = dict(case=case, path="/script-probe", observer_installed=True,
                       begin_utc_ns=10, end_utc_ns=30, fixture_gets=1, events=[received, written])
        self.assertEqual(validate_origin(receipt, case), 1)
        for changes in ({"status": 503}, {"pid": 8}, {"sha256": "0" * 64},
                        {"path": "/"}, {"size": 1}, {"utc_ns": 9}):
            invalid = copy.deepcopy(receipt)
            invalid["events"][1].update(changes)
            with self.subTest(changes=changes), self.assertRaises(ValueError):
                validate_origin(invalid, case)
        with self.assertRaises(ValueError):
            validate_origin(dict(receipt, events=[received]), case)

    def test_private_apps_archives_only_the_reviewed_outputs_and_requires_the_android_result(self):
        with tempfile.TemporaryDirectory() as tmp:
            batch = Path(tmp) / "batch"
            additional = Path(tmp) / "additional"
            batch.mkdir()
            additional.mkdir()
            (additional / "unrelated.png").write_bytes(b"unrelated")
            diagnostic = "private-apps-tor-readiness178-failure.json"
            (additional / diagnostic).write_text('{"address_matches":false}')
            with self.assertRaisesRegex(ValueError, "Missing"):
                collect_private_apps(additional, batch)
            self.assertEqual({p.name for p in batch.iterdir()}, {diagnostic})
            record = {key: True for key in PRIVATE_APP_CHECKS} | {
                "mode": "TOR_ONLY",
                "second_public_pwa_discovery": True,
                "second_saved_as_website_fallback": False,
                "second_discovery_scope_present": True,
                "second_discovery_report":
                    "Compatible private web app: standalone. Runs inside Private Gallery; "
                    "push and background execution are unsupported.",
            }
            result = additional / PRIVATE_APP_RESULT
            result.write_text(json.dumps(record | {"owner_isolation": False}))
            with self.assertRaisesRegex(ValueError, "Incomplete"):
                collect_private_apps(additional, batch)
            (additional / diagnostic).unlink()
            result.write_text(json.dumps(record))
            collect_private_apps(additional, batch)
            self.assertEqual((batch / PRIVATE_APP_RESULT).read_bytes(), result.read_bytes())
            self.assertFalse((batch / "unrelated.png").exists())
            nested = additional / "second"
            nested.mkdir()
            (nested / PRIVATE_APP_RESULT).write_text(json.dumps(record))
            with self.assertRaisesRegex(ValueError, "Duplicate"):
                collect_private_apps(additional, batch)

    def test_integrated_tor_evidence_requires_installed_and_packaged_bytes_for_exact_source(self):
        with tempfile.TemporaryDirectory() as tmp:
            build = Path(tmp)
            output = build / "full99"
            (output / "arm64").mkdir(parents=True)
            apk = build / "app.apk"
            provenance = build / "provenance.json"
            test = build / "outputs/apk/androidTest/debug/app-debug-androidTest.apk"
            test.parent.mkdir(parents=True)
            test.write_bytes(b"test fixture")
            abis = ("x86", "x86_64", "armeabi-v7a", "arm64-v8a")
            native = {abi: hashlib.sha256(abi.encode()).hexdigest() for abi in abis}
            with zipfile.ZipFile(apk, "w") as package:
                for abi in abis:
                    package.writestr(f"lib/{abi}/libtor.so", abi.encode())
            aar = "a" * 64
            source = "c" * 40
            provenance.write_text(json.dumps(dict(native_sha256=native, aar_sha256=aar)))
            (output / "tor-distribution.json").write_text(json.dumps(dict(aar_sha256=aar,
                source_native_sha256={f"jni/{abi}/libtor.so": native[abi] for abi in abis},
                apk_native_sha256={f"lib/{abi}/libtor.so": native[abi] for abi in abis})))
            proof = output / "arm64/verified.json"
            witness = dict(abi="arm64-v8a", process_64_bit=True, elf_machine=183, libtor_sha256=native["arm64-v8a"])
            arm = dict(source=source, result="PASS", sdk=37, package_primary_abi="arm64-v8a", process=witness,
                       arm64_16k_load_segments=3, installed_apk_sha256=sha256_file(apk), installed_test_apk_sha256=sha256_file(test),
                       aar_sha256=aar, provenance_sha256=sha256_file(provenance),
                       test=PACKAGE + ".TorConnectorCandidateTest#realNativeConnectorRejectsPersistentRefusalAndRecoversAfterListen")
            proof.write_text(json.dumps(arm))
            def check():
                return integrated_tor_binary_evidence(build, source, apk, provenance)
            self.assertEqual(check()["arm64_runtime_receipt_sha256"], sha256_file(proof))
            for changes in (dict(installed_apk_sha256="d"*64), dict(source="e"*40), dict(sdk=36),
                            dict(process=dict(witness, elf_machine=62)), dict(arm64_16k_load_segments=0)):
                proof.write_text(json.dumps(dict(arm, **changes)))
                with self.subTest(changes=changes), self.assertRaisesRegex(ValueError, "ARM64"):
                    check()
            proof.write_text(json.dumps(arm))
            with zipfile.ZipFile(apk, "w") as package:
                for abi in abis:
                    package.writestr(f"lib/{abi}/libtor.so", b"wrong" if abi == "x86" else abi.encode())
            with self.assertRaisesRegex(ValueError, "Packaged Tor library"):
                check()

    def test_xml_rejects_skips_failures_and_duplicate_ids(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp)
            testcase = f'<testcase classname="{self.name}" name="first" />'
            report = path / "TEST-fixture.xml"
            report.write_text(f'<testsuites tests="1"><testsuite>{testcase}</testsuite></testsuites>')
            self.assertEqual(xml_cases(path), {self.name + "#first"})
            with self.assertRaisesRegex(ValueError, "missing"):
                exact_cases(xml_cases(path), {self.name + "#first", self.name + "#second"}, "Full")
            for outcome in ("skipped", "failure", "error"):
                with self.subTest(outcome=outcome):
                    report.write_text(f'<testsuite tests="1"><testcase classname="{self.name}" name="first">'
                                      f"<{outcome}/></testcase></testsuite>")
                    with self.assertRaisesRegex(ValueError, "Non-passing"):
                        xml_cases(path)
            report.write_text(f'<testsuite tests="2">{testcase}{testcase}</testsuite>')
            with self.assertRaisesRegex(ValueError, "Duplicate executed"):
                xml_cases(path)


if __name__ == "__main__":
    unittest.main()

