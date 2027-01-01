"""Synthetic host tests only; no real prior or candidate plans."""
import copy
import unittest
from verify_coverage import RECORD, decode, record, verify_case_continuity, verify_identity
from verify_novaos107_security_continuity import BASELINE


def unit(case, fixture=None):
    return {"fixture": fixture, "cases": [case], "selections": [case]}


def prior_plan():
    return {
        "schema": 1, "baseline_sha256": BASELINE, "source": "a"*40, "tree": "b"*40,
        "product_source": "c"*40, "product_tree": "d"*40, "run_id": 123,
        **{k: "e"*64 for k in ("app_sha256", "instrumentation_sha256", "discovery_sha256", "toolchain_sha256")},
        "jvm_cases": ["foo.Jvm#old"],
        "shards": [{"shard": i, "work": [unit(f"foo.C{i}#old", "guardian" if i == 1 else None)]}
                   for i in range(1, 9)],
    }


def candidate_plan(prior):
    plan = copy.deepcopy(prior)
    plan["shards"][0]["work"].append(unit("foo.New#new"))
    plan["jvm_cases"].append("foo.Jvm#new")
    return plan


class ContinuityTest(unittest.TestCase):
    def setUp(self):
        self.prior = prior_plan()
        self.candidate = candidate_plan(self.prior)

    def check(self):
        return verify_case_continuity(self.prior, self.candidate,
                                      ["foo.New#new"], ["foo.Jvm#new"],
                                      ["foo.C2#old"], ["foo.C3"])

    def test_exact_inventory_and_isolation(self):
        result = self.check()
        self.assertEqual(result["candidate_android"], 9)
        self.assertEqual(result["candidate_jvm"], 2)
        self.assertEqual(result["standalone_android"], 3)

    def test_missing_prior_android(self):
        self.candidate["shards"][0]["work"][0]["cases"] = ["foo.C1#replaced"]
        with self.assertRaises(ValueError):
            self.check()

    def test_missing_prior_jvm(self):
        self.candidate["jvm_cases"].remove("foo.Jvm#old")
        with self.assertRaises(ValueError):
            self.check()

    def test_unknown_addition(self):
        self.candidate["jvm_cases"].append("foo.Jvm#unreviewed")
        with self.assertRaises(ValueError):
            self.check()

    def test_fixture_moved(self):
        self.candidate["shards"][0]["work"][0]["fixture"] = None
        with self.assertRaises(ValueError):
            self.check()

    def test_standalone_batch_combined(self):
        self.candidate["shards"][1]["work"][0]["selections"] = ["foo.C2"]
        with self.assertRaises(ValueError):
            self.check()

    def test_new_case_not_separately_selected(self):
        self.candidate["shards"][0]["work"][1]["selections"] = ["foo.New"]
        with self.assertRaises(ValueError):
            self.check()

    def test_wrong_candidate_identity(self):
        with self.assertRaises(ValueError):
            verify_identity(self.prior, "f"*40, "b"*40, "c"*40, "d"*40, 123)

    def test_duplicate_and_tampered_record(self):
        with self.assertRaises(ValueError):
            decode(b'{"a":1,"a":2}')
        record(RECORD.read_bytes())
        with self.assertRaises(ValueError):
            record(RECORD.read_bytes() + b" ")

if __name__ == "__main__":
    unittest.main()
