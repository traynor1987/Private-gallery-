"""Synthetic joined receipt facts; does not authenticate real GitHub or certification."""
import json
import unittest
from novaos107_domain_semantics import SUPPORTED,PENDING,verify_all_reviewed
from novaos107_standard_receipt import BOUNDARIES

class CompletePreconditionsTest(unittest.TestCase):
    def setUp(self):
        self.five={k:{"scope":"fixture:"+k} for k in SUPPORTED}
        self.four={k:{"scope":"fixture:"+k,"standard_lane_dynamic_tests_required":True,
                      "full_domain_runtime_accepted":False} for k in PENDING}
        self.evidence={k:json.dumps(v).encode() for k,v in {**self.five,**self.four}.items()}
    def test_nine_bounded_domains_no_full_certification(self):
        result=verify_all_reviewed(self.five,self.four,self.evidence)
        self.assertEqual(result["verified_domains"],sorted(BOUNDARIES))
        self.assertEqual(result["pending_domains"],[])
        self.assertIs(result["standard_lane_dynamic_tests_required"],True)
        self.assertIs(result["full_security_prerequisite_satisfied"],False)
    def test_missing_domain_and_overlap_rejected(self):
        key=next(iter(self.four));self.four.pop(key)
        with self.assertRaises(ValueError):verify_all_reviewed(self.five,self.four,self.evidence)
    def test_changed_review_and_fake_acceptance_rejected(self):
        key=next(iter(self.four))
        old=self.evidence[key];self.evidence[key]=b'{}'
        with self.assertRaises(ValueError):verify_all_reviewed(self.five,self.four,self.evidence)
        self.evidence[key]=old;self.four[key]["full_domain_runtime_accepted"]=True
        self.evidence[key]=json.dumps(self.four[key]).encode()
        with self.assertRaises(ValueError):verify_all_reviewed(self.five,self.four,self.evidence)

if __name__=="__main__": unittest.main()
