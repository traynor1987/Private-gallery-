import unittest
from verify_novaos107_security_continuity import BASELINE, inventory, continuous


def sample():
    return {"schema": 1, "source": "f"*40, "tree": "e"*40, "run_id": 1,
            "baseline_sha256": BASELINE,
            **{k: "a"*64 for k in ("app_sha256", "instrumentation_sha256", "discovery_sha256", "toolchain_sha256")},
            "shards": [{"shard": i, "work": [{"fixture": "sms-role" if i == 1 else None,
                         "cases": [f"A.Test#test{i}"]}]} for i in range(1, 9)],
            "jvm_cases": ["A.Test#name with spaces"]}


class ContinuityTest(unittest.TestCase):
    def test_added_cases_and_existing_fixtures(self):
        after = sample()
        after["jvm_cases"].append("B.Test#new")
        after["shards"][1]["work"][0]["cases"].append("A.Test#new")
        continuous(inventory(sample()), inventory(after))

    def test_duplicate_shard(self):
        p = sample()
        p["shards"][1]["shard"] = 1
        with self.assertRaisesRegex(ValueError, "Shard IDs"):
            inventory(p)

    def test_duplicate_android_method(self):
        p = sample()
        p["shards"][1]["work"][0]["cases"].append("A.Test#test1")
        with self.assertRaisesRegex(ValueError, "Duplicate Android"):
            inventory(p)

    def test_duplicate_jvm(self):
        p = sample()
        p["jvm_cases"] *= 2
        with self.assertRaisesRegex(ValueError, "Duplicate JVM"):
            inventory(p)

    def test_same_count_different_android_method(self):
        p = sample()
        p["shards"][1]["work"][0]["cases"][0] += "new"
        with self.assertRaisesRegex(ValueError, "Missing Android"):
            continuous(inventory(sample()), inventory(p))

    def test_same_count_different_jvm_method(self):
        p = sample()
        p["jvm_cases"][0] += " new"
        with self.assertRaisesRegex(ValueError, "Missing JVM"):
            continuous(inventory(sample()), inventory(p))

    def test_fixture_regression_rejected(self):
        p = sample()
        p["shards"][0]["work"][0]["fixture"] = None
        with self.assertRaisesRegex(ValueError, "Changed existing fixture"):
            continuous(inventory(sample()), inventory(p))

    def test_baseline_change_rejected(self):
        p = sample()
        p["baseline_sha256"] = "b"*64
        with self.assertRaisesRegex(ValueError, "Prior planner baseline changed"):
            inventory(p)
