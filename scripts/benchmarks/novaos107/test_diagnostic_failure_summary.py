"""Regression for failure-only diagnostic telemetry; no raw test/user data output."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

HELPER = Path(__file__).with_name("diagnostic_failure_summary.py")
CASE = "uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy70Test"
METHOD = "deviceCredentialAuthorisesOnlyTheWorkspacePause"

class FailureSummaryTest(unittest.TestCase):
    def report(self, root, mark_failure=True):
        report = root / "TEST-emulator.xml"
        failure = '<failure message="credential secret-pin">secret-pin</failure>' if mark_failure else ''
        report.write_text(f'<testsuite><testcase classname="{CASE}" name="{METHOD}">{failure}</testcase></testsuite>')
        folder = root / "device"
        folder.mkdir()
        (folder / f"logcat-{CASE}-{METHOD}.txt").write_text(
            "12-18 19:10:09.324 1146 1146 I Surface : Creating surface for consumer VRI[BiometricPrompt]#270\n"
            "12-18 19:10:12.498 1146 1146 D AuthContainerView: pendingCallback: 7\n"
            "12-18 19:10:12.804 662 687 W WindowManager: container Window{secret-id u0 BiometricPrompt}does not have a surface\n"
            "12-18 19:10:12.805 662 687 W Unrelated: AuthContainerView: pendingCallback: 9 secret-pin\n"
            "12-18 19:10:12.805 662 687 W AuthContainerView: pendingCallback: 7654321\n"
        )
    def run_helper(self, root):
        p = subprocess.run([sys.executable, str(HELPER), str(root)], capture_output=True, text=True)
        self.assertEqual(p.returncode,0,p.stderr)
        self.assertNotIn("secret",p.stdout)
        self.assertNotIn("7654321",p.stdout)
        return json.loads(p.stdout)
    def test_failed_known_case_has_only_allowlisted_events(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp); self.report(root)
            data=self.run_helper(root)
            self.assertEqual(data["failed_cases"],1)
            self.assertEqual(data["known_cases"][0]["case"],"sanctuary-credential")
            self.assertEqual(data["known_cases"][0]["events"],{"prompt_surface_created":1,"prompt_surface_gone":1,"callback_code_7":1})
    def test_landscape_and_cover_configuration_are_counted_without_raw_text(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            cls="uk.co.traynor.privategallery.core.browser.hidden.HiddenNativePresentation1762Test"
            method="nativeChildUsesParentThemeAndHiddenCapturePolicyWithoutCrossProcessPreferenceRead"
            (root/"TEST-device.xml").write_text(f'<testsuite><testcase classname="{cls}" name="{method}"><failure/></testcase></testsuite>')
            folder=root/"device"; folder.mkdir()
            (folder/f"logcat-{cls}-{method}.txt").write_text(
                "12-18 20:10:39.233 1390 1390 D PerDisplayTaskbarResource: onConfigurationChanged: {2.0 310mcc260mnc [en_US] ldltr sw392dp w840dp h392dp 160dpi secret\n"
                "12-18 20:10:39.233 1390 1390 D PerDisplayTaskbarResource: onConfigurationChanged: {1.0 310mcc260mnc [en_US] ldltr sw375dp w375dp h850dp 160dpi secret\n"
            )
            data=self.run_helper(root)
            self.assertEqual(data["known_cases"][0]["events"],{"landscape_840x392_font2_dpi160":1,"cover_375x850_font1_dpi160":1})
    def test_success_is_not_reported_as_failure(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp); self.report(root,False)
            data=self.run_helper(root)
            self.assertEqual(data["failed_cases"],0)
            self.assertEqual(data["known_cases"],[])
    def test_empty_or_malformed_report_is_unavailable_not_pass(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp); (root/"TEST-bad.xml").write_text("invalid secret")
            data=self.run_helper(root)
            self.assertEqual(data["report_errors"],1)
            self.assertEqual(data["reports_read"],0)
            self.assertEqual(data["mode"],"failure-observation-only")
            self.assertNotIn("result",data)
