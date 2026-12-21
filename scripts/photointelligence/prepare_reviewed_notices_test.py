import hashlib
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import prepare_reviewed_notices as prep
from stage_packaged_models import NOTICE_NAMES

class NoticePreparationTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.source = self.root / "source"
        self.source.mkdir()
        self.output = self.root / "licenses"
        self.data = {name: name.encode() for name in NOTICE_NAMES}
        self.pins = {"licenses/"+name: (len(raw), len(raw), hashlib.sha256(raw).hexdigest())
                     for name, raw in self.data.items()}
        for name, raw in self.data.items():
            (self.source / name).write_bytes(raw)

    def test_pending_fails_before_output(self):
        with self.assertRaises(ValueError):
            prep.stage_notices(self.root/"absent", self.output, {"schema":1,"status":"pending"})
        self.assertFalse(self.output.exists())

    def test_complete_local_copy_no_overwrite(self):
        with patch.object(prep, "admission_pins", return_value=self.pins):
            prep.stage_notices(self.source, self.output, {})
            self.assertEqual({p.name:p.read_bytes() for p in self.output.iterdir()}, self.data)
            with self.assertRaises(ValueError):
                prep.stage_notices(self.source, self.output, {})

    def test_extra_missing_and_modified_never_publish(self):
        with patch.object(prep, "admission_pins", return_value=self.pins):
            extra = self.source / "extra.txt"
            extra.write_bytes(b"extra")
            with self.assertRaises(ValueError):
                prep.stage_notices(self.source, self.output, {})
            self.assertFalse(self.output.exists())
            extra.unlink()
            name = "Eigen-Source-Availability.txt"
            item = self.source / name
            item.unlink()
            with self.assertRaises(ValueError):
                prep.stage_notices(self.source, self.output, {})
            self.assertFalse(self.output.exists())
            item.write_bytes(b"bad")
            with self.assertRaises(ValueError):
                prep.stage_notices(self.source, self.output, {})
            self.assertFalse(self.output.exists())
            item.unlink()
            outside = self.root / "elsewhere"
            outside.write_bytes(self.data[name])
            item.symlink_to(outside)
            with self.assertRaises(OSError):
                prep.stage_notices(self.source, self.output, {})
            self.assertFalse(self.output.exists())

if __name__ == "__main__":
    unittest.main()
