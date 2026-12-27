import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock


SCRIPTS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(SCRIPTS))
import ci_onion_probe as probe


class IndependentClientRecoveryTest(unittest.TestCase):
    def test_exact_retrieval_failure_allows_one_owned_client_replacement(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            report = root / "client-readiness.txt"
            with mock.patch.object(
                probe,
                "retrieve_exact",
                side_effect=RuntimeError(
                    "Controlled onion not retrievable by an independent Tor client"
                ),
            ) as retrieve, mock.patch.object(
                probe, "recover_independent_retrieval"
            ) as recover:
                probe.retrieve_with_one_client_recovery(
                    root, "a" * 56 + ".onion", "expected", 19050, report
                )
            retrieve.assert_called_once()
            recover.assert_called_once_with(root, "a" * 56 + ".onion", "expected")

    def test_non_retrieval_failure_is_not_recovered(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            with mock.patch.object(
                probe, "retrieve_exact", side_effect=RuntimeError("client stopped")
            ), mock.patch.object(
                probe, "recover_independent_retrieval"
            ) as recover:
                with self.assertRaisesRegex(RuntimeError, "client stopped"):
                    probe.retrieve_with_one_client_recovery(
                        root, "a" * 56 + ".onion", "expected", 19050, root / "report"
                    )
            recover.assert_not_called()

    def test_replacement_preserves_failure_and_requires_owned_stop(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "client-readiness.txt").write_text("NOT READY\n")
            (root / "client.identity.json").write_text("{}\n")
            (root / "client.pid").write_text("123\n")
            (root / "client.port").write_text("19050\n")
            (root / "client").mkdir()
            (root / "client" / "state").write_text("stale\n")

            def replacement(replacement_root, hostname, expected):
                self.assertFalse((replacement_root / "client").exists())
                self.assertFalse((replacement_root / "client.identity.json").exists())
                (replacement_root / "client-readiness.txt").write_text("PASS\n")

            with mock.patch.object(
                probe.processes179, "stop_file", return_value="stopped"
            ) as stop, mock.patch.object(
                probe, "verify_independent_retrieval", side_effect=replacement
            ):
                probe.recover_independent_retrieval(
                    root, "a" * 56 + ".onion", "expected"
                )

            stop.assert_called_once_with(root / "client.identity.json")
            self.assertEqual(
                (root / "client-readiness-attempt-1.txt").read_text(), "NOT READY\n"
            )
            self.assertEqual(
                (root / "client-recovery.txt").read_text(),
                "reason=independent-client-unreachable\n"
                "maximum_restarts=1\n"
                "retry=PASS\n",
            )

    def test_replacement_refuses_unowned_process(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "client-readiness.txt").write_text("NOT READY\n")
            (root / "client.identity.json").write_text("{}\n")
            (root / "client.pid").write_text("123\n")
            (root / "client.port").write_text("19050\n")
            (root / "client").mkdir()
            with mock.patch.object(
                probe.processes179, "stop_file", return_value="ownership-rejected"
            ), mock.patch.object(probe, "verify_independent_retrieval") as replacement:
                with self.assertRaisesRegex(RuntimeError, "ownership-rejected"):
                    probe.recover_independent_retrieval(
                        root, "a" * 56 + ".onion", "expected"
                    )
            replacement.assert_not_called()
            self.assertTrue((root / "client").is_dir())
            self.assertTrue((root / "client.identity.json").is_file())


class ProcessInventoryRecoveryTest(unittest.TestCase):
    def test_inaccessible_proc_fd_is_not_an_identity(self):
        with mock.patch.object(Path, "iterdir", side_effect=PermissionError("exec in progress")):
            self.assertIsNone(probe.processes179.inventory(os.getpid()))

    def test_registration_retries_and_requires_consecutive_complete_snapshots(self):
        p = probe.processes179
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            output = str(root / "fixture.log")
            value = dict(pid=123, boot_id="boot", start_ticks=1, uid=1000,
                         executable="/usr/bin/python3", argv=["python3", "--serve"],
                         files={output: dict(device=1, inode=2)})
            with mock.patch.object(p, "descendants", return_value=[123]), \
                 mock.patch.object(p, "inventory", side_effect=[None, value, None, value, value]) as inventory, \
                 mock.patch.object(p.time, "sleep"):
                result = p.register(root / "identity.json", 123, "python3", ["--serve"], [output])
            self.assertEqual(inventory.call_count, 5)
            self.assertEqual(result["outputs"], {output: dict(device=1, inode=2)})

    def test_cleanup_with_inaccessible_snapshot_never_signals(self):
        p = probe.processes179
        system = mock.Mock()
        system.open.return_value = 42
        system.inventory.return_value = None
        self.assertEqual(p.terminate({"pid": 123}, system=system), "ownership-rejected")
        system.send.assert_not_called()
        system.close.assert_called_once_with(42)


if __name__ == "__main__":
    unittest.main()
