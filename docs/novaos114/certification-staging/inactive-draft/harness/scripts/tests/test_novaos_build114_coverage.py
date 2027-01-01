import json
import unittest
from copy import deepcopy
from novaos_build114_coverage import RECORD, PARTITION, PRODUCT, TREE, load, verify_candidate, reviewed_partition
from novaos_build114_scope import readiness
from verify_novaos107_security_continuity import BASELINE
class Coverage114(unittest.TestCase):
    def setUp(self):
        self.p=load(PARTITION.read_bytes())
        self.plan={"schema":1,"source":"a"*40,"tree":"b"*40,"run_id":1,"product_source":PRODUCT,"product_tree":TREE,
                   "shards":self.p["shards"],"jvm_cases":self.p["jvm_case_identities"], "baseline_sha256":BASELINE,
                   **{k:"c"*64 for k in ("app_sha256","instrumentation_sha256","discovery_sha256","toolchain_sha256")}}
    def verify(self,p):
        return verify_candidate(json.dumps(p).encode(),"a"*40,"b"*40,1)
    def test_exact(self):
        v=self.verify(self.plan)
        self.assertEqual((v["android"],v["jvm"],v["focused"],v["standalone"]),(1743,1404,188,48))
    def test_missing_jvm(self):
        p=deepcopy(self.plan);p["jvm_cases"].pop()
        with self.assertRaises(ValueError):self.verify(p)
    def test_missing_android(self):
        p=deepcopy(self.plan);p["shards"][0]["work"][0]["cases"].pop()
        with self.assertRaises(ValueError):self.verify(p)
    def test_wrong_source(self):
        p=deepcopy(self.plan);p["product_source"]="c"*40
        with self.assertRaises(ValueError):self.verify(p)
    def test_mutated_fixture(self):
        p=deepcopy(self.plan)
        w=next(w for s in p["shards"] for w in s["work"] if w["fixture"] is not None);w["fixture"]=None
        with self.assertRaises(ValueError):self.verify(p)
    def test_scope_pin_is_required(self):
        # The production run independently calls readiness with owner-bound
        # environment. A blank environment must never authorize it.
        from unittest.mock import patch
        with patch.dict("os.environ",{},clear=True):
            with self.assertRaises(ValueError):readiness()
if __name__=="__main__":unittest.main()
