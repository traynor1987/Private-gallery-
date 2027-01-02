"""Offline host-only regressions: exact protected upgrade protocol and receipt rejection.

These tests use synthetic receipts and mock adb/SDK observations. They neither sign files
nor run Android, open sockets, access keys, or represent an actual rehearsal result.
"""
from copy import deepcopy
from hashlib import sha256
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import patch, call

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import novaos_build114_rehearsal_receipt as receipt
import novaos_build114_rehearsal_runtime as runtime
import novaos_build114_release_assets as assets
import rehearse_in_app_update114 as updater


class RuntimeReceiptTests(unittest.TestCase):
    def setUp(self):
        # Deliberately synthetic hashes isolate exact validator behavior from changing
        # preparation availability. No production input is created or authorized.
        bound = patch.multiple(receipt, APP_SHA256="1" * 64, FIXTURE_SHA256="2" * 64)
        bound.start()
        self.addCleanup(bound.stop)
        self.authority = {
            "stage": receipt.STAGE, "source": receipt.CANDIDATE, "build_source": receipt.CANDIDATE,
            "tree": receipt.CANDIDATE_TREE, "owner_id": 16270479,
            "pull_request": 161, "pull_request_id": receipt.PR_ID,
            "release_version": "2.6.11", "version_code": 114, "previous_version_code": 113,
            "rehearsal": None, "run_id": 17, "controls": "3" * 40, "controls_tree": "4" * 40,
            "owner_commit": "5" * 40, "owner_tree": "6" * 40, "intent_sha256": "7" * 64,
            "technical_audit_sha256": "8" * 64, "security_evidence_sha256": "9" * 64,
            "audit": {"sha256": "8" * 64},
        }
        # This temporary fail-closed pin can be mocked only for local algorithm tests.
        # The unbound authority itself must still reject all real-intake attempts.
        if receipt.PR_ID is None:
            with self.assertRaises(ValueError):
                receipt.verify_rehearsal_authority(self.authority)
            bind_pr = patch.object(receipt, "PR_ID", 8123456789)
            bind_pr.start()
            self.addCleanup(bind_pr.stop)
            self.authority["pull_request_id"] = receipt.PR_ID
        self.apk, self.fixture = "a" * 64, "b" * 64
        self.result = {field: self.authority[field] for field in (
            "stage","run_id","source","tree","controls","controls_tree","owner_id",
            "intent_sha256","owner_commit","owner_tree","technical_audit_sha256",
            "security_evidence_sha256","audit","rehearsal")}
        self.result.update({
            "schema": 1, "result": "PASS", "baseline_sha256": receipt.BASELINE_SHA256,
            "certificate_sha256": receipt.CERTIFICATE, "candidate_sha256": self.apk,
            "instrumentation_sha256": self.fixture, "compiled_fixture_sha256": receipt.FIXTURE_SHA256,
            "packaging": {"tor": True, "ocr": True, "backup_exclusions": True},
            "signing_inputs": {
                "unsigned_apk_sha256": receipt.APP_SHA256, "compiled_fixture_sha256": receipt.FIXTURE_SHA256,
                "signed_apk_sha256": self.apk, "signed_fixture_sha256": self.fixture,
            },
            "updater": {
                "schema": 1, "baseline_code": 113, "candidate_code": 114, "installed_code": 114,
                "result": "PASS", "source": receipt.CANDIDATE, "apk_sha256": self.apk,
                "transport": "controlled-loopback", "baseline_application": "authentic-unmodified",
                "discovery": "PASS", "download_and_verification": "PASS",
                "android_installer": "confirmed", "live_github_discovery": "requires_postpublication_confirmation",
            },
            "phases": {}, "downgrade": "INSTALL_FAILED_VERSION_DOWNGRADE",
            "after_downgrade": self.installed(114),
        })
        for label, (method, code) in receipt.PHASES.items():
            self.result["phases"][label] = {"test": f"{receipt.FIXTURE_TEST}#{method}",
                "before": self.installed(code), "after": self.installed(code), "transcript_sha256": "c" * 64}

    def installed(self, code):
        return {"app_sha256": receipt.BASELINE_SHA256 if code == 113 else self.apk,
                "instrumentation_sha256": self.fixture, "version_code": code}

    def test_exact_six_phase_transition_and_receipt(self):
        self.assertEqual(receipt.PHASES, {
            "seed": ("seed", 113), "default_before": ("verifySelectedDefaultHome", 113),
            "default_upgrade": ("verifySelectedDefaultHome", 114), "default_restart": ("verifySelectedDefaultHome", 114),
            "verify": ("verify", 114), "after_restart": ("verify", 114),
        })
        self.assertEqual(receipt.verify_rehearsal_receipt(self.result, self.authority), self.apk)
        self.assertEqual(updater.UPGRADE_IDENTITIES, {114: (113, "2.6.11")})
        self.assertIn("original=113 candidate=114 ", updater.HANDOFF_MARKER)

    def test_unresolved_compiled_fixture_pin_rejects_receipt(self):
        with patch.object(receipt, "FIXTURE_SHA256", None), self.assertRaises(ValueError):
            receipt.verify_rehearsal_receipt(self.result, self.authority)

    def test_reject_wrong_candidate_and_owner_authority(self):
        for field,value in {
            "source": "0"*40, "build_source": "0"*40, "tree": "0"*40, "owner_id": 1,
            "pull_request": 157, "pull_request_id": receipt.PR_ID + 1,
            "release_version": "2.6.10", "version_code": 113, "previous_version_code": 111,
            "stage": "production", "rehearsal": "earlier-receipt", "run_id": 0,
            "owner_commit": "", "technical_audit_sha256": "0"*64,
        }.items():
            with self.subTest(field=field), self.assertRaises(ValueError):
                receipt.verify_rehearsal_authority({**self.authority, field: value})

    def test_reject_each_missing_phase_and_substituted_installed_bytes(self):
        for label in receipt.PHASES:
            with self.subTest(label=label):
                absent = deepcopy(self.result)
                del absent["phases"][label]
                with self.assertRaises(ValueError):
                    receipt.verify_rehearsal_receipt(absent, self.authority)
                for boundary in ("before", "after"):
                    changed = deepcopy(self.result)
                    changed["phases"][label][boundary]["app_sha256"] = "d"*64
                    with self.assertRaises(ValueError):
                        receipt.verify_rehearsal_receipt(changed, self.authority)

    def test_reject_substituted_signer_updater_and_downgrade(self):
        for keys, value in (
            (("certificate_sha256",), "f"*64),
            (("baseline_sha256",), "f"*64),
            (("signing_inputs", "unsigned_apk_sha256"), "f"*64),
            (("signing_inputs", "compiled_fixture_sha256"), "f"*64),
            (("signing_inputs", "signed_fixture_sha256"), self.apk),
            (("updater", "baseline_code"), 111),
            (("updater", "installed_code"), 113),
            (("updater", "apk_sha256"), "f"*64),
            (("updater", "transport"), "network"),
            (("updater", "live_github_discovery"), "PASS"),
            (("packaging", "backup_exclusions"), False),
            (("downgrade",), "PASS"),
            (("after_downgrade", "version_code"), 113),
        ):
            with self.subTest(keys=keys):
                changed = deepcopy(self.result)
                node = changed
                for key in keys[:-1]:
                    node = node[key]
                node[keys[-1]] = value
                with self.assertRaises(ValueError):
                    receipt.verify_rehearsal_receipt(changed, self.authority)

    def test_hosted_context_rejects_replay_and_wrong_owner(self):
        env = {
            "GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted",
            "GITHUB_EVENT_NAME": "push", "GITHUB_REPOSITORY": runtime.REPOSITORY,
            "GITHUB_REPOSITORY_ID": runtime.REPOSITORY_ID, "GITHUB_REF": runtime.REF,
            "GITHUB_RUN_ATTEMPT": "1", "GITHUB_JOB": "protected_upgrade",
            "GITHUB_ACTOR": runtime.OWNER, "GITHUB_TRIGGERING_ACTOR": runtime.OWNER,
            "GITHUB_ACTOR_ID": str(self.authority["owner_id"]), "GITHUB_SHA": self.authority["owner_commit"],
            "GITHUB_WORKFLOW_SHA": self.authority["owner_commit"],
            "GITHUB_WORKFLOW_REF": f"{runtime.REPOSITORY}/{runtime.WORKFLOW}@{runtime.REF}",
            "GITHUB_RUN_ID": str(self.authority["run_id"]),
        }
        runtime.hosted_context(env, self.authority)
        for field, bad in (("GITHUB_RUN_ATTEMPT","2"),("GITHUB_ACTOR","another"),
                           ("GITHUB_SHA","0"*40),("GITHUB_REF","refs/heads/main"),
                           ("GITHUB_RUN_ID","18"),("RUNNER_ENVIRONMENT","self-hosted")):
            with self.subTest(field=field), self.assertRaises(ValueError):
                runtime.hosted_context({**env, field: bad}, self.authority)


class RuntimeObservationTests(unittest.TestCase):
    def test_offline_effective_observations_are_fail_closed(self):
        responses = {
            ("cmd","wifi","status"): "Wifi is disabled",
            ("dumpsys","connectivity"): "Connectivity state:\n  Active default network: none\n  Networks:",
            ("settings","get","global","airplane_mode_on"): "1",
            ("ip","-4","route","show","default"): "",
            ("ip","-6","route","show","default"): "",
        }
        def check(values, expected):
            with patch.object(runtime,"shell",side_effect=lambda *args: values[args]):
                self.assertEqual(runtime.observed_offline_device(), expected)
        check(responses, True)
        for args, changed in (
            (("cmd","wifi","status"), "Wifi is enabled"),
            (("cmd","wifi","status"), "Wifi is disabled\nWifi is enabled"),
            (("dumpsys","connectivity"), "Connectivity state:"),
            (("dumpsys","connectivity"), "  Active default network: 42"),
            (("dumpsys","connectivity"), "Active default network: none\nActive default network: 42"),
            (("settings","get","global","airplane_mode_on"), "0"),
            (("ip","-4","route","show","default"), "default via 10.0.2.2 dev wlan0"),
            (("ip","-6","route","show","default"), "default via fe80::1 dev wlan0"),
        ):
            with self.subTest(args=args, changed=changed):
                check({**responses,args:changed},False)

    def test_initial_offline_configuration_retries_and_never_continues_on_failure(self):
        with patch.object(runtime, "shell", side_effect=["ranchu", "", "", ""]) as shell, \
             patch.object(runtime, "observed_offline_device", side_effect=[False, True]) as observe, \
             patch.object(runtime.time, "sleep"):
            runtime.configure_offline_device()
        self.assertEqual(shell.call_args_list, [call("getprop","ro.hardware"),
            call("cmd","connectivity","airplane-mode","enable"),call("svc","wifi","disable"),call("svc","data","disable")])
        self.assertEqual(observe.call_count,2)
        with patch.object(runtime,"shell",side_effect=["ranchu","","",""]), \
             patch.object(runtime,"observed_offline_device",return_value=False) as observe, \
             patch.object(runtime.time,"sleep"), self.assertRaises(ValueError):
            runtime.configure_offline_device()
        self.assertEqual(observe.call_count,15)
        with patch.object(runtime,"shell",return_value="physical"), self.assertRaises(ValueError):
            runtime.configure_offline_device()

    def test_original_home_focus_requires_unique_awake_primary_display(self):
        home = "com.example.launcher/.Home"
        windows = "Display: mDisplayId=0\n  mCurrentFocus=Window{abcdef u0 com.example.launcher/com.example.launcher.Home}\nDisplay: mDisplayId=1\n mCurrentFocus=null"
        power = "Power Manager State:\n  mWakefulness=Awake\nSettings and Configuration:\n  mWakefulness=Asleep"
        self.assertTrue(runtime.focused_original_home(home,windows,power))
        for bad in (windows.replace("u0", "u10"), windows.replace("mCurrentFocus=null","mCurrentFocus=Window{a u0 com.example.launcher/.Home}"),
                    windows + "\n mCurrentFocus=null", windows.replace("com.example.launcher.Home}", "Other}")):
            self.assertFalse(runtime.focused_original_home(home,bad,power))
        self.assertFalse(runtime.focused_original_home(home,windows,power.replace("  mWakefulness=Awake","  mWakefulness=Dozing")))

    def test_signature_requires_original_single_signer_and_both_schemes(self):
        verified = "\n".join((
            "Verified using v2 scheme (APK Signature Scheme v2): true",
            "Verified using v3 scheme (APK Signature Scheme v3): true",
            "Number of signers: 1",
            f"Signer #1 certificate SHA-256 digest: {runtime.CERTIFICATE}",
        ))
        with patch.object(runtime,"command",return_value=verified):
            runtime.check_original_signature(Path("/tools"),Path("synthetic.apk"))
        for bad in (verified.replace(runtime.CERTIFICATE, "c"*64), verified.replace("signers: 1","signers: 2"),
                    verified.replace("v3): true","v3): false")):
            with patch.object(runtime,"command",return_value=bad), self.assertRaises(ValueError):
                runtime.check_original_signature(Path("/tools"),Path("synthetic.apk"))

    def test_phase_rejects_partial_transcript_and_binds_exact_runtime_arguments(self):
        method, code = receipt.PHASES["after_restart"]
        name = f"{receipt.FIXTURE_TEST}#{method}"
        status = f"INSTRUMENTATION_STATUS: class={receipt.FIXTURE_TEST}\nINSTRUMENTATION_STATUS: test={method}\n"
        log = f"{status}INSTRUMENTATION_STATUS_CODE: 1\n{status}INSTRUMENTATION_STATUS_CODE: 0\n\nOK (1 test)\nINSTRUMENTATION_CODE: -1"
        identity = {"app_sha256":"a"*64,"instrumentation_sha256":"b"*64,"version_code":code}
        with patch.object(runtime,"shell",side_effect=["","",log]) as shell, \
             patch.object(runtime,"installed_identity",return_value=identity) as check, \
             patch.object(runtime,"require_offline_device") as offline:
            result = runtime.phase("after_restart","a"*64,"b"*64)
        self.assertEqual(offline.call_count,2)
        self.assertEqual(check.call_args_list,[call("a"*64,"b"*64,114)]*2)
        self.assertEqual(shell.call_args_list[-1],call("am","instrument","-w","-r","-e","restartCheck","true",
                    "-e","baselineCode","113","-e","candidateCode","114","-e","class",name,runtime.RUNNER))
        self.assertEqual(result, {"test":name,"before":identity,"after":identity,"transcript_sha256":sha256(log.encode()).hexdigest()})
        bad_log = log.replace("INSTRUMENTATION_STATUS_CODE: 0","INSTRUMENTATION_STATUS_CODE: -2")
        with patch.object(runtime,"shell",side_effect=["","",bad_log,""]), \
             patch.object(runtime,"installed_identity",return_value=identity), \
             patch.object(runtime,"require_offline_device"), self.assertRaises(ValueError):
            runtime.phase("after_restart","a"*64,"b"*64)

    def test_failure_diagnostic_has_no_payload(self):
        name = receipt.FIXTURE_TEST + "#verify"
        log = (f"INSTRUMENTATION_STATUS: stack=java.lang.AssertionError: sensitive synthetic payload\n"
               f" at {receipt.FIXTURE_TEST}.verify(UpgradeFixtureTest.kt:1448)\n"
               "INSTRUMENTATION_STATUS_CODE: -2\nFAILURES!!!\n")
        details = runtime.phase_failure_details(log, name)
        self.assertEqual(details["exceptions"], ["java.lang.AssertionError"])
        self.assertEqual(details["source_frames"][0]["source"], "UpgradeFixtureTest.kt:1448")
        self.assertEqual(details["status_codes"], [-2])
        self.assertTrue(details["explicit_failure"])
        self.assertNotIn("sensitive synthetic payload", json.dumps(details))

    def test_update_probe_rejects_other_source_and_codes_before_device_access(self):
        with patch.object(updater,"adb") as adb:
            for source, code in (("0"*40, 114),(receipt.CANDIDATE,113)):
                with self.assertRaises(ValueError):
                    updater.rehearsal(Path("synthetic.apk"),Path("synthetic-dir"),source,code)
            adb.assert_not_called()

    def test_published_baseline_and_candidate_identities(self):
        self.assertEqual(assets.BASELINE_SOURCE, "2b6e0e8a4d68f2b69443f93846c271cd0a8cd25d")
        self.assertEqual(assets.BASELINE_SHA256, "9797e3f10d981994d45b8be49bb3404fe130053726e5d01cc3c3f46318f597fd")
        self.assertEqual(assets.PUBLISHED_RELEASE, 506643551)
        self.assertEqual((assets.TAG,assets.BASELINE_CODE,assets.CANDIDATE_TAG,assets.CODE),("v2.6.10",113,"v2.6.11",114))
        self.assertEqual(assets.PUBLISHED_ASSETS[assets.APK],(984602789,224364592,assets.BASELINE_SHA256))
        release = {"id": assets.PUBLISHED_RELEASE, "tag_name": assets.TAG, "draft": False,
                   "prerelease": False, "assets": [
                       {"id": ident, "size": size, "digest": "sha256:" + digest, "name": name,
                        "state": "uploaded", "browser_download_url":
                            f"https://github.com/{runtime.REPOSITORY}/releases/download/{assets.TAG}/{name}"}
                       for name, (ident,size,digest) in assets.PUBLISHED_ASSETS.items()
                   ]}
        tag = {"ref": "refs/tags/" + assets.TAG, "object": {"type":"commit","sha":assets.BASELINE_SOURCE}}
        assets.published_release(release,tag)
        changed = deepcopy(release)
        changed["assets"][0]["digest"] = "sha256:" + "d"*64
        with self.assertRaises(ValueError):
            assets.published_release(changed,tag)
        with self.assertRaises(ValueError):
            assets.published_release(release,{**tag,"object":{"type":"commit","sha":"0"*40}})
        with patch.object(assets,"inspect",return_value="a"*64) as inspect:
            self.assertEqual(assets.inspect_candidate(Path("synthetic.apk"),Path("/tools")),"a"*64)
            inspect.assert_called_once_with(Path("synthetic.apk"),Path("/tools"),114,"2.6.11",signature_min_sdk=24)


if __name__ == "__main__":
    unittest.main()
