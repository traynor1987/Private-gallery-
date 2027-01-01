"""Small synthetic fixtures: never model/production data."""
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile
import io
import unittest
from unittest.mock import Mock, patch
import qualification_input_bundle as q

class BundleTests(unittest.TestCase):
    def setUp(self):
        self.tmp=TemporaryDirectory();self.addCleanup(self.tmp.cleanup);self.root=Path(self.tmp.name)
        self.assets=self.root/"assets";(self.assets/"photointelligence/licenses").mkdir(parents=True)
        self.aar=self.root/"runtime.aar";self.natives={}
        with ZipFile(self.aar,"w") as z:
            for abi in ("arm64-v8a","x86_64"):
                for lib in ("libonnxruntime.so","libonnxruntime4j_jni.so"):
                    n=abi+"/"+lib;data=n.encode();z.writestr("jni/"+n,data);self.natives[n]=q.sha(data)
        self.pins={}
        for rel in ("photointelligence/model.onnx","photointelligence/licenses/source-offer.txt"):
            data=rel.encode();(self.assets/rel).write_bytes(data);self.pins["assets/"+rel]=(len(data),len(data),q.sha(data))
        d=self.aar.read_bytes();self.pins["onnxruntime.aar"]=(len(d),len(d),q.sha(d))
    def bundle(self,path="one.zip"):
        out=self.root/path
        receipt=q.pack(self.assets,self.aar,out,self.pins,self.natives)
        self.assertEqual(receipt["entries"],3)
        return out.read_bytes()
    def outer(self,inner,name=q.BUNDLE_NAME,extra=False):
        f=io.BytesIO()
        with ZipFile(f,"w") as z:
            z.writestr(name,inner)
            if extra:z.writestr("unapproved.apk",b"fixture")
        return f.getvalue()
    def test_deterministic_roundtrip(self):
        raw=self.bundle();self.assertEqual(raw,self.bundle("two.zip"))
        outer=self.outer(raw)
        self.assertEqual(raw,q.unwrap_authenticated_artifact(outer,q.sha(outer),q.sha(raw),self.pins,self.natives))
        out=self.root/"restored"
        q.unpack(raw,out,self.pins,self.natives,q.sha(raw))
        self.assertEqual((out/"onnxruntime.aar").read_bytes(),self.aar.read_bytes())
        self.assertEqual((out/"assets/photointelligence/licenses/source-offer.txt").read_bytes(),
                         (self.assets/"photointelligence/licenses/source-offer.txt").read_bytes())
        with self.assertRaises(ValueError):q.unpack(raw,out,self.pins,self.natives,q.sha(raw))
    def test_extra_local_tamper_symlink_missing_notice(self):
        extra=self.assets/"unapproved.apk";extra.write_bytes(b"fixture")
        with self.assertRaises(ValueError):self.bundle()
        extra.unlink()
        model=self.assets/"photointelligence/model.onnx";data=model.read_bytes();model.write_bytes(b"tampered")
        with self.assertRaises(ValueError):self.bundle()
        model.unlink();model.symlink_to(self.aar)
        with self.assertRaises(ValueError):self.bundle()
        model.unlink();model.write_bytes(data)
        (self.assets/"photointelligence/licenses/source-offer.txt").unlink()
        with self.assertRaises(ValueError):self.bundle()
    def test_outer_and_inner_wrong_or_extra(self):
        raw=self.bundle();outer=self.outer(raw)
        for a,b in (("0"*64,q.sha(raw)),(q.sha(outer),"0"*64)):
            with self.assertRaises(ValueError):q.unwrap_authenticated_artifact(outer,a,b,self.pins,self.natives)
        for wrong in (self.outer(raw,extra=True),self.outer(raw,"../approved-inputs.zip")):
            with self.assertRaises(ValueError):q.unwrap_authenticated_artifact(wrong,q.sha(wrong),q.sha(raw),self.pins,self.natives)
        with self.assertRaises(ValueError):q.unpack(raw,self.root/"out",self.pins,self.natives,"0"*64)
        self.assertFalse((self.root/"out").exists())
    def test_native_mismatch(self):
        n=dict(self.natives);n.pop(next(iter(n)))
        with self.assertRaises(ValueError):q.pack(self.assets,self.aar,self.root/"bad.zip",self.pins,n)
    def test_duplicate_inner_and_file_parent(self):
        raw=self.bundle()
        for extra in ("onnxruntime.aar","assets/photointelligence"):
            f=io.BytesIO()
            with ZipFile(io.BytesIO(raw)) as orig,ZipFile(f,"w") as out:
                for name in orig.namelist():out.writestr(name,orig.read(name))
                out.writestr(extra,b"fixture")
            with self.assertRaises(ValueError):q.verified_members(f.getvalue(),self.pins,self.natives)
    def test_origin_required(self):
        raw=self.bundle();outer=self.outer(raw)
        p={"run_id":10,"wrapper_source":"a"*40,"wrapper_tree":"b"*40,"branch":"fixture",
           "workflow_path":"fixture.yml","workflow_id":11,"artifact_id":12,"job_id":13,
           "job_name":"fixture","upload_step":"metadata","required_steps":["metadata","Retain exact admitted qualification inputs"]}
        b={"name":"novaos107-approved-qualification-inputs-attempt-1","id":14,"size_in_bytes":len(outer),
           "artifact_sha256":q.sha(outer),"bundle_sha256":q.sha(raw),"upload_step":"Retain exact admitted qualification inputs"}
        c=Mock();api=Mock();run={"id":10,"workflow_id":11,"run_attempt":1,"actor":{"id":1},"triggering_actor":{"id":1}}
        c.owner_run.return_value=run;api.get.return_value=run;c.jobs.return_value={"jobs":[]}
        c.successful.return_value={"id":13};c.artifact_for.return_value={"id":14,"size_in_bytes":len(outer),"digest":"sha256:"+q.sha(outer)}
        c.authenticate_artifact.return_value=(outer,None)
        def check():return q.authenticate_bundle_origin(api,c,lambda x:x=={"id":1},preview_pin=p,
                     reviewed_bundle_pin=b,pins=self.pins,natives=self.natives)
        self.assertEqual(check(),raw)
        for obj,k,v in ((b,"id",12),(run,"run_attempt",2),(run,"actor",{}),(p,"job_id",99),
                        (p,"required_steps",["metadata"])):
            old=obj[k];obj[k]=v
            with self.assertRaises(ValueError):check()
            obj[k]=old

if __name__=="__main__":unittest.main()
