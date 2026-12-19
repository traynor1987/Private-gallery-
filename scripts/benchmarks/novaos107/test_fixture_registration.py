"""Registration race regression: exercise the actual historical helper with the overlay."""
import os
from pathlib import Path
import tempfile
import types
import unittest
from unittest.mock import patch
from diagnostic_overlay import NAMES, transform

ROOT = Path(os.environ.get("BENCHMARK_HISTORICAL_DIR", "../historical"))
NAME = "evidence179_processes.py"

class RegistrationTests(unittest.TestCase):
    def setUp(self):
        source = (ROOT / "scripts" / NAME).read_text()
        self.helper = types.ModuleType("fixture_helper")
        exec(compile(transform(NAME, source) if NAME in NAMES else source, NAME, "exec"), self.helper.__dict__)
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.path = Path(self.tmp.name) / "identity.json"
        self.output = str(Path(self.tmp.name) / "out.log")
        self.value = dict(pid=21, boot_id="boot", start_ticks=123, uid=1001,
                          executable="/usr/bin/python3", argv=["python3", "--serve"],
                          files={self.output:dict(device=1,inode=2)})
    def register(self, observations, timeout=1):
        with patch.object(self.helper, "descendants", return_value=[21]), patch.object(self.helper, "inventory", side_effect=observations) as inv:
            result = self.helper.register(self.path,21,"python3",["--serve"],[self.output],timeout=timeout)
            return result, inv.call_count
    def test_transient_permission_denial(self):
        value, calls = self.register([PermissionError("fd"),self.value,self.value])
        self.assertEqual(calls,3)
        self.assertEqual(value["outputs"],self.value["files"])
        self.assertEqual(value["start_ticks"],123)
        self.assertTrue(self.path.exists())
    def test_interrupted_snapshot_requires_two_new_reads(self):
        value,calls = self.register([self.value,PermissionError("fd"),self.value,self.value])
        self.assertEqual(calls,4)
        self.assertEqual(value["uid"],1001)
    def test_persistent_denial_fails_closed(self):
        with patch.object(self.helper,"descendants",return_value=[21]), patch.object(self.helper,"inventory",side_effect=PermissionError("fd")):
            with self.assertRaises(RuntimeError) as error:
                self.helper.register(self.path,21,"python3",["--serve"],[self.output],timeout=.1)
        self.assertIsInstance(error.exception.__cause__,PermissionError)
        self.assertFalse(self.path.exists())
    def test_ambiguous_ownership_still_fails(self):
        with patch.object(self.helper,"descendants",return_value=[21,22]), patch.object(self.helper,"inventory",side_effect=[self.value,dict(self.value,pid=22)]):
            with self.assertRaises(RuntimeError):
                self.helper.register(self.path,21,"python3",["--serve"],[self.output])
        self.assertFalse(self.path.exists())
    def test_denied_descendant_cannot_be_skipped(self):
        # First candidate matches, second is unreadable: whole scan must fail.
        with patch.object(self.helper,"descendants",return_value=[21,22]), patch.object(self.helper,"inventory",side_effect=[self.value,PermissionError("fd")]):
            with self.assertRaises(RuntimeError):
                self.helper.register(self.path,21,"python3",["--serve"],[self.output],timeout=0)
        self.assertFalse(self.path.exists())
