import hashlib
import json
from pathlib import Path
import tempfile
import unittest
from zipfile import ZipFile
from hosted_inputs import extract_indexed_archive

class ArchiveTests(unittest.TestCase):
    def make(self, root, payload=b"fixture", entry="data/file", digest=None, extra=None):
        path=root/"input.zip"
        with ZipFile(path,"w") as z:
            z.writestr(entry,payload)
            z.writestr("receipt.json",json.dumps({"files":{entry:digest or hashlib.sha256(payload).hexdigest()}}))
            if extra:z.writestr(extra,b"unexpected")
        return path, hashlib.sha256(path.read_bytes()).hexdigest()
    def test_success(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); p,digest=self.make(root)
            extract_indexed_archive(p,digest,root/"out")
            self.assertEqual((root/"out/data/file").read_bytes(),b"fixture")
    def test_refuse_wrong_digest_traversal_index_and_overwrite(self):
        for entry, bad_digest, extra in [("../oops",None,None),("file","0"*64,None),("file",None,"extra")]:
            with self.subTest(entry=entry,bad_digest=bad_digest,extra=extra), tempfile.TemporaryDirectory() as d:
                root=Path(d); p,digest=self.make(root,entry=entry,digest=bad_digest,extra=extra)
                with self.assertRaises(ValueError):extract_indexed_archive(p,digest,root/"out")
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); p,digest=self.make(root)
            with self.assertRaises(ValueError):extract_indexed_archive(p,"0"*64,root/"out")
            (root/"out").mkdir()
            with self.assertRaises(ValueError):extract_indexed_archive(p,digest,root/"out")
