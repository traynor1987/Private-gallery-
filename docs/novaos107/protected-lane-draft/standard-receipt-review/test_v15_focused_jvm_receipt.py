"""Synthetic fixtures only. Actual readback is a separate exact digest check."""
import unittest
from unittest.mock import Mock,patch
import v15_focused_jvm_receipt as r

class FocusedReceiptTests(unittest.TestCase):
    def setUp(self):
        self.scope={"product_source":r.SOURCE,"product_tree":r.TREE}
        self.run={"id":r.RUN,"workflow_id":r.WORKFLOW,"run_attempt":1,
                  "actor":{"id":16270479},"triggering_actor":{"id":16270479}}
        self.product={"sha":r.SOURCE,"tree":{"sha":r.TREE}}
        self.wrapper={"sha":r.WRAPPER,"tree":{"sha":"a"*40},"parents":[{"sha":r.SOURCE}]}
        self.delta={"status":"ahead","ahead_by":1,"behind_by":0,"total_commits":1,
                    "files":[{"filename":k,"sha":v,"status":"added"} for k,v in r.BLOBS.items()]}
        self.api=Mock()
        self.api.get.side_effect=lambda path:{
            f"git/commits/{r.SOURCE}":self.product,f"git/commits/{r.WRAPPER}":self.wrapper,
            f"compare/{r.SOURCE}...{r.WRAPPER}":self.delta,f"actions/runs/{r.RUN}":self.run}[path]
        self.collector=Mock()
        self.collector.owner_run.return_value=self.run
        self.collector.successful.return_value={"id":r.JOB}
        self.collector.jobs.return_value={"jobs":[]}
        self.artifact={"id":r.ARTIFACT,"size_in_bytes":r.SIZE,"digest":"sha256:"+r.DIGEST}
        self.collector.artifact_for.return_value=self.artifact
        self.collector.authenticate_artifact.return_value=(b"mock",None)
        self.owner=lambda row:row=={"id":16270479}
    def check(self, f=r.authenticate):
        return f(self.api,self.collector,self.owner,self.scope,b"mock inventory")
    def test_origin_and_no_full_claim(self):
        with patch.object(r,"verify_content",return_value={"full_security_prerequisite_satisfied":False}) as verify:
            self.assertFalse(self.check()["full_security_prerequisite_satisfied"])
            verify.assert_called_once_with(b"mock",b"mock inventory")
            self.collector.owner_run.assert_called_once_with(self.api,r.RUN,r.WRAPPER,"a"*40,r.BRANCH,r.WORKFLOW_PATH,completed=True)
            with self.assertRaisesRegex(ValueError,"not full"):
                self.check(r.require_full)
    def test_wrong_scope_and_parent_refused(self):
        self.scope["product_source"]="b"*40
        with self.assertRaises(ValueError):self.check()
        self.scope["product_source"]=r.SOURCE;self.wrapper["parents"].append({"sha":"b"*40})
        with self.assertRaises(ValueError):self.check()
    def test_wrong_workflow_attempt_actor_artifact(self):
        for obj,key,bad in (
          (self.run,"workflow_id",1),(self.run,"run_attempt",2),(self.run,"actor",{}),
          (self.artifact,"id",9),(self.artifact,"digest","sha256:"+"0"*64),
          (self.delta["files"][0],"sha","0"*40)):
            initial=obj[key];obj[key]=bad
            with self.assertRaises(ValueError):self.check()
            obj[key]=initial
    def test_wrong_artifact_and_inventory_refused(self):
        with self.assertRaisesRegex(ValueError,"artifact bytes"):
            r.verify_content(b"mock",b"mock")
        with self.assertRaisesRegex(ValueError,"inventory bytes"):
            r.parse_content(b"mock",b"mock")
        with self.assertRaisesRegex(ValueError,"Duplicate JVM"):
            r.identities({"C":["a","a"]})

if __name__=="__main__":unittest.main()
