"""Exercise exact protected phase and strict transcript parser without Android or signing."""
import ast
from contextlib import redirect_stderr
from hashlib import sha256
from io import StringIO
import json
from pathlib import Path
import re
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = "uk.co.traynor.privategallery"
CASE = PACKAGE + ".upgrade.UpgradeFixtureTest"
IDENTITY = f"INSTRUMENTATION_STATUS: class={CASE}\nINSTRUMENTATION_STATUS: test=verify\n"
START = IDENTITY + "INSTRUMENTATION_STATUS_CODE: 1\n"
PASS = START + IDENTITY + "INSTRUMENTATION_STATUS_CODE: 0\nOK (1 test)\nINSTRUMENTATION_CODE: -1"
PRIVATE = "synthetic-secret-data-not-for-logs"

def load(log):
    def require(ok, msg):
        if not ok:
            raise ValueError(msg)
    def shell(*args):
        return log if args[:2] == ("am", "instrument") else ""
    scope = dict(require=require, shell=shell, installed_identity=lambda *args: {"verified": True},
                 PHASES={"verify": ("verify", 106)}, PACKAGE=PACKAGE, BASELINE_CODE=105, CODE=106,
                 RUNNER="runner", sha256=sha256, re=re, json=json, sys=sys)
    for filename, names in (("novaos_build100_whats_up.py", {"passing_transcript"}),
                            ("novaos_build106_rehearsal_runtime.py", {"phase", "report_phase_failure"})):
        tree = ast.parse((ROOT / filename).read_text())
        subset = [n for n in tree.body if isinstance(n, ast.FunctionDef) and n.name in names]
        exec(compile(ast.Module(body=subset, type_ignores=[]), filename, "exec"), scope)
    return scope

class Diagnostics(unittest.TestCase):
    def check_failure(self, log):
        scope = load(log)
        buf = StringIO()
        with redirect_stderr(buf), self.assertRaises(ValueError):
            scope["phase"]("verify", "apk", "fixture")
        output = buf.getvalue()
        self.assertNotIn(PRIVATE, output)
        self.assertTrue(output.startswith("NOVA_REHEARSAL_PHASE_FAILURE "))
        return json.loads(output.split(" ", 1)[1])

    def test_nonpassing_status_is_still_rejected_with_safe_details(self):
        report = self.check_failure(START + IDENTITY +
            f"INSTRUMENTATION_STATUS: stack=java.lang.AssertionError: {PRIVATE}\n"
            f"\tat {CASE}.verify(UpgradeFixtureTest.kt:1253)\n"
            "INSTRUMENTATION_STATUS_CODE: -2\nFAILURES!!!\nINSTRUMENTATION_CODE: -1")
        self.assertEqual(report["phase"], "verify")
        self.assertEqual(report["statuses"], [{"class_matches": True, "test_matches": True, "code": "1"},
                                               {"class_matches": True, "test_matches": True, "code": "-2"}])
        self.assertEqual(report["exception_types"], ["AssertionError"])
        self.assertEqual(report["fixture_lines"], [1253])

    def test_missing_identity_rejected_and_unknown_fields_redacted(self):
        report = self.check_failure(START + f"INSTRUMENTATION_STATUS: test={PRIVATE}\n"
            f"INSTRUMENTATION_STATUS_CODE: {PRIVATE}\n")
        self.assertEqual(report["statuses"][-1], {"class_matches": False, "test_matches": False, "code": "other"})

    def test_valid_transcript_still_returns_exact_digest_without_logging(self):
        scope = load(PASS)
        buf = StringIO()
        with redirect_stderr(buf):
            receipt = scope["phase"]("verify", "apk", "fixture")
        self.assertEqual(receipt["transcript_sha256"], sha256(PASS.encode()).hexdigest())
        self.assertEqual(buf.getvalue(), "")

    def test_missing_final_marker_remains_failure(self):
        self.check_failure(PASS.rsplit("\n", 1)[0])

    def test_unknown_stack_and_fake_line_not_copied(self):
        report = self.check_failure(START + IDENTITY +
            f"INSTRUMENTATION_STATUS: stack={PRIVATE}\n\tat {PRIVATE}.fake(UpgradeFixtureTest.kt:123)\n"
            "INSTRUMENTATION_STATUS_CODE: -2")
        self.assertEqual(report["exception_types"], [])
        self.assertEqual(report["fixture_lines"], [])

if __name__ == "__main__":
    unittest.main()
