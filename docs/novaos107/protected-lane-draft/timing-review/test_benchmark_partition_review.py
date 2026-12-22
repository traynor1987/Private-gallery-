import copy
import json
from pathlib import Path
import unittest
import benchmark_partition_review as b
from verify_novaos107_security_continuity import BASELINE


def fixture():
    shards=[]
    for i in range(1,9):
        work=[{"cases":[f"Clazz{i}#method{j}"],"fixture":("sms-role" if i==1 and j==0 else None),
               "selections":[] if i==1 and j==0 else [f"Clazz{i}#method{j}"],"weight_ms":100+i+j}
               for j in range(3)]
        shards.append({"shard":i,"estimated_ms":sum(w["weight_ms"] for w in work),"work":work})
    return {"schema":1,"baseline_sha256":BASELINE,"source":"a"*40,"tree":"b"*40,
            "app_sha256":"c"*64,"instrumentation_sha256":"d"*64,"discovery_sha256":"e"*64,
            "toolchain_sha256":"f"*64,"run_id":1,"shards":shards,"jvm_cases":["Example#test"]}


class BenchmarkReview(unittest.TestCase):
    def test_historical_exact_receipt(self):
        raw=(Path(__file__).with_name("build106-final-receipt.json")).read_bytes()
        r=b.historical_receipt(raw)
        self.assertEqual(r["effective_shard_runner_seconds"],14735)
        self.assertEqual(r["effective_android_step_seconds"],12760)
        self.assertEqual(r["prepare_seconds"],1011)
        self.assertTrue(r["full_runner_time_unknown"])
        with self.assertRaises(ValueError): b.historical_receipt(raw+b" ")

    def test_equal_whole_units(self):
        raw=b.encoded(fixture())
        result=b.estimate(raw)
        self.assertEqual(result["scope"],b.SCOPE)
        self.assertEqual(result["android_cases"],24)
        self.assertEqual(len(result["alternate_partition_review_only"]),16)
        self.assertIsNone(result["owner_choice"])
        self.assertIsNone(result["actual_cold_warm_wall_and_runner_time"])

    def test_same_count_replacement_detected(self):
        r=b.estimate(b.encoded(fixture()))
        alt=copy.deepcopy(r["alternate_partition_review_only"])
        old=b.whole_tasks(alt,16)
        alt[0]["work"][0]["cases"]=["Replacement#test"]
        self.assertNotEqual(b.whole_tasks(alt,16),old)

    def test_duplicate_and_split_fixture_refused(self):
        for kind in ("duplicate","split","wrong-weight"):
            p=fixture()
            if kind=="duplicate":p["shards"][1]["work"][0]["cases"]=p["shards"][0]["work"][0]["cases"]
            if kind=="split":p["shards"][1]["work"][0]["fixture"]="sms-role"
            if kind=="wrong-weight":p["shards"][1]["estimated_ms"]=1
            with self.assertRaises(ValueError):b.estimate(b.encoded(p))

    def test_duplicate_json_key_refused(self):
        raw=b.encoded(fixture())
        with self.assertRaises(ValueError): b.estimate(raw[:-1]+b',"schema":1}')

if __name__=="__main__":unittest.main()
