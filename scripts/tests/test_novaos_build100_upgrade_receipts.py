from hashlib import sha256
from io import BytesIO
import json
import unittest
from zipfile import ZipFile

from novaos_build97_gate import CERTIFICATE
from novaos_build100_upgrade_receipts import verify_debug_upgrade_receipts


SOURCE, TREE = "a" * 40, "b" * 40
BASELINE, CANDIDATE, TEST, SIGNER = (value * 64 for value in "1234")
PACKAGE = "uk.co.traynor.privategallery"
DEBUG = PACKAGE + ".hiddenprototype"
HIDDEN = PACKAGE + ".core.hidden.HiddenUpgrade94Test"
LAUNCHER = PACKAGE + ".launcher.LauncherProcess70Test"
HIDDEN_METHOD = "encryptedRecordsSurviveReplacement"


def synthetic_debug_phase_reports(source, tree):
    root = "/home/runner/work/_temp/wave-b-debug-upgrade"
    reports = {
        "apks.sha256": (
            f"{BASELINE}  {root}/baseline/app/build/outputs/apk/debug/app-debug.apk\n"
            f"{CANDIDATE}  {root}/candidate/app/build/outputs/apk/debug/app-debug.apk\n"
            f"{TEST}  {root}/baseline/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk\n"
        ),
        "debug-signers.txt": (SIGNER + "\n") * 3,
    }
    phases = []
    for phase, role, version, apk, test_class, method in (
        ("hidden-seed", "baseline", 99, BASELINE, HIDDEN, HIDDEN_METHOD),
        ("launcher-seed", "baseline", 99, BASELINE, LAUNCHER, "seedConfiguredLauncher"),
        ("hidden-verify", "candidate", 100, CANDIDATE, HIDDEN, HIDDEN_METHOD),
        ("hidden-restart", "candidate", 100, CANDIDATE, HIDDEN, HIDDEN_METHOD),
        ("launcher-restart", "candidate", 100, CANDIDATE, LAUNCHER, "verifyConfiguredLauncherAfterProcessDeath"),
    ):
        identity = f"INSTRUMENTATION_STATUS: class={test_class}\nINSTRUMENTATION_STATUS: test={method}\n"
        transcript = (
            identity + "INSTRUMENTATION_STATUS_CODE: 1\n"
            f"INSTRUMENTATION_STATUS: upgradePhase={phase}:{role}:{version}:{apk}:{TEST}\n"
            "INSTRUMENTATION_STATUS_CODE: 2\n" + identity + "INSTRUMENTATION_STATUS_CODE: 0\n"
            "INSTRUMENTATION_RESULT: stream=\n\nTime: 1.0\n\nOK (1 test)\n\nINSTRUMENTATION_CODE: -1\n"
        )
        reports[phase + ".txt"] = transcript
        phases.append({
            "phase": phase,
            "installed_role": role,
            "installed_package": DEBUG,
            "installed_version_code": version,
            "installed_apk_sha256": apk,
            "installed_test_package": DEBUG + ".test",
            "installed_test_apk_sha256": TEST,
            "signer_sha256": SIGNER,
            "instrumentation_class": test_class,
            "instrumentation_method": method,
            "transcript_sha256": sha256(transcript.encode()).hexdigest(),
        })
    reports["phase-receipts.json"] = json.dumps({"schema": 1, "source": source, "tree": tree, "phases": phases})
    return reports


class UpgradeReceiptsTest(unittest.TestCase):
    def setUp(self):
        self.reports = synthetic_debug_phase_reports(SOURCE, TREE)

    def verify(self, *, source=SOURCE, tree=TREE):
        buffer = BytesIO()
        with ZipFile(buffer, "w") as archive:
            for name, content in self.reports.items():
                archive.writestr(name, content)
        with ZipFile(buffer) as archive:
            return verify_debug_upgrade_receipts(archive, source=source, tree=tree)

    def change_phase(self, phase, **changes):
        manifest = json.loads(self.reports["phase-receipts.json"])
        next(record for record in manifest["phases"] if record["phase"] == phase).update(changes)
        self.reports["phase-receipts.json"] = json.dumps(manifest)

    def replace_transcript(self, phase, transcript):
        self.reports[phase + ".txt"] = transcript
        self.change_phase(phase, transcript_sha256=sha256(transcript.encode()).hexdigest())

    def test_verifies_distinct_roles_signer_and_all_five_phases(self):
        self.assertEqual(self.verify(), {
            "apk_sha256": {"baseline": BASELINE, "candidate": CANDIDATE, "test": TEST},
            "signer_sha256": SIGNER,
            "phase_binding": "verified",
        })

    def test_archived_reports_without_phase_manifest_cannot_pass(self):
        del self.reports["phase-receipts.json"]
        with self.assertRaisesRegex(ValueError, "Missing unique phase-receipts.json"):
            self.verify()

    def test_same_hidden_method_cannot_substitute_another_phase(self):
        self.replace_transcript("hidden-restart", self.reports["hidden-verify.txt"])
        with self.assertRaisesRegex(ValueError, "phase marker or pass for hidden-restart"):
            self.verify()

    def test_successful_android_summary_without_raw_phase_marker_fails(self):
        report = self.reports["hidden-seed.txt"]
        self.replace_transcript("hidden-seed", "\n".join(
            line for line in report.split("\n") if "upgradePhase=" not in line and not line.endswith("CODE: 2")
        ))
        with self.assertRaisesRegex(ValueError, "phase marker or pass for hidden-seed"):
            self.verify()

    def test_raw_phase_cannot_name_a_different_installed_apk_or_method(self):
        original = self.reports["launcher-restart.txt"]
        for value, substitute in ((CANDIDATE, BASELINE), (TEST, CANDIDATE),
                                  ("verifyConfiguredLauncherAfterProcessDeath", "seedConfiguredLauncher")):
            with self.subTest(substitute=substitute):
                self.replace_transcript("launcher-restart", original.replace(value, substitute))
                with self.assertRaisesRegex(ValueError, "Android method, phase marker or pass for launcher-restart"):
                    self.verify()

    def test_android_failure_status_rejects_a_success_summary(self):
        report = self.reports["launcher-seed.txt"].replace("STATUS_CODE: 0", "STATUS_CODE: -2")
        self.replace_transcript("launcher-seed", report)
        with self.assertRaisesRegex(ValueError, "phase marker or pass for launcher-seed"):
            self.verify()

    def test_sha256_paths_disambiguate_equal_basenames_and_roots(self):
        original = self.reports["apks.sha256"]
        lines = original.splitlines(keepends=True)
        for report in (lines[1] + lines[0] + lines[2], original.replace(CANDIDATE, BASELINE),
                       original.replace("/home/runner/work/_temp", "/home/runner/work/../_temp", 1)):
            with self.subTest(report=report):
                self.reports["apks.sha256"] = report
                with self.assertRaisesRegex(ValueError, "debug APK|Debug APK roles"):
                    self.verify()

    def test_phase_record_rejects_wrong_source_and_installed_role(self):
        with self.assertRaisesRegex(ValueError, "exact debug source and tree"):
            self.verify(tree="c" * 40)
        self.change_phase("launcher-seed", installed_role="candidate", installed_apk_sha256=CANDIDATE)
        with self.assertRaisesRegex(ValueError, "binding for launcher-seed"):
            self.verify()

    def test_archive_cannot_claim_an_original_key_debug_run(self):
        original = self.reports["debug-signers.txt"]
        for report in (original.replace(SIGNER, TEST, 1), (CERTIFICATE + "\n") * 3):
            with self.subTest(report=report):
                self.reports["debug-signers.txt"] = report
                with self.assertRaisesRegex(ValueError, "same non-production signer"):
                    self.verify()

    def test_transcript_hash_and_manifest_key_uniqueness(self):
        self.reports["hidden-seed.txt"] += "\n"
        with self.assertRaisesRegex(ValueError, "transcript binding for hidden-seed"):
            self.verify()
        self.reports["phase-receipts.json"] = '{"schema": 1, ' + self.reports["phase-receipts.json"][1:]
        with self.assertRaisesRegex(ValueError, "Duplicate key"):
            self.verify()


if __name__ == "__main__":
    unittest.main()
