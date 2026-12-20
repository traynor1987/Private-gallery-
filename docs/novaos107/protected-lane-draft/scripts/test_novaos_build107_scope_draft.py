import hashlib
import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
import novaos_build107_scope as scope


def fixture():
    record = {key: "a" * 64 for key in scope.REQUIRED_FIELDS if key.endswith("_sha256")}
    record.update(schema=1, baseline_source=scope.BASELINE, baseline_tree="b"*40,
                  product_source="c"*40, product_tree="d"*40, overlay_paths=["scripts/collector.py"])
    return record


def parse(record):
    raw = json.dumps(record).encode()
    return scope.approved_review(raw, hashlib.sha256(raw).hexdigest())


class DraftScope(unittest.TestCase):
    def test_default_record_never_approves(self):
        with self.assertRaisesRegex(ValueError, "no independently reviewed"):
            scope.approved_review(json.dumps(fixture()).encode())

    def test_default_readiness_never_activates(self):
        with self.assertRaisesRegex(ValueError, "intentionally unbound"):
            scope.readiness()

    def test_untrusted_record_rejected(self):
        with self.assertRaisesRegex(ValueError, "digest mismatch"):
            scope.approved_review(b"{}", "a"*64)

    def test_valid_synthetic_record_parses_not_authorizes(self):
        self.assertEqual(parse(fixture()), fixture())
        with self.assertRaisesRegex(ValueError, "intentionally unbound"):
            scope.readiness()

    def test_product_paths_rejected(self):
        for path in ("app/src/main/AndroidManifest.xml", "gradle.properties",
                     ".github/workflows/release.yml", "scripts/../app/build.gradle.kts",
                     "scripts/photointelligence/verify_packaged_models.py",
                     "docs/novaos107/photo-model-release-admission.json",
                     "docs/novaos107/owned-runtime-production-pins.json",
                     "docs/novaos107/build107-required-coverage-inventory.json"):
            record = fixture(); record["overlay_paths"] = [path]
            with self.assertRaises(ValueError):
                parse(record)

    def test_independent_env_pins_must_match(self):
        with patch.object(scope, "REVIEW_SHA256", "a"*64), patch.dict("os.environ", {}, clear=True):
            with self.assertRaisesRegex(ValueError, "approval pin mismatch"):
                scope.readiness()

    def test_actual_git_nul_output_preserves_exact_paths(self):
        paths = ["scripts/a file0", r"scripts/literal\0name.py", "scripts/third.py"]
        with TemporaryDirectory() as directory:
            repo = Path(directory)
            def git(*args):
                return subprocess.run(["git", "-c", "user.name=Scope Test", "-c",
                                       "user.email=scope@example.invalid", *args],
                                      cwd=repo, check=True, stdout=subprocess.PIPE,
                                      stderr=subprocess.PIPE).stdout

            git("init", "-q")
            git("commit", "--allow-empty", "-qm", "baseline")
            for path in paths:
                target = repo / path
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_text("fixture\n")
            git("add", "--all")
            git("commit", "-qm", "overlay")
            raw = git("diff", "--no-renames", "--name-only", "-z", "HEAD^", "HEAD")
            self.assertEqual(sorted(scope.parse_changed_paths(raw)), sorted(paths))

    def test_malformed_nul_path_inventory_rejected(self):
        for raw in (b"", b"scripts/a0", b"scripts/a\0\0"):
            with self.subTest(raw=raw), self.assertRaises(ValueError):
                scope.parse_changed_paths(raw)

    def test_scope_schema_boolean_rejected(self):
        record = fixture(); record["schema"] = True
        with self.assertRaisesRegex(ValueError, "Unexpected Build 107 scope fields"):
            parse(record)

    def runtime_fixture(self):
        aar = "b"*64
        pin_raw = json.dumps({"schema": 1, "status": "reviewed",
                              "aar_sha256": aar}).encode()
        record = {"runtime_aar_sha256": aar}
        admission = {"runtime": {"aar_sha256": aar, "owned_source": {
            "kind": "novaos-owned-two-abi-v6-reviewed",
            "review_record_sha256": hashlib.sha256(pin_raw).hexdigest()}}}
        return record, admission, pin_raw, aar

    def test_runtime_scope_agreement_does_not_activate(self):
        record, admission, pin, aar = self.runtime_fixture()
        scope.verify_runtime_scope(record, admission, pin, pin, aar)
        with self.assertRaisesRegex(ValueError, "intentionally unbound"):
            scope.readiness()

    def test_runtime_scope_rejects_pin_mismatch(self):
        for mismatch in ("scope", "admission", "canonical", "pin", "selection",
                         "changed_from_product", "review_status", "bool_schema"):
            with self.subTest(mismatch=mismatch):
                record, admission, pin, aar = self.runtime_fixture()
                product_pin = pin
                if mismatch == "scope":
                    record["runtime_aar_sha256"] = "c"*64
                elif mismatch == "admission":
                    admission["runtime"]["aar_sha256"] = "c"*64
                elif mismatch == "canonical":
                    aar = "c"*64
                elif mismatch == "selection":
                    admission["runtime"]["owned_source"]["kind"] = "publisher"
                elif mismatch == "changed_from_product":
                    product_pin += b" "
                else:
                    value = json.loads(pin)
                    if mismatch == "pin":
                        value["aar_sha256"] = "c"*64
                    elif mismatch == "review_status":
                        value["status"] = "pending"
                    else:
                        value["schema"] = True
                    pin = product_pin = json.dumps(value).encode()
                    admission["runtime"]["owned_source"]["review_record_sha256"] = hashlib.sha256(pin).hexdigest()
                with self.assertRaises(ValueError):
                    scope.verify_runtime_scope(record, admission, pin, product_pin, aar)

    def test_runtime_scope_rejects_wrong_record_digest(self):
        record, admission, pin, aar = self.runtime_fixture()
        admission["runtime"]["owned_source"]["review_record_sha256"] = "c"*64
        with self.assertRaisesRegex(ValueError, "Owned-runtime record changed"):
            scope.verify_runtime_scope(record, admission, pin, pin, aar)

    def test_duplicate_json_fails(self):
        raw = b'{"schema": 1, "schema": 1}'
        with self.assertRaisesRegex(ValueError, "Duplicate"):
            scope.approved_review(raw, hashlib.sha256(raw).hexdigest())


if __name__ == "__main__":
    unittest.main()
