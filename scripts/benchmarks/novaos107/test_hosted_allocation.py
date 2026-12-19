import unittest
import os
from pathlib import Path
from shard_benchmark import load_certified_inputs, validate_layout, repartition
from hosted_allocation import hosted_layout

class HostedAllocationTest(unittest.TestCase):
    def test_exact_real_inventory_and_each_shard_has_broad_batch(self):
        root=Path(os.environ.get("BENCHMARK_INPUT_DIR", "."))
        p,_,_=load_certified_inputs(root/"prepare.zip",root/"aggregate.zip")
        old=repartition(p,16)
        self.assertTrue(any(not any(t["selections"] for t in s["work"]) for s in old))
        result=hosted_layout(p)
        validate_layout(p,result,16)
        self.assertTrue(all(any(t["selections"] for t in s["work"]) for s in result))
        self.assertEqual(max(s["estimated_ms"] for s in result),946456)
        self.assertEqual(hosted_layout(p),result)
