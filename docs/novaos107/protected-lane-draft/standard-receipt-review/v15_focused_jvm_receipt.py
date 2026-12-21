"""Inactive exact V15 development receipt; never full Build 107 qualification."""
from hashlib import sha256
import io
import json
import re
from zipfile import ZipFile

SOURCE="9972e4d41829da0603516f6f04b05b6494449de0"
TREE="ea71d43b0c58a979dcef818e467b2faf19248818"
WRAPPER="1d9bdbebb12227ba641483ecd6415573c661f52f"
RUN=50816282103
WORKFLOW=461770588
JOB=156826992046
ARTIFACT=17445431312
SIZE=4814
DIGEST="f0d8506e7be7a967c8fbeafdd4b4818830e7a3b1419b3e6737b09625a9451191"
BRANCH="diagnostic/novaos107-v15-d06-f03-focused-compile-once"
WORKFLOW_PATH=".github/workflows/novaos107-foundations-compile.yml"
NAME="novaos107-v15-d06-f03-focused-attempt-1"
JOB_NAME="Model-free Wave E feature journey compilation"
UPLOAD="Retain only text metadata"
BLOBS={
 ".github/scripts/novaos107_foundations_compile.sh":"ae00f6e256644ede67feb647815caed9cae66c28",
 WORKFLOW_PATH:"565421b8e8c0c92223cc8adde0164a16ed840eb1",
 ".github/scripts/novaos107_foundations_compile_inventory.json":"e2eaf43766a8e6cb2a7634b2d406433adaa33098"}
WRAPPER_DIGESTS={
 ".github/scripts/novaos107_foundations_compile.sh":"301241d61622469397e86c07a370f66970c1c1f8757fc4924530e0f26110727c",
 WORKFLOW_PATH:"8470b3216bf4b4664c0c219119f98501acd350c6eacb495a4b4f9a25f32b7704",
 ".github/scripts/novaos107_foundations_compile_inventory.json":"2020e1b0540fafdbe573567d9e8b6aa66b9426c653f51a3d2ed9a434f33e8883"}
STEPS={"Admit exact new source and wrapper paths",
 "Synthetic host regressions, approved pins and separate refusal fixtures",
 "Prepare V22-pinned compiler toolchain",
 "Compile ordinary debug and Android instrumentation sources (no APK assembly)",
 "Exact 34 focused D06/F03 JVM identities; V14 full run retained",UPLOAD}
HOST={
 "camera-host.txt":b"10 camera revocation cleanup checks passed\n",
 "index-host.txt":b"PASS 36 encrypted index foundation assertions\n",
 "index-consent-host.txt":b"PhotoIndexConsentChecks: 37 assertions passed\n",
 "catalogue-host.txt":b"PhotoIndexStoreTest: 69 assertions passed\n",
 "review-permission-host.txt":b"PhotoReviewPermissionScopeChecks: 28 assertions passed\n",
 "review-lifecycle-host.txt":b"36 assertions passed\n",
 "no-secret-scan.txt":b"PASS: no tracked secret material detected\n",
 "android-compile.txt":b"Debug and Android instrumentation source compilation passed; Android tests NOT executed.\n",
 "model-admission-host.txt":b"Pending admission fixture rejected\nTampered exact model identity fixture rejected\nMissing required redistribution notice fixture rejected\nUnapproved redistribution notice digest fixture rejected\nApproved canonical pins verified; no model asset or runtime bytes staged\n"}
MEMBERS=set(HOST)|{"provenance.txt","android17-sdk.json","model-package-fixtures.txt",
 "missing-runtime-refusal.txt","cloud-memory-host.txt","jvm-inventory.txt"}

def require(ok,message):
    if not ok: raise ValueError(message)

def sha(raw): return sha256(raw).hexdigest()

def unique(pairs):
    out={}
    for k,v in pairs:
        require(k not in out,"Duplicate JSON key")
        out[k]=v
    return out

def identities(mapping):
    require(type(mapping) is dict and all(type(k) is str and type(v) is list and
            all(type(m) is str for m in v) for k,v in mapping.items()),"Invalid JVM inventory")
    rows=[c+"#"+m for c,methods in mapping.items() for m in methods]
    require(len(set(rows))==len(rows),"Duplicate JVM identity")
    return set(rows)

def parse_content(payload, inventory_raw):
    # Caller authenticates bytes and origin in authenticate; local readback can
    # compare the independently observed exact immutable artifact SHA separately.
    require(sha(inventory_raw)==WRAPPER_DIGESTS[".github/scripts/novaos107_foundations_compile_inventory.json"],
            "Wrong reviewed compiler inventory bytes")
    inv=json.loads(inventory_raw,object_pairs_hook=unique)
    require((inv["source"],inv["tree"])==(SOURCE,TREE),"Wrong product inventory")
    wanted=identities(inv["jvm"]); retained=identities(inv["prior_jvm"])
    require(len(wanted)==34 and len(retained)==222 and len(wanted-retained)==2,"Wrong focused inventory")
    with ZipFile(io.BytesIO(payload)) as z:
        rows=z.infolist()
        require(len(rows)==len(MEMBERS) and {r.filename for r in rows}==MEMBERS and
                all(r.filename==r.orig_filename and not r.is_dir() and
                ((r.external_attr>>16)&0o170000) in (0,0o100000) and 0<r.file_size<=100_000 for r in rows),
                "Unexpected compiler artifact contents")
        m={r.filename:z.read(r) for r in rows}
    prefix=(f"run={RUN}\nattempt=1\nwrapper={WRAPPER}\nsource={SOURCE}\nsource_tree={TREE}\n"
        "scope=V15 FOCUSED D06/F03 DEVELOPMENT COMPILE AND HOST ONLY; RETAINED V14 FULL JVM 222 RUN 50814483135; V15 FOCUSED JVM 34\n")
    require(m["provenance.txt"]==(prefix+"".join(WRAPPER_DIGESTS[p]+"  "+p+"\n" for p in (
       ".github/scripts/novaos107_foundations_compile.sh",WORKFLOW_PATH,
       ".github/scripts/novaos107_foundations_compile_inventory.json"))).encode(),"Wrong exact provenance")
    require(m["jvm-inventory.txt"]==("\n".join(sorted(wanted))+"\n").encode(),"Wrong/missing/duplicate focused JVM cases")
    require(all(m[k]==v for k,v in HOST.items()),"Missing exact host assertion evidence")
    sdk=json.loads(m["android17-sdk.json"],object_pairs_hook=unique)
    require(sdk.get("api_level")==37 and sdk.get("platform")=="android-37.1" and sdk.get("preview") is False,"Wrong SDK")
    for member,count in (("model-package-fixtures.txt",12),("cloud-memory-host.txt",63)):
        require(re.search(rb"^Ran "+str(count).encode()+rb" tests? in [0-9.]+s$",m[member],re.M) and
                m[member].endswith(b"\nOK\n"),"Failed or incomplete host fixture suite")
    require(m["missing-runtime-refusal.txt"].endswith(
        b"ValueError: Runtime AAR digest differs from approved diagnostic\n"),"Missing approved runtime refusal")
    return {"scope":"V15_FOCUSED_DEVELOPMENT_ONLY","source":SOURCE,"tree":TREE,
            "jvm_inventory_sha256":sha(m["jvm-inventory.txt"]),"focused_jvm_cases":34,
            "predecessor_jvm_cases":222,"not_rerun_v15":len(retained-wanted),
            "full_security_prerequisite_satisfied":False}

def verify_content(payload,inventory_raw):
    require(type(payload) is bytes and len(payload)==SIZE and sha(payload)==DIGEST,"Wrong V15 artifact bytes")
    return parse_content(payload,inventory_raw)

def authenticate(api,collector,owner,scope,inventory_raw):
    require((scope.get("product_source"),scope.get("product_tree"))==(SOURCE,TREE),"Not exact V15 scope")
    product=api.get(f"git/commits/{SOURCE}"); wrapper=api.get(f"git/commits/{WRAPPER}")
    tree=wrapper.get("tree",{}).get("sha")
    require(product.get("sha")==SOURCE and product.get("tree",{}).get("sha")==TREE
            and wrapper.get("sha")==WRAPPER and type(tree) is str and re.fullmatch(r"[0-9a-f]{40}",tree)
            and [p.get("sha") for p in wrapper.get("parents",[])]==[SOURCE],"Wrong exact compiler wrapper parent/tree")
    delta=api.get(f"compare/{SOURCE}...{WRAPPER}")
    files=delta.get("files")
    require(delta.get("status")=="ahead" and delta.get("ahead_by")==1 and delta.get("behind_by")==0
            and delta.get("total_commits")==1 and type(files) is list and len(files)==len(BLOBS)
            and all(r.get("status")=="added" and not r.get("previous_filename") for r in files)
            and {r.get("filename"):r.get("sha") for r in files}==BLOBS,"Wrong reviewed wrapper delta")
    run=collector.owner_run(api,RUN,WRAPPER,tree,BRANCH,WORKFLOW_PATH,completed=True)
    require(run["workflow_id"]==WORKFLOW and run["run_attempt"]==1 and
            all(owner(run.get(k)) for k in ("actor","triggering_actor")),"Wrong compiler owner/original attempt")
    job=collector.successful(collector.jobs(api,run,1)["jobs"],JOB_NAME,STEPS)
    artifact=collector.artifact_for(collector.pages(api,f"actions/runs/{RUN}/artifacts","artifacts"),NAME)
    require(job["id"]==JOB and artifact["id"]==ARTIFACT and artifact["size_in_bytes"]==SIZE
            and artifact["digest"]=="sha256:"+DIGEST,"Wrong compiler job/artifact")
    payload,_=collector.authenticate_artifact(api,run,job,artifact,NAME,UPLOAD)
    result=verify_content(payload,inventory_raw)
    require(api.get(f"actions/runs/{RUN}")==run,"Compiler run changed")
    return result

def require_full(*args,**kwargs):
    authenticate(*args,**kwargs)
    raise ValueError("V15 focused development JVM evidence is not full exact-source security qualification")
