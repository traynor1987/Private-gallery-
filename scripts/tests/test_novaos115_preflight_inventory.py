"""Diagnostic-only inventory parser regression tests."""
import sys
from pathlib import Path
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from novaos115_preflight_inventory import baseline, discovered

class InventoryPreflightTest(unittest.TestCase):
    @staticmethod
    def record(cases):
        return "\n".join(
            f"INSTRUMENTATION_STATUS: class={case.split('#')[0]}\n"
            f"INSTRUMENTATION_STATUS: test={case.split('#')[1]}\n"
            "INSTRUMENTATION_STATUS_CODE: 1" for case in cases
        ) + f"\nOK ({len(cases)} tests)\nINSTRUMENTATION_CODE: -1"

    def test_complete_prior_inventory_and_draft(self):
        old, new = baseline()
        self.assertEqual((1743, 33), (len(old), len(new)))
        self.assertFalse(old & new)
        self.assertEqual(old | new, discovered(self.record(sorted(old | new))))

    def test_duplicate_fails_closed(self):
        with self.assertRaises(ValueError):
            discovered(self.record(["uk.co.traynor.privategallery.Test#case"] * 2))

    def test_bad_completion_and_count_fail_closed(self):
        output = self.record(["uk.co.traynor.privategallery.Test#one",
                              "uk.co.traynor.privategallery.Test#two"])
        for bad in (output.replace("OK (2 tests)", "OK (1 test)"),
                    output.replace("INSTRUMENTATION_CODE: -1", "INSTRUMENTATION_CODE: 0")):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                discovered(bad)

    def test_foreign_namespace_rejected(self):
        with self.assertRaises(ValueError):
            discovered(self.record(["unrelated.Test#case"]))

if __name__ == "__main__":
    unittest.main()
