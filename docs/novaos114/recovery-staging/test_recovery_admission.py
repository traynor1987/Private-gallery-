import json, unittest
from copy import deepcopy
from pathlib import Path
from recovery_admission import validate_plan,require_release_admission,complete_pins
class TestRecovery(unittest.TestCase):
    def setUp(self):
        self.original={"source":"a"*40,"tree":"b"*40,"run_id":"1","app_sha256":"c"*64,
            "instrumentation_sha256":"d"*64,"discovery_sha256":"e"*64,
            "toolchain_sha256":"f"*64,"model_package_receipt_sha256":"9"*64,"product_source":"1"*40,"product_tree":"2"*40,
            "jvm_cases":[f"j{i}" for i in range(1404)],"shards":[]}
        counts=[288,138,195,196,246,196,253,231]
        for n,count in enumerate(counts,1):
            self.original["shards"].append({"shard":n,"work":[{"cases":[f"{n}:{i}" for i in range(count)],"fixture":"sms-role" if n==4 else None}]})
        self.new=deepcopy(self.original)
        self.new.update(source="3"*40,tree="4"*40,run_id="2",app_sha256="5"*64,instrumentation_sha256="6"*64,discovery_sha256="7"*64,model_package_receipt_sha256="8"*64)
    def check(self,plan):
        validate_plan(self.original,plan,"3"*40,"4"*40,2)
    def test_separate_execution_same_inventory(self): self.check(self.new)
    def test_reject_changed_non_execution_fields(self):
        for field in ("product_source","product_tree","toolchain_sha256","jvm_cases","shards"):
            with self.subTest(field=field):
                wrong=deepcopy(self.new); wrong[field]=None
                with self.assertRaises(ValueError): self.check(wrong)
    def test_reject_origin_substitution(self):
        for field in ("source","tree","run_id","app_sha256","instrumentation_sha256","model_package_receipt_sha256"):
            wrong=deepcopy(self.new);wrong[field]=self.original[field]
            with self.subTest(field=field),self.assertRaises(ValueError): self.check(wrong)
    def test_dormant_gate_blocks(self):
        self.assertFalse(complete_pins())
        with self.assertRaises(ValueError): require_release_admission()
if __name__=="__main__": unittest.main()
