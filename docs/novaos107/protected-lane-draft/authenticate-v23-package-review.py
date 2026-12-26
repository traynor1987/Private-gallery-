#!/usr/bin/env python3
"""Authenticate both independently reviewed exact V23 manifest witnesses."""
import io,json,os,stat,sys,importlib.util
from hashlib import sha256
from pathlib import Path
from zipfile import ZipFile
from collect_novaos_whats_up_pr_first import GitHub
import collect_novaos_security_shards as c
from novaos_release_dispatch import owner
here=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location("m",here/"manifest-evidence.py")
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
def need(ok, why):
    if not ok: raise ValueError(why)
def digest(raw): return sha256(raw).hexdigest()
def parse(raw): return json.loads(raw,object_pairs_hook=m.unique)
def authenticate(api, pin):
    wrapper=api.get(f"git/commits/{pin['wrapper']}")
    need(wrapper.get("sha")==pin["wrapper"] and wrapper.get("tree",{}).get("sha")==pin["tree"] and [x.get("sha") for x in wrapper.get("parents",[])]==[m.PRODUCT],"Wrong witness parent/tree")
    run=c.owner_run(api,pin["run"],pin["wrapper"],pin["tree"],pin["branch"],".github/workflows/novaos107-v23-manifest-authentication.yml",completed=True)
    need(run["workflow_id"]==pin["workflow_id"] and run["run_attempt"]==1 and all(owner(run.get(k)) for k in ("actor","triggering_actor")),"Wrong exact owner run")
    upload="Retain exact bounded manifest text evidence"
    steps={"Admit exact owner push and temporary qualification scope","Prepare pinned Android 17 toolchain","Retrieve exact independently reviewed admitted producer artifact",pin["stage"],"Dispose of runner-local admitted binaries",upload}
    job=c.successful(c.jobs(api,run,1)["jobs"],pin["job_name"],steps)
    need(job["id"]==pin["job"],"Wrong witness job")
    a=c.artifact_for(c.pages(api,f"actions/runs/{pin['run']}/artifacts","artifacts"),pin["artifact_name"])
    need(a["id"]==pin["artifact_id"] and a["size_in_bytes"]==pin["size"] and a["digest"]=="sha256:"+pin["sha"],"Wrong witness artifact identity")
    raw,_=c.authenticate_artifact(api,run,job,a,pin["artifact_name"],upload)
    need(len(raw)==pin["size"] and digest(raw)==pin["sha"],"Witness ZIP bytes differ")
    with ZipFile(io.BytesIO(raw)) as z:
        rows=z.infolist()
        need(len(rows)==len(pin["members"]) and set(x.filename for x in rows)==set(pin["members"]) and sum(x.file_size for x in rows)<=5_000_000,"Wrong witness member inventory")
        need(all(not x.is_dir() and not stat.S_ISLNK(x.external_attr>>16) for x in rows),"Unsafe witness member")
        members={x.filename:z.read(x) for x in rows}
    need({n:digest(v) for n,v in members.items()}==pin["members"],"Witness member digest mismatch")
    need(api.get(f"actions/runs/{pin['run']}")==run,"Witness run changed during verification")
    return members
def main():
    pin=parse(m.read(here/"v23-package-review-pin.json"))
    need(pin["status"]=="INDEPENDENTLY_REVIEWED_EXACT_V23_DECODED_MANIFEST" and pin["product"]==m.PRODUCT and pin["reviewed_resource_candidate"]==m.CANDIDATE,"Wrong independent review scope")
    api=GitHub(os.environ.pop("GH_TOKEN",""))
    product=api.get(f"git/commits/{m.PRODUCT}")
    need(product.get("tree",{}).get("sha")==pin["product_tree"],"Wrong product tree")
    raw=authenticate(api,pin["raw"]);dec=authenticate(api,pin["decoded"])
    m.validate({n:raw[n] for n in m.NAMES})
    need(raw["producer-reuse.json"]==dec["producer-reuse.json"],"Different admitted inputs")
    producer=parse(dec["producer-reuse.json"])
    producer_pin=parse(m.read(Path("scripts/qualification-producer-pin.json")))
    need(producer_pin["status"]=="INDEPENDENTLY_REVIEWED_EXACT_PRODUCER" and producer["bundle_sha256"]==producer_pin["bundle_sha256"] and producer["artifact_id"]==producer_pin["bundle_artifact_id"] and producer["artifact_sha256"]==producer_pin["bundle_artifact_sha256"],"Wrong admitted producer")
    need(m.read(here/"resource-link-mapping.json")==dec["resource-link-mapping.json"],"Independent resource mapping differs")
    mapping=parse(dec["resource-link-mapping.json"])
    need(mapping["status"]=="decoded-resource-link-review-required-not-packaged" and mapping["apk_generated"] is False and mapping["product"]==m.PRODUCT and mapping["candidate"]==m.CANDIDATE and mapping["raw_manifest_sha256"]==digest(raw["candidate-merged-manifest.xml"]) and mapping["decoded_manifest_sha256"]==digest(dec["decoded-resource-manifest.xml"]) and len(mapping["resources"])==11,"Wrong resource witness binding")
    need(m.read(here/"expected-decoded-manifest.xml")==dec["decoded-resource-manifest.xml"],"Independent decoded contract differs")
    print(json.dumps({"status":"independently-reviewed-preflight-bytes-authenticated","raw_run":pin["raw"]["run"],"decoded_run":pin["decoded"]["run"],"raw_artifact_sha256":pin["raw"]["sha"],"decoded_artifact_sha256":pin["decoded"]["sha"],"decoded_manifest_sha256":mapping["decoded_manifest_sha256"],"members":pin["raw"]["members"],"decoded_members":pin["decoded"]["members"]},sort_keys=True))
if __name__=="__main__": main()
