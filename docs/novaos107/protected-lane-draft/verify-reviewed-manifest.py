#!/usr/bin/env python3
"""Re-authenticate the independently reviewed exact preflight artifact, not its log hash."""
from hashlib import sha256
import io
import json
import os
from pathlib import Path
import stat
import sys
from zipfile import ZipFile

# Local exact review-only schema validator (loaded without treating filenames as imports).
import importlib.util
spec=importlib.util.spec_from_file_location("manifest_evidence",Path(__file__).with_name("manifest-evidence.py"))
m=importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)

BRANCH="diagnostic/novaos107-qualified-focused-preview-v20-reuse-witness-fix-once"
WORKFLOW=".github/workflows/novaos107-qualified-focused-preview.yml"
JOB="Exact admitted focused qualification preview"
UPLOAD="Retain only exact preview text metadata"
ARTIFACT="novaos107-qualified-focused-preview-metadata-attempt-1"
STEPS={"Admit exact owner push and temporary qualification scope","Prepare pinned Android 17 toolchain",
       "Retrieve exact independently reviewed admitted producer artifact",
       "Separately assess unsigned release-equivalent manifest using the same inputs",
       "Build exact model-equipped debug pair and verify approved bytes",
       "Run twenty-one exact model vault backup external-return and owner permission journeys",
       "Check unsigned restricted model-equipped archive and scoped lint",
       "Dispose of runner-local APKs models native and source inputs",UPLOAD}

def review(pin_path, expected_path):
    pin=json.loads(m.read(pin_path),object_pairs_hook=m.unique)
    m.exact(pin,"status product candidate preflight_wrapper preview_run preview_wrapper preview_tree preview_workflow_id preview_job_id preview_artifact_id preview_artifact_size preview_artifact_sha256 member_sha256 expected_decoded_manifest_sha256")
    m.require(pin["status"]=="INDEPENDENTLY_REVIEWED_EXACT_MANIFEST" and
              pin["product"]==m.PRODUCT and pin["candidate"]==m.CANDIDATE and
              pin["preflight_wrapper"]==m.WRAPPER,"Manifest review remains unbound")
    for k in ("preview_run","preview_workflow_id","preview_job_id","preview_artifact_id","preview_artifact_size"):
        m.require(type(pin[k]) is int and pin[k]>0,"Invalid reviewed run/artifact identifier")
    m.require(pin["preview_artifact_size"]<=5_000_000 and m.is_sha(pin["preview_artifact_sha256"]),
              "Invalid reviewed text artifact")
    m.require(set(pin["member_sha256"])==set(m.NAMES) and all(m.is_sha(v) for v in pin["member_sha256"].values()),
              "Wrong reviewed preflight member digest inventory")
    expected=m.read(expected_path)
    m.require(m.is_sha(pin["expected_decoded_manifest_sha256"]) and
              m.digest(expected)==pin["expected_decoded_manifest_sha256"],"Separate reviewed decoded XML digest mismatch")
    # Do not substitute the preflight merged XML, or convert resource references by guesswork.
    from xml.etree import ElementTree as ET
    m.require(b"<!DOCTYPE" not in expected.upper() and b"<!ENTITY" not in expected.upper(),"Unexpected expected XML")
    node=ET.fromstring(expected)
    m.require(node.tag=="manifest" and node.get("package")=="uk.co.traynor.privategallery","Unexpected reviewed package")
    return pin

def retrieve(pin, destination, producer_pin):
    from collect_novaos_whats_up_pr_first import GitHub
    import collect_novaos_security_shards as c
    from novaos_release_dispatch import owner
    api=GitHub(os.environ.pop("GH_TOKEN",""))
    product=api.get(f"git/commits/{m.PRODUCT}")
    wrapper=api.get(f"git/commits/{pin['preview_wrapper']}")
    m.require(product.get("tree",{}).get("sha")=="9ef0e27af040aaec84fa1bfaa14caed56abd32de"
        and wrapper.get("tree",{}).get("sha")==pin["preview_tree"] and
        [p.get("sha") for p in wrapper.get("parents",[])]==[m.PRODUCT],"Wrong preview source/parent tree")
    run=c.owner_run(api,pin["preview_run"],pin["preview_wrapper"],pin["preview_tree"],BRANCH,WORKFLOW,completed=True)
    m.require(run["workflow_id"]==pin["preview_workflow_id"] and run["run_attempt"]==1 and
              all(owner(run.get(k)) for k in ("actor","triggering_actor")),"Wrong preview workflow/owner")
    job=c.successful(c.jobs(api,run,1)["jobs"],JOB,STEPS)
    m.require(job["id"]==pin["preview_job_id"],"Wrong preview job")
    artifact=c.artifact_for(c.pages(api,f"actions/runs/{pin['preview_run']}/artifacts","artifacts"),ARTIFACT)
    m.require(artifact["id"]==pin["preview_artifact_id"] and artifact["size_in_bytes"]==pin["preview_artifact_size"]
        and artifact["digest"]=="sha256:"+pin["preview_artifact_sha256"],"Wrong preview artifact identity")
    raw,_=c.authenticate_artifact(api,run,job,artifact,ARTIFACT,UPLOAD)
    m.require(m.digest(raw)==pin["preview_artifact_sha256"],"Preview payload changed")
    with ZipFile(io.BytesIO(raw)) as z:
        inventory=z.infolist()
        m.require(0<len(inventory)<=100 and sum(v.file_size for v in inventory)<=10_000_000
             and len({v.filename for v in inventory})==len(inventory),"Invalid bounded preview inventory")
        for row in inventory:
            mode=row.external_attr>>16
            m.require(not row.is_dir() and not stat.S_ISLNK(mode) and not row.filename.startswith("/")
                and ".." not in row.filename.split("/") and "\\" not in row.filename,"Unsafe metadata member")
        blobs={n:z.read(n) for n in m.NAMES}
        producer=json.loads(z.read("producer-reuse.json"),object_pairs_hook=m.unique)
    expected_producer=json.loads(m.read(producer_pin),object_pairs_hook=m.unique)
    m.require(expected_producer["status"]=="INDEPENDENTLY_REVIEWED_EXACT_PRODUCER" and
              producer["source"]=="cc1560b8ff46787f8f60632f7d9f688c79d1099b" and producer["bundle_sha256"]==expected_producer["bundle_sha256"] and
              producer["artifact_id"]==expected_producer["bundle_artifact_id"] and
              producer["artifact_sha256"]==expected_producer["bundle_artifact_sha256"],
              "Manifest preview did not use the exact admitted producer inputs")
    m.require(m.validate(blobs)==pin["member_sha256"],"Preflight bytes differ from independent review")
    m.require(api.get(f"actions/runs/{pin['preview_run']}")==run,"Preview run changed")
    for name, data in blobs.items():
        with (destination/name).open("xb") as f:
            f.write(data)
    print(json.dumps({"status":"independently-reviewed-preflight-bytes-authenticated","run":pin["preview_run"],
                      "artifact_sha256":pin["preview_artifact_sha256"],"members":pin["member_sha256"]},sort_keys=True))

if __name__=="__main__":
    if len(sys.argv)!=5: raise SystemExit("Usage: PIN EXPECTED_DECODED_XML EMPTY_PRIVATE_EVIDENCE PRODUCER_PIN")
    pin,expected,destination,producer=map(Path,sys.argv[1:])
    retrieval=review(pin,expected)
    m.require(destination.is_dir() and not destination.is_symlink() and not any(destination.iterdir()),"Empty private evidence required")
    retrieve(retrieval,destination,producer)
