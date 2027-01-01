"""Synthetic plan continuity only; these are not certification receipts."""
import copy
import json
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from novaos_build113_coverage import (
    PARTITION, PRODUCT, TREE, RECORD, reviewed_partition, verify_candidate, standalone_cases,
)
from verify_novaos107_security_continuity import BASELINE

class Build113PlanTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.draft = json.loads(PARTITION.read_text())
        cls.android = {c for s in cls.draft["shards"] for w in s["work"] for c in w["cases"]}
        cls.jvm = set(cls.draft["jvm_case_identities"])
        cls.source, cls.tree, cls.run_id = "a" * 40, "b" * 40, 1234
        cls.original = {
            "schema": 1, "source": cls.source, "tree": cls.tree, "run_id": cls.run_id,
            "product_source": PRODUCT, "product_tree": TREE,
            "baseline_sha256": BASELINE,
            **{k: "c" * 64 for k in ("app_sha256", "instrumentation_sha256",
                "discovery_sha256", "toolchain_sha256")},
            "jvm_cases": sorted(cls.jvm), "shards": cls.draft["shards"],
        }

    def verify(self, plan=None, **kwargs):
        return verify_candidate(json.dumps(self.original if plan is None else plan).encode(),
                                self.source, self.tree, self.run_id, **kwargs)

    def test_exact_coverage_and_fixtures(self):
        p = self.verify()
        self.assertEqual((p["android"], p["jvm"], p["focused"], p["standalone"]),
                         (1735, 1362, 157, 33))
        self.assertEqual(p["shard_counts"], [287, 137, 194, 195, 245, 195, 252, 230])

    def test_fresh_discovery_missing_android_rejects(self):
        with self.assertRaises(ValueError):
            reviewed_partition(self.android - {next(iter(self.android))}, self.jvm)

    def test_fresh_discovery_extra_android_rejects(self):
        with self.assertRaises(ValueError):
            reviewed_partition(self.android | {"Synthetic#extra"}, self.jvm)

    def test_fresh_discovery_missing_jvm_rejects(self):
        with self.assertRaises(ValueError):
            reviewed_partition(self.android, self.jvm - {next(iter(self.jvm))})

    def test_fresh_discovery_extra_jvm_rejects(self):
        with self.assertRaises(ValueError):
            reviewed_partition(self.android, self.jvm | {"Synthetic#extra"})

    def test_modified_partition_rejects_even_same_semantics(self):
        with self.assertRaises(ValueError):
            reviewed_partition(self.android, self.jvm, PARTITION.read_bytes() + b" ")

    def test_changed_fixture_rejects(self):
        p = copy.deepcopy(self.original)
        next(w for s in p["shards"] for w in s["work"] if w["fixture"])["fixture"] = None
        with self.assertRaises(ValueError): self.verify(p)

    def test_duplicate_selector_rejects(self):
        p = copy.deepcopy(self.original)
        next(w for s in p["shards"] for w in s["work"] if w["fixture"] is None)["selections"] *= 2
        with self.assertRaises(ValueError): self.verify(p)

    def test_changed_batch_assignment_rejects(self):
        p = copy.deepcopy(self.original)
        a, b = p["shards"][0], p["shards"][1]
        wa = next(w for w in a["work"] if w["fixture"] is None)
        wb = next(w for w in b["work"] if w["fixture"] is None)
        a["work"].remove(wa); b["work"].remove(wb)
        a["work"].append(wb); b["work"].append(wa)
        a["estimated_ms"] += wb["weight_ms"]-wa["weight_ms"]
        b["estimated_ms"] += wa["weight_ms"]-wb["weight_ms"]
        with self.assertRaises(ValueError): self.verify(p)

    def test_all_33_standalone_exclusions_are_exact(self):
        cases = standalone_cases(self.android)
        self.assertEqual(len(cases), 33)
        with self.assertRaises(ValueError):
            standalone_cases(self.android - {next(iter(cases))})

    def test_wrong_product_rejects(self):
        p = copy.deepcopy(self.original)
        p["product_source"] = "d"*40
        with self.assertRaises(ValueError): self.verify(p)

    def test_wrong_wrapper_rejects(self):
        p = copy.deepcopy(self.original)
        p["source"] = "d"*40
        with self.assertRaises(ValueError): self.verify(p)

    def test_wrong_record_rejects(self):
        with self.assertRaises(ValueError):
            self.verify(record_raw=RECORD.read_bytes()+b" ")

    def test_duplicate_android_or_jvm_identity_rejects(self):
        for platform in ["android", "jvm"]:
            with self.subTest(platform=platform):
                p = copy.deepcopy(self.original)
                if platform == "jvm":
                    p["jvm_cases"].append(p["jvm_cases"][0])
                else:
                    p["shards"][0]["work"][0]["cases"].append(p["shards"][0]["work"][0]["cases"][0])
                with self.assertRaises(ValueError): self.verify(p)

if __name__ == "__main__":
    unittest.main()
