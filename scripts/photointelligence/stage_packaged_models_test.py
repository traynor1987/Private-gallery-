import hashlib
import json
from pathlib import Path
import tempfile
import unittest
from stage_packaged_models import admission_pins, stage

class StageTest(unittest.TestCase):
    def test_pending_refused(self):
        with self.assertRaises(ValueError):
            admission_pins({"schema":1,"status":"pending"})

    def test_verified_copy_and_no_overwrite(self):
        with tempfile.TemporaryDirectory() as td:
            root=Path(td); source=root/"source"; model=source/"photointelligence"
            (model/"licenses").mkdir(parents=True)
            data=b"synthetic manifest fixture"
            notice=b"synthetic licence fixture"
            (model/"semantic-uint8.onnx").write_bytes(data)
            (model/"licenses/TinyCLIP-MIT.txt").write_bytes(notice)
            pins={name:(len(v),len(v),hashlib.sha256(v).hexdigest())
                  for name,v in {"semantic-uint8.onnx":data,"licenses/TinyCLIP-MIT.txt":notice}.items()}
            out=root/"out"
            stage(source,out,pins)
            self.assertEqual((out/"photointelligence/semantic-uint8.onnx").read_bytes(),data)
            with self.assertRaises(ValueError):
                stage(source,out,pins)

    def test_mismatch_and_symlink_never_publish(self):
        with tempfile.TemporaryDirectory() as td:
            root=Path(td); source=root/"source"; model=source/"photointelligence"
            (model/"licenses").mkdir(parents=True)
            (model/"semantic-uint8.onnx").write_bytes(b"corrupt")
            pins={"semantic-uint8.onnx":(3,20,hashlib.sha256(b"correct").hexdigest())}
            out=root/"out"
            with self.assertRaises(ValueError):
                stage(source,out,pins)
            self.assertFalse(out.exists())
            (model/"semantic-uint8.onnx").unlink()
            elsewhere=root/"elsewhere"; elsewhere.write_bytes(b"correct")
            (model/"semantic-uint8.onnx").symlink_to(elsewhere)
            with self.assertRaises(OSError):
                stage(source,out,pins)
            self.assertFalse(out.exists())

if __name__=="__main__":
    unittest.main()
