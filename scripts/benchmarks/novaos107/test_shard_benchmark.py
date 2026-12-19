import copy
import hashlib
import json
import os
from pathlib import Path
import unittest
from shard_benchmark import repartition, validate_layout, load_certified_inputs, verify_trial, summarize

ROOT = Path(os.environ.get("BENCHMARK_INPUT_DIR", "."))
def fixture():
    plan = {"shards":[],"jvm_cases":["Jvm#one"]}
    for i in range(1,9):
        work = [{"cases":[f"Class{i}#a"],"fixture":f"fixture{i}" if i<=5 else None,
                 "selections":[] if i<=5 else [f"Class{i}#a"],"weight_ms":100+i},
                {"cases":[f"Class{i}#b"],"fixture":None,"selections":[f"Class{i}#b"],"weight_ms":20+i}]
        plan["shards"].append({"shard":i,"estimated_ms":120+2*i,"work":work})
    return plan

class TestBenchmark(unittest.TestCase):
    def test_atomic_units_and_fixture_isolation(self):
        p=fixture()
        original=copy.deepcopy(p)
        layout=repartition(p,16)
        self.assertEqual(len(layout),16)
        self.assertEqual(p,original)
        self.assertEqual([s["shard"] for s in layout],list(range(1,17)))
        self.assertTrue(all(len(s["work"])==1 for s in layout))
        self.assertEqual(sorted(x for s in layout for t in s["work"] for x in t["cases"]),
                         sorted(f"Class{i}#{x}" for i in range(1,9) for x in ("a","b")))
        self.assertEqual(repartition(p,16),layout)
        self.assertEqual(repartition(p,8),p["shards"])
    def test_duplicate_or_missing_case_rejected(self):
        p=fixture()
        bad=copy.deepcopy(p); bad["shards"][1]["work"][1]["cases"]=["Class1#a"]
        with self.assertRaises(ValueError): repartition(bad,16)
        candidate=repartition(p,16); candidate[0]["work"][0]["cases"]=["Fake#case"]
        with self.assertRaises(ValueError): validate_layout(p,candidate,16)
    def test_no_fixture_or_selector_mutation(self):
        p=fixture(); candidate=repartition(p,16)
        candidate[0]["work"][0]["fixture"]=None
        with self.assertRaises(ValueError): validate_layout(p,candidate,16)
        candidate=repartition(p,16); candidate[-1]["work"][0]["selections"]=["Fake#case"]
        with self.assertRaises(ValueError): validate_layout(p,candidate,16)
    def test_reject_shared_fixture_runner(self):
        p=fixture(); candidate=repartition(p,8)
        moved=candidate[1]["work"].pop(0)
        candidate[1]["estimated_ms"]-=moved["weight_ms"]
        candidate[0]["work"].append(moved);candidate[0]["estimated_ms"]+=moved["weight_ms"]
        with self.assertRaises(ValueError): validate_layout(p,candidate,8)
    def test_invalid_counts_and_weights(self):
        p=fixture()
        with self.assertRaises(ValueError): repartition(p,9)
        p["shards"][0]["work"][0]["weight_ms"]=-1
        with self.assertRaises(ValueError): repartition(p,16)
    def test_real_certified_inventory_and_estimate(self):
        p, receipt, digest=load_certified_inputs(ROOT/"prepare.zip",ROOT/"aggregate.zip")
        self.assertEqual(digest,"f06e8f1b9441557d14393cb8823c8e6fc8cdc8ea46a98a8441ba432b4db9f93b")
        self.assertEqual(len(p["jvm_cases"]),928)
        self.assertEqual(sum(len(t["cases"]) for s in p["shards"] for t in s["work"]),1452)
        r=summarize(p,receipt,digest)
        self.assertEqual(r["mode"],"planning-only-not-certification")
        self.assertEqual(r["work_units"],33)
        self.assertEqual(r["eight"]["max_estimated_ms"],1371377)
        self.assertLess(r["sixteen"]["max_estimated_ms"],1371377)
        self.assertEqual(r["eight"]["total_estimated_ms"],r["sixteen"]["total_estimated_ms"])
    def test_reject_archive_substitution(self):
        import tempfile
        with tempfile.TemporaryDirectory() as tmp:
            f=Path(tmp)/"fake.zip";f.write_bytes(b"not authentic")
            with self.assertRaises(ValueError): load_certified_inputs(f,ROOT/"aggregate.zip")
    def test_trial_missing_duplicate_wrong_binding_or_failure_rejected(self):
        p=fixture();layout=repartition(p,16)
        binding={"plan_sha256":"a"*64,"source":"b"*40,"tree":"c"*40,
                 "toolchain_sha256":"d"*64,"app_sha256":"e"*64,
                 "instrumentation_sha256":"f"*64,"workflow_sha256":"1"*64,
                 "run_id":100,"attempt":1,"arm":16}
        receipts=[{**binding,"mode":"benchmark-only","shard":s["shard"],"result":"PASS",
                   "job_id":1000+s["shard"],"cases":sorted(c for t in s["work"] for c in t["cases"])}
                  for s in layout]
        verify_trial(layout,binding,receipts)
        for key,value in (("source","bad"),("tree","bad"),("app_sha256","bad"),
                          ("workflow_sha256","bad"),("attempt",2),("attempt",True),("arm",16.0),("result","FAIL"),
                          ("toolchain_sha256","bad"),("instrumentation_sha256","bad"),("arm",8),
                          ("cases",["Wrong#case"]),("run_id",99),("mode","certification")):
            other=copy.deepcopy(receipts);other[0][key]=value
            with self.assertRaises(ValueError,msg=key):verify_trial(layout,binding,other)
        with self.assertRaises(ValueError):verify_trial(layout,binding,receipts[:-1])
        with self.assertRaises(ValueError):verify_trial(layout,binding,receipts+[receipts[0]])
        other=copy.deepcopy(receipts);other[1]["job_id"]=other[0]["job_id"]
        with self.assertRaises(ValueError):verify_trial(layout,binding,other)

if __name__=="__main__": unittest.main()
