"""Fixture context and side-effect boundary checks for the reviewed source."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from novaos_build100_whats_up_pr_first import CI_REF, FULL_PATH


@unittest.skipUnless(os.environ.get("RUN_PR_FIRST_CLEAN_FIXTURE_SMOKE") == "1",
                     "Requires the exact clean PR-first rehearsal checkout")
class DisposableFixtureBoundaries(unittest.TestCase):
    def setUp(self):
        fixtures = tempfile.TemporaryDirectory()
        self.addCleanup(fixtures.cleanup)
        self.root = Path(fixtures.name)
        wrappers = self.root / "bin"
        wrappers.mkdir()
        self.log = self.root / "commands.log"
        self.workspace = self.root / "workspace"
        for executable in ("wg", "tcpdump", "iptables", "tor", "sudo", "adb"):
            path = wrappers / executable
            path.write_text(
                '#!/bin/sh\nprintf "%s %s\\n" "${0##*/}" "$*" >> "$COMMAND_LOG"\n'
                'case "${0##*/}" in wg|adb) exit 55;; esac\n'
                'case "$*" in *evidence179_processes.py*stop*) printf "stopped\\n";; esac\n'
                'exit 0\n'
            )
            path.chmod(0o755)
        self.env = dict(os.environ, PATH=str(wrappers) + ":" + os.environ["PATH"],
                        RUNNER_TEMP=str(self.root), GITHUB_WORKSPACE=str(self.workspace),
                        COMMAND_LOG=str(self.log), GITHUB_REF=CI_REF,
                        GITHUB_WORKFLOW_REF=f"traynor1987/Private-gallery-/{FULL_PATH}@{CI_REF}",
                        GITHUB_JOB="full_security", GITHUB_WORKFLOW="NovaOS Build 100 What’s Up full Android 17 security",
                        EVIDENCE179_ONION_HTTPS_URL="https://" + "a" * 56 + ".onion")

    def invoke(self, args, *, integration=False, **settings):
        command = subprocess.run(args, env=dict(self.env, **settings), text=True, capture_output=True)
        if integration:
            self.assertEqual(command.returncode, 0, command.stderr)
        return command.returncode

    def test_exact_fixture_roles_and_no_fallback_to_legacy_mixed_context(self):
        for surface, job in (("vpn", "reproduce"), ("vpn", "full_security"),
                             ("hidden", "full_security"), ("evidence", "full_security"), ("onion", "full_security")):
            self.invoke(["bash", "scripts/verify_novaos_fixture_context.sh", surface],
                        GITHUB_JOB=job, integration=True)
        for job, overrides in (
            ("reproduce", {}), ("compare", {}), ("debug_upgrade", {}),
            ("full_security", {"GITHUB_RUN_ATTEMPT": "2"}),
            ("full_security", {"GITHUB_EVENT_NAME": "pull_request"}),
            ("full_security", {"GITHUB_REF": "refs/heads/release/1.7.9-evidence-locker"}),
            ("full_security", {"GITHUB_WORKFLOW_REF": "other/repo/" + FULL_PATH + "@" + CI_REF}),
        ):
            with self.subTest(job=job, overrides=overrides):
                result = self.invoke(["bash", "scripts/verify_novaos_fixture_context.sh", "evidence"],
                                     GITHUB_JOB=job, **overrides)
                self.assertNotEqual(result, 0)
        self.assertFalse(self.log.exists())

    def test_vpn_setup_cleanup_and_hidden_route_enter_only_expected_jobs(self):
        stopped = self.invoke(["bash", "scripts/setup_hidden_vpn_fixture1762.sh"], GITHUB_JOB="reproduce")
        self.assertEqual(stopped, 55)
        self.assertEqual(self.log.read_text().strip(), "wg genkey")
        self.log.unlink()
        self.invoke(["bash", "scripts/cleanup_hidden_vpn_fixture1762.sh"], GITHUB_JOB="reproduce", integration=True)
        self.assertIn("sudo ip link delete pg1762", self.log.read_text())
        self.log.unlink()
        self.assertNotEqual(self.invoke(["bash", "scripts/run_hidden_space_routes.sh"], GITHUB_JOB="reproduce"), 0)
        self.assertFalse(self.log.exists())
        self.assertNotEqual(self.invoke(["bash", "scripts/run_hidden_space_routes.sh"]), 0)
        self.assertEqual(self.log.read_text().strip(), "adb shell getprop ro.kernel.qemu")

    def test_evidence_nested_archive_drain_onion_and_cleanup_use_same_guard(self):
        self.assertNotEqual(self.invoke(["bash", "scripts/run_evidence179.sh"]), 0)
        self.assertEqual(self.log.read_text().strip(), "adb shell getprop ro.kernel.qemu")
        self.log.unlink()
        base = Path("app/build/evidence179")
        base.mkdir(parents=True, exist_ok=True)
        (base / "host-phases.jsonl").write_text(
            '{"case":"vpn_revoke","kind":"end"}\n{"case":"vpn_loss","kind":"end"}\n'
        )
        private = self.root / "private-gallery-vpn1762"
        private.mkdir()
        (private / "server.identity.json").write_text("{}")
        for helper in ("archive_evidence179_routes.py", "drain_evidence179_vpn.py", "ci_onion_probe.py"):
            self.assertNotEqual(self.invoke([sys.executable, "-B", "scripts/" + helper, "--stop"],
                                            GITHUB_JOB="reproduce"), 0)
        self.assertFalse(self.log.exists())
        self.invoke([sys.executable, "-B", "scripts/drain_evidence179_vpn.py"], integration=True)
        self.assertIn("sudo ss -K", self.log.read_text())
        self.invoke(["bash", "scripts/cleanup_evidence179_routes.sh"], integration=True)
        self.assertTrue((base / "capture.json").is_file())
        self.assertTrue(Path("app/build/acceptance-diagnostics/onion-fixture/cleanup-ownership.json").is_file())
