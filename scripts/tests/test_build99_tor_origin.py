import importlib.util
import json
from pathlib import Path
import tempfile
import unittest


SCRIPT = Path(__file__).parents[1] / "build99_tor_origin.py"
SPEC = importlib.util.spec_from_file_location("build99_tor_origin", SCRIPT)
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)


def valid_receipt():
    receipt = {key: True for key in MODULE.PRIVATE_APP_CHECKS}
    receipt.update({
        "mode": "TOR_ONLY",
        "second_public_pwa_discovery": True,
        "second_saved_as_website_fallback": False,
        "second_discovery_scope_present": True,
        "second_discovery_report":
            "Compatible private web app: standalone. Runs inside Private Gallery; "
            "push and background execution are unsupported.",
    })
    return receipt


class PrivateAppsTorReceiptTest(unittest.TestCase):
    def validate(self, receipt):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / MODULE.PRIVATE_APP_RESULT
            path.write_text(json.dumps(receipt))
            MODULE.validate_private_apps_result(path)

    def assert_rejected(self, receipt):
        with self.assertRaises(ValueError):
            self.validate(receipt)

    def test_accepts_second_automatic_discovery_without_fallback(self):
        self.validate(valid_receipt())

    def test_rejects_fallback_or_missing_discovery_scope(self):
        for key, value in (
                ("second_public_pwa_discovery", False),
                ("second_saved_as_website_fallback", True),
                ("second_discovery_scope_present", False)):
            with self.subTest(key=key):
                receipt = valid_receipt()
                receipt[key] = value
                self.assert_rejected(receipt)

    def test_rejects_fallback_discovery_report(self):
        receipt = valid_receipt()
        receipt["second_discovery_report"] = (
            "No manifest link was found in the public page. Save as a website."
        )
        self.assert_rejected(receipt)

    def test_keeps_exact_receipt_schema(self):
        receipt = valid_receipt()
        receipt["unexpected"] = True
        self.assert_rejected(receipt)
        receipt = valid_receipt()
        del receipt["second_discovery_report"]
        self.assert_rejected(receipt)


if __name__ == "__main__":
    unittest.main()
