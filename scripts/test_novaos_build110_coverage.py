"""Coverage guard tests based on synthetic small mutation of retained prior plan."""
import copy
import json
import os
from pathlib import Path
import unittest
from zipfile import ZipFile
from novaos_build110_coverage import RECORD,verify_candidate
class Coverage(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        path=Path(os.environ["NOVAOS110_PRIOR_PLAN_ZIP"])
        with ZipFile(path) as z:cls.prior=json.loads(z.read("plan.json"))
        cls.r=json.loads(RECORD.read_text())
    def candidate(self):
        p=copy.deepcopy(self.prior)
        p["source"],p["tree"],p["run_id"]="a"*40,"b"*40,1
        p["product_source"],p["product_tree"]=self.r["product"],self.r["product_tree"]
        p["jvm_cases"]+=self.r["new_jvm"]
        for c in self.r["new_android"]:
            p["shards"][7]["work"].append({"fixture":None,"cases":[c],"selections":[c],"weight_ms":1})
        return p
    def verify(self,p):return verify_candidate(json.dumps(p).encode(),"a"*40,"b"*40,1)
    def test_exact(self):
        r=self.verify(self.candidate())
        self.assertEqual((r["candidate_android"],r["candidate_jvm"]),(1679,1260))
    def test_prior_missing(self):
        p=self.candidate();p["shards"][0]["work"][0]["cases"].pop()
        with self.assertRaises(ValueError):self.verify(p)
    def test_prior_fixture_changed(self):
        p=self.candidate();p["shards"][0]["work"][0]["fixture"]="guardian"
        with self.assertRaises(ValueError):self.verify(p)
    def test_jvm_substitution(self):
        p=self.candidate();p["jvm_cases"][0]="fake.Test#replacement"
        with self.assertRaises(ValueError):self.verify(p)
    def test_new_missing(self):
        p=self.candidate();p["jvm_cases"].pop()
        with self.assertRaises(ValueError):self.verify(p)
    def test_combined_destructive_work(self):
        p=self.candidate()
        work=next(w for w in p["shards"][7]["work"] if w["cases"][0].split("#")[0] in self.r["standalone_disposable_classes"])
        another=next(w for w in p["shards"][7]["work"] if w["cases"][0] in self.r["new_android"] and w is not work)
        work["cases"]+=another["cases"];p["shards"][7]["work"].remove(another)
        with self.assertRaises(ValueError):self.verify(p)
    def test_extra_case(self):
        p=self.candidate();p["jvm_cases"].append("fake.Test#extra")
        with self.assertRaises(ValueError):self.verify(p)
    def test_wrong_source(self):
        p=self.candidate();p["product_source"]="c"*40
        with self.assertRaises(ValueError):self.verify(p)
if __name__=="__main__":unittest.main()
