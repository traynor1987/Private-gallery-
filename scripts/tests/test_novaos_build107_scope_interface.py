"""Synthetic local interface tests only; no owner or artifact authorization."""
import hashlib
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import novaos_build107_scope as scope


class ScopeInterface(unittest.TestCase):
    def setUp(self):
        self.tmp = TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.repo = Path(self.tmp.name)
        self.path = self.repo / "focused-preview.json"
        self.source, self.tree = "a" * 40, "b" * 40
        self.canonical = {
            "schema": 1, "source": self.source, "tree": self.tree,
            "sha256": hashlib.sha256(b"synthetic record").hexdigest(),
            "product_source": "c" * 40, "product_tree": "d" * 40,
        }
        self.local = {"preview": b"synthetic unverified bytes"}

    def write(self, marker=True, canonical=None):
        self.path.write_text(json.dumps({
            "full_security_prerequisite_satisfied": marker,
            "protected_scope": self.canonical if canonical is None else canonical,
        }))

    def check(self):
        return scope.scope_pin(self.repo, self.source, self.tree,
                               authenticated_preview=self.path)

    def test_real_unbound_guard_refuses_even_synthetic_complete_receipt(self):
        self.write()
        with patch.object(scope, "REVIEW_SHA256", "UNBOUND"):
            with self.assertRaisesRegex(ValueError, "intentionally unbound"):
                self.check()

    def test_local_interface_returns_shared_scope_dict_not_tuple(self):
        self.write()
        with patch.object(scope, "_local_scope_records",
                          return_value=(self.canonical, self.local)) as check:
            self.assertEqual(self.check(), self.canonical)
            check.assert_called_once_with(self.repo, self.source, self.tree)
        # This only verifies shape; no real origin is authenticated.

    def test_partial_and_nonboolean_full_markers_fail(self):
        with patch.object(scope, "_local_scope_records",
                          return_value=(self.canonical, self.local)):
            for value in (False, 1, "true", None):
                self.write(value)
                with self.subTest(value=value), self.assertRaisesRegex(ValueError, "not complete"):
                    self.check()

    def test_missing_or_changed_scope_not_accepted(self):
        with patch.object(scope, "_local_scope_records",
                          return_value=(self.canonical, self.local)):
            with self.assertRaisesRegex(ValueError, "Missing collector"):
                self.check()
            for key, value in self.canonical.items():
                self.write(canonical={**self.canonical, key: True if key == "schema" else str(value) + "x"})
                with self.subTest(key=key), self.assertRaisesRegex(ValueError, "scope differs"):
                    self.check()
            self.write(canonical={**self.canonical, "extra": "value"})
            with self.assertRaisesRegex(ValueError, "scope differs"):
                self.check()

    def test_duplicate_receipt_field_and_symlink_rejected(self):
        with patch.object(scope, "_local_scope_records",
                          return_value=(self.canonical, self.local)):
            self.path.write_text('{"full_security_prerequisite_satisfied":false,'
                                 '"full_security_prerequisite_satisfied":true}')
            with self.assertRaisesRegex(ValueError, "Duplicate"):
                self.check()
            self.path.unlink()
            other = self.repo / "other.json"
            other.write_text("{}")
            self.path.symlink_to(other)
            with self.assertRaisesRegex(ValueError, "Missing collector"):
                self.check()

    def test_static_validation_error_propagates_before_local_receipt(self):
        self.write()
        with patch.object(scope, "_local_scope_records",
                          side_effect=ValueError("local scope pin invalid")):
            with self.assertRaisesRegex(ValueError, "local scope pin invalid"):
                self.check()


if __name__ == "__main__":
    unittest.main()
