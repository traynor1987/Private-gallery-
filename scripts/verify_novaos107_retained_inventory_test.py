import json
import unittest

from verify_novaos107_security_continuity import BASELINE
from verify_novaos107_retained_inventory import (RECORD, retained_inventory, required_current_inventory, verify_candidate,
    PREVIOUS_REVIEW_CASE, CURRENT_REVIEW_CASE)

SOURCE = "f" * 40
TREE = "e" * 40
RUN = 3


class RetainedInventoryTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.raw = RECORD.read_bytes()
        cls.android, cls.jvm, _ = required_current_inventory(cls.raw)

    def candidate(self):
        # Repartition the exact retained identity set; fixtures must travel with cases.
        shards = [{"shard": shard, "work": []} for shard in range(1, 9)]
        for i, (case, fixture) in enumerate(sorted(self.android.items())):
            shards[i % 8]["work"].append({"fixture": fixture, "cases": [case]})
        return {"schema": 1, "source": SOURCE, "tree": TREE, "run_id": RUN,
                "baseline_sha256": BASELINE,
                **{key: "a" * 64 for key in ("app_sha256", "instrumentation_sha256",
                                             "discovery_sha256", "toolchain_sha256")},
                "shards": shards, "jvm_cases": sorted(self.jvm)}

    def verify(self, plan, source=SOURCE, raw=None):
        return verify_candidate(self.raw if raw is None else raw, json.dumps(plan).encode(),
                                source, TREE, RUN)

    def test_historical_and_v22_inventory(self):
        result = self.verify(self.candidate())
        self.assertEqual((result["required_android"], result["required_jvm"]), (1537, 998))
        self.assertEqual(result["scope"], "coverage-continuity-only-not-certification")

    def test_only_reviewed_companion_rename_changes_historical_set(self):
        old, jvm, counts = retained_inventory(self.raw)
        new, new_jvm, new_counts = required_current_inventory(self.raw)
        self.assertEqual(set(old) - set(new), {PREVIOUS_REVIEW_CASE})
        self.assertEqual(set(new) - set(old), {CURRENT_REVIEW_CASE})
        self.assertEqual(old[PREVIOUS_REVIEW_CASE], new[CURRENT_REVIEW_CASE])
        self.assertEqual(jvm, new_jvm)
        self.assertEqual(counts, new_counts)
        self.assertEqual({c: f for c, f in old.items() if c != PREVIOUS_REVIEW_CASE},
                         {c: f for c, f in new.items() if c != CURRENT_REVIEW_CASE})

    def test_obsolete_name_cannot_substitute_for_current_case(self):
        plan = self.candidate()
        work = next(w for s in plan["shards"] for w in s["work"] if CURRENT_REVIEW_CASE in w["cases"])
        work["cases"] = [PREVIOUS_REVIEW_CASE]
        with self.assertRaisesRegex(ValueError, "Missing Android"):
            self.verify(plan)

    def test_renamed_case_fixture_cannot_change(self):
        plan = self.candidate()
        work = next(w for s in plan["shards"] for w in s["work"] if CURRENT_REVIEW_CASE in w["cases"])
        work["fixture"] = "guardian"
        with self.assertRaisesRegex(ValueError, "Changed existing fixture"):
            self.verify(plan)

    def test_additions_allowed(self):
        plan = self.candidate()
        plan["jvm_cases"].append("New.Test#added")
        plan["shards"][0]["work"].append({"fixture": None, "cases": ["New.Test#added"]})
        result = self.verify(plan)
        self.assertEqual((result["candidate_android"], result["candidate_jvm"]), (1538, 999))

    def test_same_count_android_substitution_refused(self):
        plan = self.candidate()
        plan["shards"][0]["work"][0]["cases"][0] = "New.Test#replacement"
        with self.assertRaisesRegex(ValueError, "Missing Android"):
            self.verify(plan)

    def test_same_count_jvm_substitution_refused(self):
        plan = self.candidate()
        plan["jvm_cases"][0] = "New.Test#replacement"
        with self.assertRaisesRegex(ValueError, "Missing JVM"):
            self.verify(plan)

    def test_special_fixture_cannot_be_dropped(self):
        plan = self.candidate()
        work = next(w for s in plan["shards"] for w in s["work"] if w["fixture"] is not None)
        work["fixture"] = None
        with self.assertRaisesRegex(ValueError, "Changed existing fixture"):
            self.verify(plan)

    def test_duplicate_rejected(self):
        plan = self.candidate()
        duplicate = plan["shards"][0]["work"][0]
        plan["shards"][1]["work"].append(duplicate)
        with self.assertRaisesRegex(ValueError, "Duplicate Android"):
            self.verify(plan)

    def test_tampered_record_rejected(self):
        with self.assertRaisesRegex(ValueError, "Untrusted retained inventory"):
            self.verify(self.candidate(), raw=self.raw + b" ")

    def test_wrong_identity_rejected(self):
        with self.assertRaisesRegex(ValueError, "Unexpected final candidate"):
            self.verify(self.candidate(), source="d"*40)
