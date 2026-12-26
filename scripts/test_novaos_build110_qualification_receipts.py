import copy
import json
import os
from pathlib import Path
import unittest
from novaos_build110_qualification_receipts import verify_payloads,PIN_SHA256,digest
class Qualifications(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        p=Path(os.environ["NOVAOS110_RECEIPT_DIR"])
        raw=(p/"staging/docs/novaos110/certification-staging/qualification-receipts.json").read_bytes()
        assert digest(raw)==PIN_SHA256
        cls.pin=json.loads(raw)
        cls.payloads={k:(p/f"{r['artifact']['id']}.zip").read_bytes() for k,r in cls.pin["runs"].items()}
    def test_exact(self):
        r=verify_payloads(self.pin,self.payloads)
        self.assertEqual(len(r["development"]["android_cases"]),44)
        self.assertEqual(len(r["focused"]["android_cases"]),32)
        self.assertEqual(len(r["focused"]["jvm_cases"]),13)
        self.assertFalse(r["release"]["signed"])
    def test_wrong_product(self):
        p=copy.deepcopy(self.pin);p["source"]="0"*40
        with self.assertRaises(ValueError):verify_payloads(p,self.payloads)
    def test_missing_lane(self):
        r=dict(self.payloads);del r["model"]
        with self.assertRaises(ValueError):verify_payloads(self.pin,r)
    def test_tamper(self):
        r=dict(self.payloads);r["release"]=r["release"][:-1]+bytes([r["release"][-1]^1])
        with self.assertRaises(ValueError):verify_payloads(self.pin,r)
    def test_swap(self):
        r=dict(self.payloads);r["release"],r["model"]=r["model"],r["release"]
        with self.assertRaises(ValueError):verify_payloads(self.pin,r)
    def test_wrong_status(self):
        p=copy.deepcopy(self.pin);p["status"]="CERTIFIED"
        with self.assertRaises(ValueError):verify_payloads(p,self.payloads)
if __name__=="__main__":unittest.main()
