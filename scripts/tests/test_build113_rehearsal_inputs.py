"""Synthetic host checks; no credentials, signing, device or network."""
import copy
import json
import sys
from pathlib import Path
import unittest
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import novaos_build113_rehearsal_inputs as i
from novaos_build113_rehearsal_pins import *

def aggregate():
    rows=[{"shard":n,"attempt":a,"artifact_id":aid,"artifact_digest":"sha256:"+d,
           "android_cases":1735 if n==1 else 0} for n,(a,aid,d) in SHARDS.items()]
    return {"schema":1,"decision":"PASS","attempt":3,"product_source":CANDIDATE,"product_tree":CANDIDATE_TREE,
            "android_cases":1735,"jvm_cases":1362,"scope_sha256":SCOPE,"required_inventory_sha256":INVENTORY,
            "model_admission_sha256":MODEL_ADMISSION,"runtime_aar_sha256":RUNTIME_AAR,
            "build112_inventory_sha256":PRIOR_INVENTORY,"qualification_pin_sha256":QUALIFICATION_PIN,
            "prepare":{"artifact_id":18398575785,"attempt":1,"artifact_digest":"sha256:"+PREPARED},"shards":rows}

class EvidenceTests(unittest.TestCase):
    def test_exact_pinset(self):
        i.require_complete_pinset()
        self.assertEqual(i.verify_aggregate(json.dumps(aggregate()).encode())["decision"],"PASS")
    def test_wrong_source_scope_inventory_or_counts(self):
        for k,v in (("product_source","0"*40),("product_tree","0"*40),("decision","FAIL"),("attempt",2),
                    ("scope_sha256","0"*64),("android_cases",1734),("jvm_cases",1361),
                    ("required_inventory_sha256","0"*64),("runtime_aar_sha256","0"*64)):
            r=aggregate();r[k]=v
            with self.subTest(k=k),self.assertRaises(ValueError): i.verify_aggregate(json.dumps(r).encode())
    def test_each_shard_receipt_pinned(self):
        for n in range(8):
            for k,v in (("artifact_id",1),("artifact_digest","sha256:"+"0"*64),("attempt",4)):
                r=aggregate();r["shards"][n][k]=v
                with self.subTest(n=n,k=k),self.assertRaises(ValueError): i.verify_aggregate(json.dumps(r).encode())
    def test_missing_or_duplicate_shard(self):
        for kind in ("missing","duplicate"):
            r=aggregate()
            if kind=="missing":r["shards"].pop()
            else:r["shards"][-1]=copy.deepcopy(r["shards"][0])
            with self.assertRaises(ValueError):i.verify_aggregate(json.dumps(r).encode())
    def test_shared_input_substitution(self):
        r=aggregate();r["prepare"]["artifact_id"]=1
        with self.assertRaises(ValueError):i.verify_aggregate(json.dumps(r).encode())

if __name__=="__main__": unittest.main()
