from hashlib import sha256
import json
import unittest
from unittest.mock import Mock, patch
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
        self.preview.update(artifact_size=len(self.payload),artifact_sha256=digest(self.payload),app_sha256="e"*64,
          wrapper_source="c"*40,wrapper_tree="d"*40,wrapper_blobs={
            ".github/workflows/fictional.yml":"f"*40,
            ".github/scripts/novaos107_qualified_focused_preview.sh":"a"*40,
            "scripts/prepare_novaos107_rebuilt_private_test_inputs.sh":"e"*40})
        self.run=dict(id=42,workflow_id=42,run_attempt=1,actor={"id":16270479},triggering_actor={"id":16270479})
        self.api=Mock()
        self.product={"sha":self.scope["product_source"],"tree":{"sha":self.scope["product_tree"]}}
        self.wrapper={"sha":self.preview["wrapper_source"],"tree":{"sha":self.preview["wrapper_tree"]},"parents":[{"sha":self.scope["product_source"]}]}
        self.delta={"status":"ahead","ahead_by":1,"behind_by":0,"total_commits":1,"files":[
            {"filename":k,"sha":v,"status":"added"} for k,v in self.preview["wrapper_blobs"].items()]}
        def fetch(path):
            if path==f"git/commits/{self.scope['product_source']}":return self.product
            if path==f"git/commits/{self.preview['wrapper_source']}":return self.wrapper
            if path==f"compare/{self.scope['product_source']}...{self.preview['wrapper_source']}":return self.delta
            if path=="actions/runs/42":return self.run
            raise ValueError("Unexpected fixture endpoint")
        self.api.get.side_effect=fetch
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
        self.collector.owner_run.assert_called_once_with(self.api,42,self.preview["wrapper_source"],
            self.preview["wrapper_tree"],"review/fixture",".github/workflows/fictional.yml",completed=True)
        self.collector.successful.assert_called_once_with([],"fixture",{"execute","upload"})
    def test_wrong_wrapper_parent_tree_and_delta(self):
        for key,value in (("parents",[{"sha":"0"*40}]),("parents",[{"sha":self.scope["product_source"]},{"sha":"a"*40}]),("tree",{"sha":"e"*40})):
            old=self.wrapper[key];self.wrapper[key]=value
            with self.assertRaises(ValueError):self.preview_check()
            self.wrapper[key]=old
        old=self.delta["files"][0]["sha"];self.delta["files"][0]["sha"]="a"*40
        with self.assertRaises(ValueError):self.preview_check()
        self.delta["files"][0]["sha"]=old
        self.delta["files"][0]["status"]="modified"
        with self.assertRaises(ValueError):self.preview_check()
    def test_product_is_not_wrapper(self):
        with self.assertRaises(ValueError):self.preview_check(dict(self.preview,wrapper_source=self.scope["product_source"]))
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

    def test_authentic_partial_wiring_never_complete(self):
        admission=b'{"synthetic_fixture":true}'
        self.scope["model_admission_sha256"]=digest(admission)
        self.preview["model_admission_sha256"]=digest(admission)
        members={"debug-apk-sha256.txt":(
               self.preview["app_sha256"]+"  app/build/outputs/apk/debug/app-debug.apk\n"+
               self.preview["instrumentation_sha256"]+"  app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk\n").encode(),
               "debug-package.json":b"fictional package", "android-inventory.json":b"fictional inventory"}
        self.preview["model_package_receipt_sha256"]=digest(members["debug-package.json"])
        self.preview["android_inventory_sha256"]=digest(members["android-inventory.json"])
        result={"scope":"PARTIAL_QUALIFICATION_CONTENT_ONLY","full_security_prerequisite_satisfied":False}
        runtime={"aar_sha256":self.scope["runtime_aar_sha256"]}
        def call(f):
            raw,scope=self.bind(self.preview,"preview_review_sha256")
            return f(self.api,self.collector,self.owner,raw,scope,
                     reviewed_step_floor=frozenset({"execute","upload"}),
                     admission_raw=admission,engineering_receipt={},runtime_pin=runtime)
        with patch("qualified_preview_metadata.verify_partial",return_value=result) as verify, \
             patch("qualified_preview_metadata.archive",return_value=members):
            self.assertEqual(call(r.authenticate_partial_preview_content),result)
            kwargs=verify.call_args.kwargs
            self.assertEqual(kwargs["wrapper"],self.preview["wrapper_source"])
            self.assertEqual(kwargs["source"],self.preview["product_source"])
            with self.assertRaisesRegex(ValueError,"Full protected prerequisite"):
                call(r.authenticate_complete_preview)
            for field in ("app_sha256","instrumentation_sha256","model_package_receipt_sha256","android_inventory_sha256"):
                old=self.preview[field];self.preview[field]="7"*64
                with self.assertRaises(ValueError):call(r.authenticate_partial_preview_content)
                self.preview[field]=old
            runtime["aar_sha256"]="f"*64
            with self.assertRaises(ValueError):call(r.authenticate_partial_preview_content)
            runtime["aar_sha256"]=self.scope["runtime_aar_sha256"]
            admission=b'{"changed":true}'
            with self.assertRaises(ValueError):call(r.authenticate_partial_preview_content)
    def test_unreviewed_extra_step_is_rejected(self):
        with self.assertRaises(ValueError):
            self.preview_check(dict(self.preview,required_steps=["execute","extra","upload"]))

if __name__ == "__main__": unittest.main()

