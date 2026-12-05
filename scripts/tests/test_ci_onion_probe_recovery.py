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


if __name__ == "__main__":
    unittest.main()
