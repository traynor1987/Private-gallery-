import unittest,json
from hashlib import sha256
from copy import deepcopy
from hosted_recovery_admission import pin_check,verify_artifact_review,RUN,SOURCE,TREE,WORKFLOW_ID,JOB_ID
class TestHostedRecovery(unittest.TestCase):
    def setUp(self):
        self.pin={"status":"INDEPENDENTLY_REVIEWED_RECOVERY_EVIDENCE","run":RUN,"source":SOURCE,"tree":TREE,
                  "workflow":WORKFLOW_ID,"job":JOB_ID,"review_sha256":"a"*64,
                  "shared":{"artifact_id":1,"size":100,"sha256":"b"*64},
                  "shard":{"artifact_id":2,"size":200,"sha256":"c"*64}}
    def test_shape_only(self):pin_check(self.pin)
    def test_other_execution_rejected(self):
        for k in ("run","workflow","job","source","tree","status","review_sha256"):
            p=deepcopy(self.pin);p[k]=None
            with self.subTest(k=k),self.assertRaises(ValueError):pin_check(p)
    def test_repeated_artifact_rejected(self):
        p=deepcopy(self.pin);p["shared"]=p["shard"]
        with self.assertRaises(ValueError):pin_check(p)
    def test_review_binds_both_artifacts(self):
        p=self.pin
        review={"schema":1,"kind":"BUILD114_RECOVERY_ARTIFACT_REVIEW","verdict":"PASS","performed_read_only":True,
                "findings":["Synthetic contract test only"],"blocking_findings":[],
                "execution":{k:p[k] for k in ("run","source","tree","workflow","job","shared","shard")}}
        raw=json.dumps(review).encode();p["review_sha256"]=sha256(raw).hexdigest()
        verify_artifact_review(p,raw)
        wrong=deepcopy(review);wrong["execution"]["shard"]["artifact_id"]=99
        bad=json.dumps(wrong).encode()
        with self.assertRaises(ValueError):verify_artifact_review(p,bad)
        p["review_sha256"]=sha256(bad).hexdigest()
        with self.assertRaises(ValueError):verify_artifact_review(p,bad)
    def test_no_live_pins(self):
        with self.assertRaises(ValueError):pin_check({"status":"PENDING"})
if __name__=="__main__":unittest.main()
