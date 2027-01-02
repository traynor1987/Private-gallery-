import json
from pathlib import Path
import sys
import tempfile
import unittest
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import novaos115_compiled_partition_preflight as p

class CompiledPreflightTests(unittest.TestCase):
    source,tree="a"*40,"b"*40
    old_a={"pkg.A#old"};old_j={"pkg.J#old"}
    new_a={"pkg.A#new"};new_j={"pkg.J#new"}
    def review(self):
        return {"scope":"SOURCE_REVIEW_PREPARATION_ONLY","source":self.source,
                "tree":self.tree,"new_android_ordinary":sorted(self.new_a),
                "new_jvm":sorted(self.new_j),"unresolved_fixture_cases":[]}
    def classify(self, review=None, old=True):
        return p.classify(self.old_a,self.old_j,(self.old_a if old else set())|self.new_a,
                          self.old_j|self.new_j,review or self.review(),self.source,self.tree)
    def test_preserves_exact_additions(self):
        e=self.classify()
        self.assertEqual(e["expected_android"],2);self.assertEqual(e["expected_jvm"],2)
        self.assertEqual(e["new_android"],sorted(self.new_a))
    def test_missing_prior_fails(self):
        with self.assertRaises(ValueError):self.classify(old=False)
    def test_stale_review_fails(self):
        r=self.review();r["source"]="c"*40
        with self.assertRaises(ValueError):self.classify(r)
    def test_unreviewed_and_fixture_changes_fail(self):
        for r in (dict(self.review(),new_android_ordinary=[]),
                  dict(self.review(),unresolved_fixture_cases=["pkg.A#new"])):
            with self.subTest(r=r),self.assertRaises(ValueError):self.classify(r)
    def test_duplicate_json_key_and_case_rejected(self):
        with self.assertRaises(ValueError):json.loads('{"a":1,"a":2}',object_pairs_hook=p.unique)
        with self.assertRaises(ValueError):p.identities(["pkg.A#old","pkg.A#old"])
    def test_full_jvm_xml_rejects_skips_failures_and_duplicates(self):
        with tempfile.TemporaryDirectory() as d:
            folder=Path(d);one=folder/"TEST-1.xml"
            one.write_text('<testsuite tests="1"><testcase classname="pkg.J" name="old"/></testsuite>')
            self.assertEqual(p.jvm_cases(folder),self.old_j)
            two=folder/"TEST-2.xml";two.write_text(one.read_text())
            with self.assertRaises(ValueError):p.jvm_cases(folder)
            two.unlink()
            for tag in ("failure","error","skipped"):
                one.write_text(f'<testsuite tests="1"><testcase classname="pkg.J" name="old"><{tag}/></testcase></testsuite>')
                with self.subTest(tag=tag),self.assertRaises(ValueError):p.jvm_cases(folder)
    def test_preview_discovery_refused_for_normal_partition(self):
        with tempfile.TemporaryDirectory() as d:
            f=Path(d)/"android.json"
            f.write_text(json.dumps({"scope":"DISCOVERY_ONLY_NOT_TEST_PASS_OR_CERTIFICATION","pass":True,"historical_count":1743,"historical_missing":[],"draft_additions_missing":[],"cases":[],"count":0}))
            with self.assertRaises(ValueError):p.android_cases(f)
    def test_provenance_must_bind_source_tree_and_first_attempt(self):
        with tempfile.TemporaryDirectory() as d:
            f=Path(d)/"provenance"
            good=f"product={self.source}\nproduct_tree={self.tree}\nworkflow_commit={self.source}\nrun=1\nattempt=1\n"
            f.write_text(good);self.assertEqual(p.parse_provenance(f,self.source,self.tree)["run"],"1")
            for bad in (good.replace("attempt=1","attempt=2"),good.replace(self.tree,"c"*40),good+"run=2\n"):
                f.write_text(bad)
                with self.assertRaises(ValueError):p.parse_provenance(f,self.source,self.tree)

if __name__=="__main__":unittest.main()
