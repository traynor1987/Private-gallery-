"""Synthetic host-only negative tests; no artifact or approval is fabricated."""
from hashlib import sha256,sha1
import io,json,unittest
from zipfile import ZipFile
from unittest.mock import Mock
import novaos107_release_sidecar as s

def j(x):return json.dumps(x,sort_keys=True).encode()
def zip_bytes(members):
    b=io.BytesIO()
    with ZipFile(b,"w") as z:
        for n,v in members.items():z.writestr(n,v)
    return b.getvalue()

class SidecarTests(unittest.TestCase):
    def setUp(self):
        self.scope={"product_source":"1"*40,"product_tree":"2"*40}
        self.expected=b"<manifest/>"
        self.preview={"manifest-input-receipt.json":b"input","candidate-merge-receipt.json":b"merge",
            "candidate-merged-manifest.xml":b"xml","producer-reuse.json":b"producer"}
        self.pp={"run_id":123,"artifact_sha256":"a"*64,"release_preview_sha256":s.digest(b"package")}
        self.members={"unsigned-package-receipt.json":b"package","unsigned-producer-reuse.json":b"producer",
            "unsigned-preflight-auth.json":j({"status":"independently-reviewed-preflight-bytes-authenticated",
            "run":123,"artifact_sha256":"a"*64,"members":{k:s.digest(v) for k,v in self.preview.items() if k!="producer-reuse.json"}}),
            "nova107-package-sdk.json":b'{"sdk":37}'}
        self.raw=zip_bytes(self.members)
        blobs={p:"5"*40 for p in s.PATHS}
        blobs[s.D+"expected-decoded-manifest.xml"]=sha1(b"blob "+str(len(self.expected)).encode()+b"\0"+self.expected).hexdigest()
        self.p={"schema":1,"product_source":"1"*40,"product_tree":"2"*40,"wrapper_source":"3"*40,
            "wrapper_tree":"4"*40,"wrapper_blobs":blobs,"run_id":11,"workflow_id":12,"job_id":13,
            "artifact_id":14,"artifact_size":len(self.raw),"artifact_sha256":s.digest(self.raw),"attempt":1,
            "member_sha256":{n:s.digest(v) for n,v in self.members.items()}}
        self.run={"id":11,"workflow_id":12,"run_attempt":1,"actor":"owner","triggering_actor":"owner"}
        self.host={"git/commits/"+"1"*40:{"sha":"1"*40,"tree":{"sha":"2"*40}},
            "git/commits/"+"3"*40:{"sha":"3"*40,"tree":{"sha":"4"*40},"parents":[{"sha":"1"*40}]},
            "compare/"+"1"*40+"..."+"3"*40:{"status":"ahead","ahead_by":1,"behind_by":0,"total_commits":1,
                "files":[{"filename":n,"sha":v,"status":"added"} for n,v in blobs.items()]},
            "actions/runs/11":self.run}
        self.api=Mock();self.api.get.side_effect=lambda k:self.host[k]
        self.c=Mock();self.c.owner_run.return_value=self.run
        self.c.jobs.return_value={"jobs":[]};self.c.successful.return_value={"id":13}
        self.c.artifact_for.return_value={"id":14,"size_in_bytes":len(self.raw),"digest":"sha256:"+s.digest(self.raw)}
        self.c.authenticate_artifact.return_value=(self.raw,None)
    def auth(self):
        raw=j(self.p)
        return s.authenticate(self.api,self.c,lambda x:x=="owner",raw,self.scope,s.digest(raw))
    def test_exact_origin_and_member_digest(self):
        self.assertEqual(self.auth(),(self.p,self.members))
        self.c.owner_run.assert_called_once_with(self.api,11,"3"*40,"4"*40,s.BRANCH,s.WORKFLOW,completed=True)
        self.c.successful.assert_called_once_with([],s.JOB,s.STEPS)
    def test_wrong_parent_refused_before_run(self):
        self.host["git/commits/"+"3"*40]["parents"]=[{"sha":"8"*40}]
        with self.assertRaises(ValueError):self.auth()
        self.c.owner_run.assert_not_called()
    def test_wrong_original_attempt_or_artifact_refused(self):
        self.run["run_attempt"]=2
        with self.assertRaises(ValueError):self.auth()
        self.run["run_attempt"]=1
        self.c.artifact_for.return_value["digest"]="sha256:"+"b"*64
        with self.assertRaises(ValueError):self.auth()
    def test_duplicate_or_extra_archive_refused(self):
        m=dict(self.members);m["extra"]=b"x";b=zip_bytes(m)
        p=dict(self.p,artifact_size=len(b),artifact_sha256=s.digest(b))
        with self.assertRaises(ValueError):s.archive(b,p)
    def test_mutated_member_or_pin_rejected(self):
        p=dict(self.p,member_sha256=dict(self.p["member_sha256"]))
        p["member_sha256"]["unsigned-package-receipt.json"]="f"*64
        with self.assertRaises(ValueError):s.archive(self.raw,p)
        with self.assertRaises(ValueError):s.parse_pin(j(self.p),self.scope,"f"*64)
    def test_link_checks_no_full_admission(self):
        v=Mock(return_value={"signed":False})
        result=s.verify_links(self.p,self.members,self.pp,self.preview,self.expected,self.scope,v)
        self.assertEqual(result["scope"],"AUTHENTICATED_UNSIGNED_PACKAGE_ONLY")
        self.assertNotIn("full_security_prerequisite_satisfied",result)
        for name,value in (("unsigned-preflight-auth.json",b"{}"),("unsigned-producer-reuse.json",b"other"),("unsigned-package-receipt.json",b"other")):
            bad=dict(self.members);bad[name]=value
            with self.assertRaises(ValueError):s.verify_links(self.p,bad,self.pp,self.preview,self.expected,self.scope,v)
        with self.assertRaises(ValueError):s.verify_links(self.p,self.members,self.pp,self.preview,b"changed",self.scope,v)

if __name__=="__main__":unittest.main()
