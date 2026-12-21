"""Exact successful V17 input producer consumer; unbound placeholder refuses."""
from hashlib import sha256
import io
import json
import os
from pathlib import Path
from zipfile import ZipFile

import qualification_input_bundle as bundle

SOURCE="cc1560b8ff46787f8f60632f7d9f688c79d1099b"
TREE="b1298f9ad8a15ab14b3e8e74686c831300d79153"
WRAPPER="573974514239a970bc403c8a3417c755dd3eaf61"
RUN=50860394209
BRANCH="diagnostic/novaos107-v17-admitted-input-producer-once"
WORKFLOW=".github/workflows/novaos107-qualification-producer.yml"
JOB_NAME="Rebuild exact admitted qualification inputs"
META="novaos107-approved-qualification-inputs-metadata-attempt-1"
META_UPLOAD="Retain exact producer text metadata"
BIN_UPLOAD="Retain exact admitted qualification inputs"
STEPS={"Admit exact owner push and temporary qualification transport",
       "Retrieve authenticated V5 and V6 runtime metadata",
       "Rebuild exact admitted owned runtime and model inputs privately",
       "Verify and pack only the approved assets and runtime",BIN_UPLOAD,
       "Dispose of runner-local source and transport copies",META_UPLOAD}
EXPECTED_PATHS={WORKFLOW,".github/scripts/novaos107_qualification_producer.sh",
    "scripts/qualification_input_bundle.py","scripts/test_qualification_input_bundle.py",
    "scripts/prepare_novaos107_rebuilt_private_test_inputs.sh"}
MEMBERS={"provenance.txt","transport-fixtures.txt","runtime-evidence.txt",
    "semantic.json","sensitive.json","semantic.python-versions.txt","sensitive.python-versions.txt",
    "input-bundle.json","cleanup.txt"}

def need(ok,message):
    if not ok: raise ValueError(message)

def sha(raw):return sha256(raw).hexdigest()

def verify_metadata(raw, pin):
    need(sha(raw)==pin["metadata_sha256"] and len(raw)==pin["metadata_size"],"Wrong producer metadata bytes")
    with ZipFile(io.BytesIO(raw)) as z:
        rows=bundle.regular_zip(z,MEMBERS)
        need(sum(r.file_size for r in rows.values())<=5_000_000,"Producer metadata bound")
        m={k:z.read(r) for k,r in rows.items()}
    expected=(f"scope=TEMPORARY_ADMITTED_INPUT_TRANSPORT_ONLY\nrun={RUN}\nattempt=1\nwrapper={WRAPPER}\nsource={SOURCE}\nsource_tree={TREE}\n").encode()
    need(m["provenance.txt"].startswith(expected),"Wrong exact producer source")
    lines=m["provenance.txt"].removeprefix(expected).decode().splitlines()
    prov={}
    for line in lines:
        digest,sep,path=line.partition("  ")
        need(sep and path not in prov and len(digest)==64,"Malformed producer provenance")
        prov[path]=digest
    need(prov==pin["provenance_sha256"],"Wrong independently reviewed producer wrapper/admission hashes")
    need(m["runtime-evidence.txt"]==b"Owned runtime evidence verified; no AAR emitted\n" and
         m["cleanup.txt"]==b"runner-local source and transport copies disposed\n",
         "Producer runtime or cleanup evidence missing")
    r=json.loads(m["input-bundle.json"],object_pairs_hook=bundle.unique)
    need(r=={"bundle_sha256":pin["bundle_sha256"],"bundle_bytes":pin["bundle_size"],"entries":34},
         "Wrong exact admitted input receipt")
    for mode,q,fp,fp_size,quant,quant_size,source,source_key in (
      ("semantic","uint8","41dd51c1d0f7e2fdd829ce0ca4ec5782d8b0c135801c9cb9adea55f8b4184623",94140445,
       "6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9",24775439,
       "9339ee3d736344d0ddcaa6c03edc9f89688f08caaea5401220885233da726fcc","source_sha256"),
      ("sensitive","int8","9d22d35b12239410b320425179ce3c1fd2a2ff0455254cc0e47ff00404fb6367",22472582,
       "8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507",6637319,
       "6bf2e0f64a1d20169736c2836e3a787b12379fdc08ba87f7d94a7a3d58eeefce","source_pin")):
        j=json.loads(m[mode+".json"],object_pairs_hook=bundle.unique)
        need(j.get(source_key)==source and j.get("release_admitted") is False and
             j.get("same_run_repeat_fp32") is True and j.get("same_run_repeat_"+q) is True and len(j["exports"])==2,
             "Wrong source model rebuild evidence")
        for row in j["exports"]:
            need((row["fp32"]["sha256"],row["fp32"]["bytes"])==(fp,fp_size) and
                 (row[q]["sha256"],row[q]["bytes"])==(quant,quant_size),"Exact source rebuild bytes differ")
    return m

def consume(repo, destination, evidence, pin_path):
    # No credentials or input transport until canonical and literal frozen review pins pass.
    pins,natives=bundle.canonical_pins(repo)
    pin=json.loads(Path(pin_path).read_bytes(),object_pairs_hook=bundle.unique)
    expected={"status","wrapper_tree","workflow_id","job_id","metadata_id","metadata_size","metadata_sha256",
              "bundle_artifact_id","bundle_artifact_size","bundle_artifact_sha256","bundle_sha256","bundle_size",
              "wrapper_blobs","provenance_sha256"}
    need(type(pin) is dict and set(pin)==expected and pin["status"]=="INDEPENDENTLY_REVIEWED_EXACT_PRODUCER",
         "Producer receipt remains UNBOUND; no input retrieval")
    need(set(pin["wrapper_blobs"])==EXPECTED_PATHS,"Wrong exact producer delta pin")
    need(set(pin["provenance_sha256"])==EXPECTED_PATHS|{"docs/novaos107/photo-model-release-admission.json",
        "docs/novaos107/owned-runtime-production-pins.json"},"Wrong producer provenance digest inventory")
    from collect_novaos_whats_up_pr_first import GitHub
    import collect_novaos_security_shards as c
    from novaos_release_dispatch import owner
    api=GitHub(os.environ.pop("GH_TOKEN",""))
    product=api.get(f"git/commits/{SOURCE}");wrapper=api.get(f"git/commits/{WRAPPER}")
    need(product.get("sha")==SOURCE and product.get("tree",{}).get("sha")==TREE and
         wrapper.get("sha")==WRAPPER and wrapper.get("tree",{}).get("sha")==pin["wrapper_tree"]
         and [p.get("sha") for p in wrapper.get("parents",[])]==[SOURCE],"Wrong exact producer source and parent")
    delta=api.get(f"compare/{SOURCE}...{WRAPPER}")
    files=delta.get("files")
    need(delta.get("status")=="ahead" and delta.get("ahead_by")==1 and delta.get("behind_by")==0 and
         delta.get("total_commits")==1 and type(files) is list and len(files)==len(EXPECTED_PATHS) and
         all(r.get("status")=="added" and not r.get("previous_filename") for r in files) and
         {r.get("filename"):r.get("sha") for r in files}==pin["wrapper_blobs"],"Wrong exact producer wrapper blobs")
    run=c.owner_run(api,RUN,WRAPPER,pin["wrapper_tree"],BRANCH,WORKFLOW,completed=True)
    need(run["workflow_id"]==pin["workflow_id"] and run["run_attempt"]==1 and
         all(owner(run.get(k)) for k in ("actor","triggering_actor")),"Producer must be successful original owner run")
    job=c.successful(c.jobs(api,run,1)["jobs"],JOB_NAME,STEPS)
    need(job["id"]==pin["job_id"],"Wrong exact producer job")
    catalog=c.pages(api,f"actions/runs/{RUN}/artifacts","artifacts")
    artifact=c.artifact_for(catalog,META)
    need(artifact["id"]==pin["metadata_id"] and artifact["size_in_bytes"]==pin["metadata_size"] and
         artifact["digest"]=="sha256:"+pin["metadata_sha256"],"Wrong producer metadata artifact")
    payload,_=c.authenticate_artifact(api,run,job,artifact,META,META_UPLOAD)
    metadata=verify_metadata(payload,pin)
    preview_pin={"run_id":RUN,"wrapper_source":WRAPPER,"wrapper_tree":pin["wrapper_tree"],"branch":BRANCH,
         "workflow_path":WORKFLOW,"workflow_id":pin["workflow_id"],"artifact_id":pin["metadata_id"],
         "job_id":pin["job_id"],"job_name":JOB_NAME,"upload_step":META_UPLOAD,"required_steps":sorted(STEPS)}
    b={"name":"novaos107-approved-qualification-inputs-attempt-1","id":pin["bundle_artifact_id"],
          "size_in_bytes":pin["bundle_artifact_size"],"artifact_sha256":pin["bundle_artifact_sha256"],
          "bundle_sha256":pin["bundle_sha256"],"upload_step":BIN_UPLOAD}
    raw=bundle.authenticate_bundle_origin(api,c,owner,preview_pin=preview_pin,reviewed_bundle_pin=b,pins=pins,natives=natives)
    need(len(raw)==pin["bundle_size"] and api.get(f"actions/runs/{RUN}")==run,"Producer changed")
    bundle.unpack(raw,destination,pins,natives,pin["bundle_sha256"])
    for name in ("runtime-evidence.txt","semantic.json","sensitive.json","semantic.python-versions.txt","sensitive.python-versions.txt"):
        with (Path(evidence)/name).open("xb") as f:f.write(metadata[name])
    receipt={"scope":"REUSED_EXACT_ADMITTED_INPUTS_ONLY","source":SOURCE,"wrapper":WRAPPER,"run":RUN,
        "job_id":pin["job_id"],"metadata_id":pin["metadata_id"],"metadata_sha256":pin["metadata_sha256"],
        "artifact_id":pin["bundle_artifact_id"],"artifact_sha256":pin["bundle_artifact_sha256"],
        "bundle_sha256":pin["bundle_sha256"],"entries":34}
    with (Path(evidence)/"producer-reuse.json").open("x") as f:json.dump(receipt,f,sort_keys=True)

if __name__=="__main__":
    import sys
    if len(sys.argv)!=4:raise SystemExit("usage: consumer destination evidence reviewed_pin")
    consume(Path.cwd(),*map(Path,sys.argv[1:]))
