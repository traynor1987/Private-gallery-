"""Regression for V17 producer upload witnesses sharing an API timestamp second."""
from copy import deepcopy
import unittest
from novaos_build100_evidence import ArtifactPin, verify_upload_log
from qualification_producer_receipt import (producer_upload_log, ProducerCollector,
    META, META_UPLOAD, BIN_UPLOAD, RUN)

BIN="novaos107-approved-qualification-inputs-attempt-1"
ACTION="##[group]Run actions/upload-artifact@ea165f8d65b6e75b540449e92b4886f43607fa02"
CLEANUP="##[group]Run bash .github/scripts/novaos107_qualification_producer.sh cleanup"
JOB=156980411552
PINS={BIN:(ArtifactPin(RUN,1,JOB,17474357042,"a"*64),BIN_UPLOAD,78643475),
      META:(ArtifactPin(RUN,1,JOB,17473934747,"b"*64),META_UPLOAD,6219)}
def stamp(s):return "2026-12-21T19:54:"+s+"Z"
def step(name,number,start,end):
    return dict(name=name,number=number,status="completed",conclusion="success",
                started_at=stamp(start),completed_at=stamp(end))
def job():
    return dict(id=JOB,run_id=RUN,run_attempt=1,started_at=stamp("20"),completed_at=stamp("26"),
                steps=[step(BIN_UPLOAD,8,"21","24"),step("Dispose of runner-local source and transport copies",9,"24","24"),
                       step(META_UPLOAD,10,"24","25")])
def group(name,start,end):
    p,_,size=PINS[name]
    return [(start+".1000000",ACTION),(start+".1000001","with:"),
            (start+".1000002","  name: "+name),(start+".1000003","##[endgroup]"),
            (end+".0100000",f"SHA256 digest of uploaded artifact zip is {p.sha256}"),
            (end+".0200000",f"Artifact {name} has been successfully uploaded! Final size is {size} bytes. Artifact ID is {p.artifact}"),
            (end+".0300000",f"Artifact download URL: https://github.com/traynor1987/Private-gallery-/actions/runs/{RUN}/artifacts/{p.artifact}")]
def fixture():
    first=group(BIN,"21","24")
    mid=[("24.0400000",CLEANUP),("24.0500000","##[endgroup]")]
    second=group(META,"24","25")
    return "".join(stamp(s)+" "+m+"\n" for s,m in first+mid+second+[("25.0400000","Post job cleanup.")])
def scoped(log,name=META,j=None):
    pin,upload,size=PINS[name]
    result=producer_upload_log(j or job(),log,name,upload,pin,size)
    verify_upload_log(j or job(),result,upload,name,pin,size)
    return result
class ProducerWitnessTests(unittest.TestCase):
    def test_actual_failure_shape(self):
        log=fixture()
        p,u,size=PINS[META]
        with self.assertRaises(ValueError):verify_upload_log(job(),log,u,META,p,size)
        self.assertNotIn(str(PINS[BIN][0].artifact),scoped(log))
        scoped(log,BIN)
    def test_bad_witnesses(self):
        log=fixture();p=PINS[META][0]
        lines=log.splitlines(keepends=True)
        tokens=[f"SHA256 digest of uploaded artifact zip is {p.sha256}",f"Artifact {META} has been successfully uploaded!",
                f"/artifacts/{p.artifact}"]
        for token in tokens:
            row=next(x for x in lines if token in x)
            with self.subTest(token=token,case="missing"),self.assertRaises(ValueError):scoped(log.replace(row,""))
            with self.subTest(token=token,case="duplicate"),self.assertRaises(ValueError):scoped(log.replace(row,row+row))
        for good,bad in [(p.sha256,"c"*64),(f"Artifact ID is {p.artifact}",f"Artifact ID is {p.artifact+1}"),
                         (f"/artifacts/{p.artifact}",f"/artifacts/{p.artifact+1}"),("Final size is 6219","Final size is 6220")]:
            with self.subTest(good=good),self.assertRaises(ValueError):scoped(log.replace(good,bad))
    def test_wrong_group_and_boundary(self):
        log=fixture()
        variants=[log.replace("  name: "+META,"  name: other"),log.replace(CLEANUP,"##[group]Run unrelated"),
                  log.replace("Post job cleanup.","##[group]Run something else"),
                  log.replace("25.0300000Z","26.0300000Z")]
        for i,v in enumerate(variants):
            with self.subTest(i=i),self.assertRaises(ValueError):scoped(v,BIN if i==1 else META)
        j=job();j["steps"][2]["number"]=11
        with self.assertRaises(ValueError):scoped(log,j=j)
    def test_scope_is_exact_job(self):
        j=job();j["id"]+=1
        with self.assertRaises(ValueError):scoped(fixture(),j=j)
    def test_adapter_uses_existing_verifier_and_zip_bytes(self):
        class Collector:
            def authenticate_artifact(self,api,run,j,observed,name,upload):
                p,u,size=PINS[name]
                verify_upload_log(j,api.download(f"actions/jobs/{JOB}/logs",limit=64<<20).decode(),upload,name,p,size)
                return api.download(f"actions/artifacts/{p.artifact}/zip",limit=100),p
        class API:
            def download(self,endpoint,*,limit):
                return fixture().encode() if endpoint.endswith("/logs") else b"original artifact bytes"
        for name,(p,u,size) in PINS.items():
            raw,actual=ProducerCollector(Collector()).authenticate_artifact(API(),{"id":RUN,"run_attempt":1},job(),
                 dict(name=name,id=p.artifact,digest="sha256:"+p.sha256,size_in_bytes=size),name,u)
            self.assertEqual(raw,b"original artifact bytes");self.assertEqual(actual,p)
if __name__=="__main__":unittest.main()
