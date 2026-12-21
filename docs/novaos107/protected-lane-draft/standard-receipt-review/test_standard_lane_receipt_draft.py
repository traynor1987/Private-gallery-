from hashlib import sha256
import json
import unittest
from unittest.mock import Mock
import standard_lane_receipt_draft as r

def digest(b): return sha256(b).hexdigest()
def encoded(o): return json.dumps(o, sort_keys=True).encode()
class ReceiptTests(unittest.TestCase):
    def setUp(self):
        self.scope={k:("a"*64 if k.endswith("_sha256") else "b"*40) for k in r.SCOPE_BINDINGS}
        self.base=dict(schema=1,build=107,**self.scope)
        self.evidence={k:k.encode() for k in r.BOUNDARIES}
        self.boundary=dict(self.base,domains={k:{"decision":"PASS","evidence_sha256":digest(v)}
                                              for k,v in self.evidence.items()})
        self.payload=b"synthetic preview bytes only"
        self.preview=dict(self.base,attempt=1,**{k:"d"*64 for k in r.PREVIEW_DIGESTS},
                          **{k:42 for k in r.PREVIEW_IDS},
                          branch="review/fixture",workflow_path=".github/workflows/fictional.yml",
                          job_name="fixture",artifact_name="fixture",upload_step="upload",
                          required_steps=["execute","upload"])
        self.preview.update(artifact_size=len(self.payload),artifact_sha256=digest(self.payload),app_sha256="e"*64)
        self.run=dict(id=42,workflow_id=42,run_attempt=1,actor={"id":16270479},triggering_actor={"id":16270479})
        self.api=Mock(); self.api.get.return_value=self.run
        self.collector=Mock()
        self.collector.owner_run.return_value=self.run
        self.collector.jobs.return_value={"jobs":[]}
        self.collector.successful.return_value={"id":42}
        self.collector.artifact_for.return_value={"id":42,"size_in_bytes":len(self.payload),
                                                   "digest":"sha256:"+digest(self.payload)}
        self.collector.authenticate_artifact.return_value=(self.payload,None)
        self.owner=lambda x: type(x) is dict and x.get("id")==16270479
    def bind(self,record,field):
        raw=encoded(record); return raw,dict(self.scope,**{field:digest(raw)})
    def preview_check(self, record=None, floor=frozenset({"execute","upload"})):
        raw,scope=self.bind(self.preview if record is None else record,"preview_review_sha256")
        return r.authenticate_preview_origin_only(self.api,self.collector,self.owner,raw,scope,reviewed_step_floor=floor)
    def test_boundary_exact_link_only(self):
        raw,scope=self.bind(self.boundary,"boundary_review_sha256")
        self.assertIsNone(r.link_boundary_only(raw,scope,self.evidence))
        for key in r.BOUNDARIES:
            with self.assertRaises(ValueError): r.link_boundary_only(raw,scope,{**self.evidence,key:b"wrong"})
        with self.assertRaises(ValueError): r.link_boundary_only(raw,scope,{})
    def test_wrong_pin_or_scope_refused(self):
        raw,scope=self.bind(self.boundary,"boundary_review_sha256")
        with self.assertRaises(ValueError): r.link_boundary_only(raw,dict(scope,product_source="e"*40),self.evidence)
        with self.assertRaises(ValueError): r.link_boundary_only(raw+b" ",scope,self.evidence)
        malformed=raw[:-1]+b', "build":107}'
        with self.assertRaises(ValueError): r.link_boundary_only(malformed,dict(scope,boundary_review_sha256=digest(malformed)),self.evidence)
    def test_no_missing_domain_or_nonpass(self):
        for key in r.BOUNDARIES:
            domains=dict(self.boundary["domains"]); del domains[key]
            raw,scope=self.bind(dict(self.boundary,domains=domains),"boundary_review_sha256")
            with self.assertRaises(ValueError):r.link_boundary_only(raw,scope,self.evidence)
        domains=dict(self.boundary["domains"]); domains[r.BOUNDARIES[0]]={"decision":"PENDING","evidence_sha256":"e"*64}
        raw,scope=self.bind(dict(self.boundary,domains=domains),"boundary_review_sha256")
        with self.assertRaises(ValueError):r.link_boundary_only(raw,scope,self.evidence)
    def test_exact_origin_bytes_only(self):
        self.assertEqual(self.payload,self.preview_check())
        self.collector.owner_run.assert_called_once_with(self.api,42,self.scope["product_source"],
            self.scope["product_tree"],"review/fixture",".github/workflows/fictional.yml",completed=True)
        self.collector.successful.assert_called_once_with([],"fixture",{"execute","upload"})
    def test_wrong_owner_attempt_workflow(self):
        for key,bad in (("actor",{}),("triggering_actor",{"id":2}),("run_attempt",2),("workflow_id",3)):
            original=self.run[key];self.run[key]=bad
            with self.assertRaises(ValueError):self.preview_check()
            self.run[key]=original
    def test_wrong_artifact_step_and_payload(self):
        with self.assertRaises(ValueError):self.preview_check(floor=frozenset({"unproven","upload"}))
        with self.assertRaises(ValueError):self.preview_check(dict(self.preview,artifact_id=43))
        self.collector.authenticate_artifact.return_value=(b"wrong",None)
        with self.assertRaises(ValueError):self.preview_check()
    def test_same_package_and_malformed_review(self):
        for key,value in (("app_sha256",self.preview["instrumentation_sha256"]),("run_id",True),
                           ("attempt",2),("workflow_path","../unsafe.yml"),("required_steps",["upload"]),
                           ("model_package_receipt_sha256","0"*64)):
            with self.assertRaises(ValueError):self.preview_check(dict(self.preview,**{key:value}))

if __name__ == "__main__": unittest.main()
