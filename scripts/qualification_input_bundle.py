"""INACTIVE review-only transport for exact admitted qualification inputs.

No workflow or network operations. Both endpoints must independently pass
canonical admission/runtime gates. Producer must finish its real qualification
preview; consumer must authenticate its exact original job/artifact/upload and
pass the existing protected scope/prerequisite BEFORE use. This module never
approves either workflow. Only 33 assets (including all 30 notices) and the exact
owned AAR may cross jobs. Never APKs, source checkpoints, signing keys or data.
"""
import hashlib
import io
import json
import os
from pathlib import Path
import shutil
import stat
import sys
import tempfile
from zipfile import ZipFile, ZipInfo, ZIP_STORED

APPROVAL_SHA256="86b4c7c60d1f0cdbe25285f7f8b225d20fe296f7c52fc3180e125465d8b00d94"
APPROVAL_SCOPE=("Temporary standard public-repository qualification artifacts only; exact identified "
                "model/tokenizer/owned-runtime and complete notice bytes. No production signing, "
                "production release publication, paid AI, or automatic protected workflow activation.")
BUNDLE_NAME="approved-inputs.zip"
MAX_BUNDLE=256<<20

def need(ok,message):
    if not ok: raise ValueError(message)

def sha(raw): return hashlib.sha256(raw).hexdigest()

def unique(pairs):
    out={}
    for k,v in pairs:
        need(k not in out,"Duplicate admission field")
        out[k]=v
    return out

def read_regular(path,limit):
    fd=os.open(path,os.O_RDONLY|getattr(os,"O_NOFOLLOW",0))
    with os.fdopen(fd,"rb") as f:
        info=os.fstat(f.fileno())
        need(stat.S_ISREG(info.st_mode) and 0<info.st_size<=limit,"Nonregular or oversized input")
        raw=f.read(limit+1)
        need(len(raw)==info.st_size,"Input changed while checking")
        return raw

def canonical_pins(repo):
    repo=Path(repo).resolve()
    sys.path.insert(0,str(repo/"scripts/photointelligence"))
    sys.path.insert(0,str(repo/"scripts"))
    from stage_packaged_models import admission_pins
    from verify_packaged_models import AAR_SHA256,AAR_SIZE,NATIVE_PINS
    from verify_novaos107_owned_runtime import gate
    approval_raw=read_regular(repo/"docs/novaos107/photo-model-release-admission.json",5_000_000)
    need(sha(approval_raw)==APPROVAL_SHA256,"Canonical approval changed; independently review new scope")
    a=json.loads(approval_raw,object_pairs_hook=unique)
    need(a["approval"]["scope"]==APPROVAL_SCOPE and
         a["approval"]["owner_all_temporary_qualification_artifact_recipients_confirmed"] is True,
         "Temporary qualification recipient scope missing")
    pins=admission_pins(a)
    need(len(pins)==33 and len(a["required_notices"])==30,"Wrong notice/model inventory")
    runtime=gate()
    need(runtime["aar_size"]==AAR_SIZE and runtime["aar_sha256"]==AAR_SHA256 and
         runtime["native_sha256"]==NATIVE_PINS,"Exact owned runtime gate differs")
    return {**{"assets/photointelligence/"+p:pin for p,pin in pins.items()},
            "onnxruntime.aar":(AAR_SIZE,AAR_SIZE,AAR_SHA256)},NATIVE_PINS

def verify_file(raw,pin):
    lo,hi,expected=pin
    need(type(raw) is bytes and lo<=len(raw)<=hi and sha(raw)==expected,"Exact admitted file size/hash differs")

def regular_zip(z,expected):
    rows=z.infolist()
    need(len(rows)==len(expected) and {r.filename for r in rows}==set(expected),
         "Missing/extra/duplicate qualification archive member")
    need(all(r.filename==r.orig_filename and not r.is_dir() and
             ((r.external_attr>>16)&0o170000) in (0,0o100000) and
             0<r.file_size<=MAX_BUNDLE for r in rows),"Nonregular or ambiguous archive member")
    need(sum(r.file_size for r in rows)<=MAX_BUNDLE,"Qualification expanded size limit")
    return {r.filename:r for r in rows}

def verify_native(raw,natives):
    # Whole AAR digest validated before this, now independently check actual JNI.
    with ZipFile(io.BytesIO(raw)) as z:
        rows=z.infolist()
        names=[r.filename for r in rows]
        need(len(names)==len(set(names)) and all(r.filename==r.orig_filename and
             not r.filename.startswith("/") and not any(x in (".","..","") for x in r.filename.rstrip("/").split("/"))
             and "\\" not in r.filename for r in rows),"Ambiguous AAR inventory")
        expected={"jni/"+n:d for n,d in natives.items()}
        actual={n for n in names if n.rsplit("/",1)[-1] in
                {"libonnxruntime.so","libonnxruntime4j_jni.so"}}
        need(actual==set(expected),"Wrong exact two-ABI native inventory")
        for n,d in expected.items():
            need(0<z.getinfo(n).file_size<=100_000_000 and sha(z.read(n))==d,"Exact native digest differs")

def verified_members(raw,pins,natives):
    need(type(raw) is bytes and 0<len(raw)<=MAX_BUNDLE,"Bundle size limit")
    with ZipFile(io.BytesIO(raw)) as z:
        rows=regular_zip(z,pins)
        result={}
        for p,pin in pins.items():
            lo,hi,_=pin
            need(lo<=rows[p].file_size<=hi,"Archive member exceeds exact size bound")
            data=z.read(rows[p]);verify_file(data,pin);result[p]=data
    verify_native(result["onnxruntime.aar"],natives)
    return result

def pack(asset_root,aar,destination,pins,natives):
    asset_root,aar,destination=map(Path,(asset_root,aar,destination))
    need(asset_root.is_dir() and not asset_root.is_symlink(),"Invalid admitted asset root")
    # Refuse even extra files or symlinks instead of blindly archiving scratch.
    expected={p.removeprefix("assets/") for p in pins if p.startswith("assets/")}
    expected_dirs={"photointelligence","photointelligence/licenses"}
    files=set();dirs=set()
    for path in asset_root.rglob("*"):
        name=path.relative_to(asset_root).as_posix()
        need(not path.is_symlink(),"Symlink in admitted assets")
        if path.is_dir(): dirs.add(name)
        elif path.is_file(): files.add(name)
        else: raise ValueError("Nonregular asset")
    need(files==expected and dirs==expected_dirs,"Unexpected local asset inventory")
    need(destination.parent.is_dir() and not destination.parent.is_symlink()
         and not destination.exists() and not destination.is_symlink(),"Use new regular output")
    data={}
    for p,pin in pins.items():
        src=asset_root/p.removeprefix("assets/") if p.startswith("assets/") else aar
        raw=read_regular(src,pin[1]);verify_file(raw,pin);data[p]=raw
    verify_native(data["onnxruntime.aar"],natives)
    out=io.BytesIO()
    with ZipFile(out,"w",compression=ZIP_STORED) as z:
        for name,raw in sorted(data.items()):
            row=ZipInfo(name,date_time=(1980,1,1,0,0,0));row.create_system=3
            row.external_attr=(stat.S_IFREG|0o600)<<16
            z.writestr(row,raw)
    raw=out.getvalue()
    verified_members(raw,pins,natives)
    with destination.open("xb") as f: f.write(raw)
    return {"bundle_sha256":sha(raw),"bundle_bytes":len(raw),"entries":len(pins)}

def unwrap_authenticated_artifact(payload,outer_sha,inner_sha,pins,natives):
    # Caller must first use collector.authenticate_artifact on exact reviewed
    # owner run/job/upload. This verifies the bytes, not that origin itself.
    need(type(payload) is bytes and 0<len(payload)<=MAX_BUNDLE and sha(payload)==outer_sha,
         "Wrong authenticated outer artifact digest")
    with ZipFile(io.BytesIO(payload)) as z:
        rows=regular_zip(z,{BUNDLE_NAME})
        inner=z.read(rows[BUNDLE_NAME])
    need(sha(inner)==inner_sha,"Wrong independently reviewed inner input bundle digest")
    verified_members(inner,pins,natives)
    return inner

def unpack(raw,destination,pins,natives,expected_sha):
    need(sha(raw)==expected_sha,"Wrong independently reviewed input bundle digest")
    data=verified_members(raw,pins,natives)
    destination=Path(destination)
    need(destination.parent.is_dir() and not destination.parent.is_symlink()
         and not destination.exists() and not destination.is_symlink(),"Use new runner-local destination")
    temp=Path(tempfile.mkdtemp(prefix=".nova107-approved-inputs-",dir=destination.parent))
    try:
        for name,payload in data.items():
            target=temp/name
            target.parent.mkdir(parents=True,exist_ok=True)
            with target.open("xb") as f:f.write(payload)
        # Reserve destination atomically; never replace an existing path.
        destination.mkdir(mode=0o700)
        try:
            os.rename(temp/"assets",destination/"assets")
            os.rename(temp/"onnxruntime.aar",destination/"onnxruntime.aar")
        except BaseException:
            shutil.rmtree(destination)
            raise
    finally:
        shutil.rmtree(temp)
    return {"bundle_sha256":sha(raw),"bundle_bytes":len(raw),"entries":len(data)}

def authenticate_bundle_origin(api,collector,owner,*,preview_pin,reviewed_bundle_pin,pins,natives):
    """Authenticate sibling bundle from already-qualified original preview job.

    Both pin dicts must come from independently reviewed frozen scope/overlay.
    Caller must have already passed full existing protected prerequisite.
    No automatic discovery, fallback, retry, or owner approval change here.
    """
    p=preview_pin;b=reviewed_bundle_pin
    need(set(b)=={"name","id","size_in_bytes","artifact_sha256","bundle_sha256","upload_step"},
         "Unexpected independently reviewed bundle pin")
    need(type(b["id"]) is int and b["id"]>0 and b["id"]!=p["artifact_id"] and
         type(b["size_in_bytes"]) is int and 0<b["size_in_bytes"]<=MAX_BUNDLE,
         "Wrong sibling artifact identity")
    need(b["name"]=="novaos107-approved-qualification-inputs-attempt-1" and
         b["upload_step"]=="Retain exact admitted qualification inputs",
         "Wrong approved-input upload step")
    run=collector.owner_run(api,p["run_id"],p["wrapper_source"],p["wrapper_tree"],
                            p["branch"],p["workflow_path"],completed=True)
    need(run["workflow_id"]==p["workflow_id"] and run["run_attempt"]==1 and
         all(owner(run.get(k)) for k in ("actor","triggering_actor")),"Wrong exact original preview owner")
    steps=set(p["required_steps"])
    need(b["upload_step"] in steps and p["upload_step"] in steps,
         "Bundle upload was not part of the separately reviewed preview workflow")
    job=collector.successful(collector.jobs(api,run,1)["jobs"],p["job_name"],steps)
    need(job["id"]==p["job_id"],"Wrong original preview job")
    observed=collector.artifact_for(
        collector.pages(api,f"actions/runs/{run['id']}/artifacts","artifacts"),b["name"])
    need(observed["id"]==b["id"] and observed["size_in_bytes"]==b["size_in_bytes"] and
         observed["digest"]=="sha256:"+b["artifact_sha256"],"Wrong exact approved-input artifact")
    payload,_=collector.authenticate_artifact(api,run,job,observed,b["name"],b["upload_step"])
    need(api.get(f"actions/runs/{run['id']}")==run,"Original preview changed")
    return unwrap_authenticated_artifact(payload,b["artifact_sha256"],b["bundle_sha256"],pins,natives)
