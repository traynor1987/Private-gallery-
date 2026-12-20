import hashlib
import json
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
                     "docs/novaos107/build107-required-coverage-inventory.json"):
            record = fixture(); record["overlay_paths"] = [path]
            with self.assertRaises(ValueError):
                parse(record)

    def test_independent_env_pins_must_match(self):
        with patch.object(scope, "REVIEW_SHA256", "a"*64), patch.dict("os.environ", {}, clear=True):
            with self.assertRaisesRegex(ValueError, "approval pin mismatch"):
                scope.readiness()

    def test_duplicate_json_fails(self):
        raw = b'{"schema": 1, "schema": 1}'
        with self.assertRaisesRegex(ValueError, "Duplicate"):
            scope.approved_review(raw, hashlib.sha256(raw).hexdigest())


if __name__ == "__main__":
    unittest.main()
