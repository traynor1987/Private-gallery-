"""Synthetic-only tests of model binary admission (not real model inference)."""
import hashlib
import tempfile
import unittest
from pathlib import Path
from model_qualification import verify_bytes, verify_path

class ModelAdmissionTest(unittest.TestCase):
    def setUp(self):
        self.payload = b"synthetic model fixture only"
        self.digest = hashlib.sha256(self.payload).hexdigest()
    def test_exact_bytes(self):
        verify_bytes(self.payload,len(self.payload),self.digest)
    def test_wrong_same_length(self):
        with self.assertRaises(ValueError): verify_bytes(b"X"+self.payload[1:],len(self.payload),self.digest)
    def test_truncated(self):
        with self.assertRaises(ValueError): verify_bytes(self.payload[:-1],len(self.payload),self.digest)
    def test_rejects_links_and_wrong_size(self):
        with tempfile.TemporaryDirectory() as tmp:
            f=Path(tmp)/"model"; f.write_bytes(self.payload)
            link=Path(tmp)/"link"; link.symlink_to(f)
            self.assertEqual(verify_path(f,len(self.payload),self.digest),self.digest)
            with self.assertRaises(ValueError): verify_path(link,len(self.payload),self.digest)
            with self.assertRaises(ValueError): verify_path(f,len(self.payload)+1,self.digest)

if __name__ == "__main__": unittest.main()
