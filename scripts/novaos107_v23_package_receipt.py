"""Build 107 V23 package-receipt authentication; requires actual independently pinned successful result."""
from hashlib import sha256
from zipfile import ZipFile
from io import BytesIO
from xml.etree import ElementTree as ET
import json,re,stat
PRODUCT="d1833589e5601be50ca503d6ca79424d26bfd96c"
TREE="79eff505cc205ab8d2f2ea688327dd6e2a60c364"
EXPECTED_MANIFEST="a34ce929e497b6ae9702aec83aea829d6682b9b0d5f2e0038fbeb63536faec86"
EXPECTED_CONTRACT="123e84ee9efbce3e4f154e16e299f65df34a6ceb15d0d817b261238553dcada5"
RAW_ARTIFACT="ea54910e53fd1442dd2e619ed6b62b1102e810ee81b7f4432763667d6202c0eb"
DECODED_ARTIFACT="312d42593d879a62b0ad749de19ca58b0e1165e2b33c55b8043ee02f344985e6"
CHECKS=["compile","lint","classpath-and-assets","merged-manifest","unsigned-zip","no-signer","backup-exclusions","pinned-model-and-runtime","Tor-native","OCR-two-64-bit-ABI","16KiB-alignment"]
MEMBERS={"unsigned-package-receipt.json","unsigned-preflight-auth.json","provenance.txt","producer-reuse.json","android17-sdk.json","cleanup.txt"}
def need(ok,m):
    if not ok: raise ValueError(m)
def sha(b):return sha256(b).hexdigest()
def unique(pairs):
    result={}
    for k,v in pairs:
        need(k not in result,"Duplicate package evidence key");result[k]=v
    return result
def parse(raw):return json.loads(raw,object_pairs_hook=unique)
def verify_content(payload,pin,scope,focused_members,expected_xml):
    need((scope["product_source"],scope["product_tree"])==(PRODUCT,TREE),"Wrong V23 scope")
    need(pin["status"]=="INDEPENDENTLY_REVIEWED_EXACT_UNSIGNED_PACKAGE" and type(payload) is bytes and len(payload)==pin["artifact_size"] and sha(payload)==pin["artifact_sha256"],"No exact independently reviewed successful package artifact")
    with ZipFile(BytesIO(payload)) as z:
        rows=z.infolist()
        need(len(rows)==len(MEMBERS) and set(x.filename for x in rows)==MEMBERS and all(x.filename==x.orig_filename and not x.is_dir() and not stat.S_ISLNK(x.external_attr>>16) and 0<x.file_size<=1000000 for x in rows),"Wrong exact package witness inventory")
        m={x.filename:z.read(x) for x in rows}
    need({n:sha(v) for n,v in m.items()}==pin["member_sha256"],"Package witness member changed")
    r=parse(m["unsigned-package-receipt.json"]); a=parse(m["unsigned-preflight-auth.json"])
    need(set(r)=={"status","product_commit","derivative_commit","identity","runtime_aar_sha256","checks","apk_retained"} and r["status"]=="unsigned-candidate-verified-not-retained" and r["product_commit"]==PRODUCT and r["derivative_commit"]==pin["derivative"] and r["runtime_aar_sha256"]==scope["runtime_aar_sha256"] and r["checks"]==CHECKS and r["apk_retained"] is False,"Wrong exact unsigned candidate receipt")
    i=r["identity"]
    need(set(i)=={"sha256","bytes","package","versionCode","versionName","merged_manifest_contract_sha256","expected_manifest_sha256","source_manifest_declarations_checked","native_abis","signed"} and re.fullmatch(r"[0-9a-f]{64}",i["sha256"]) and type(i["bytes"]) is int and i["bytes"]>0 and i["package"]=="uk.co.traynor.privategallery" and i["versionCode"]==107 and i["versionName"]=="2.6.0" and i["signed"] is False and i["native_abis"]==["arm64-v8a","armeabi-v7a","x86","x86_64"] and i["source_manifest_declarations_checked"]==74 and i["expected_manifest_sha256"]==EXPECTED_MANIFEST and i["merged_manifest_contract_sha256"]==EXPECTED_CONTRACT,"Exact unsigned APK identity or manifest differs")
    need(sha(expected_xml)==EXPECTED_MANIFEST and b"<!DOCTYPE" not in expected_xml.upper() and b"<!ENTITY" not in expected_xml.upper(),"Wrong independent decoded XML")
    def canon(node):return node.tag,sorted(node.attrib.items()),(node.text or "").strip(),sorted((canon(c) for c in node),key=repr)
    need(sha(repr(canon(ET.fromstring(expected_xml))).encode())==EXPECTED_CONTRACT,"Wrong exact decoded contract")
    need(a["status"]=="independently-reviewed-preflight-bytes-authenticated" and a["raw_run"]==50925198627 and a["decoded_run"]==50935020157 and a["raw_artifact_sha256"]==RAW_ARTIFACT and a["decoded_artifact_sha256"]==DECODED_ARTIFACT and a["decoded_manifest_sha256"]==EXPECTED_MANIFEST,"Package did not authenticate both original manifest reviews")
    need(a["members"]["manifest-input-receipt.json"]==sha(focused_members["manifest-input-receipt.json"]) and a["members"]["candidate-merge-receipt.json"]==sha(focused_members["candidate-merge-receipt.json"]) and a["members"]["candidate-merged-manifest.xml"]==sha(focused_members["candidate-merged-manifest.xml"]) and m["producer-reuse.json"]==focused_members["producer-reuse.json"],"Unsigned and focused proof differ on admitted inputs")
    need(m["cleanup.txt"]==b"runner-local binaries and source inputs disposed\n","Missing exact cleanup")
    prefix=f"scope=EXACT_CORRECTED_UNSIGNED_CANDIDATE_NO_SIGNING_OR_PUBLICATION\nrun={pin['run']}\nattempt=1\nwrapper={pin['wrapper']}\nsource={PRODUCT}\nsource_tree={TREE}\n".encode()
    need(m["provenance.txt"].startswith(prefix),"Wrong package proof provenance")
    return {"scope":"AUTHENTICATED_UNSIGNED_PACKAGE_ONLY","apk_sha256":i["sha256"],"manifest_contract":EXPECTED_CONTRACT,"checks":CHECKS,"signed":False,"full_security_prerequisite_satisfied":False}
def authenticate(api,collector,owner,pin,scope,focused_members,expected_xml):
    need(pin["status"]=="INDEPENDENTLY_REVIEWED_EXACT_UNSIGNED_PACKAGE","Actual successful independently reviewed package pin mandatory")
    w=api.get(f"git/commits/{pin['wrapper']}"); derivative=api.get(f"git/commits/{pin['derivative']}")
    need(w.get("sha")==pin["wrapper"] and w.get("tree",{}).get("sha")==pin["wrapper_tree"] and [p.get("sha") for p in w.get("parents",[])]==[PRODUCT] and derivative.get("sha")==pin["derivative"] and derivative.get("tree",{}).get("sha")==pin["derivative_tree"] and [p.get("sha") for p in derivative.get("parents",[])]==[PRODUCT],"Wrong exact package wrapper/derivative parent")
    for commit,blobs in [(pin["wrapper"],pin["wrapper_blobs"]),(pin["derivative"],pin["derivative_blobs"])]:
        d=api.get(f"compare/{PRODUCT}...{commit}")
        f=d.get("files")
        need(d.get("status")=="ahead" and d.get("ahead_by")==1 and d.get("behind_by")==0 and d.get("total_commits")==1 and isinstance(f,list) and len(f)==len(blobs) and all(not x.get("previous_filename") for x in f) and {x.get("filename"):x.get("sha") for x in f}==blobs,"Package reviewed Git blob inventory changed")
    run=collector.owner_run(api,pin["run"],pin["wrapper"],pin["wrapper_tree"],pin["branch"],pin["workflow"],completed=True)
    need(run["workflow_id"]==pin["workflow_id"] and run["run_attempt"]==1 and all(owner(run.get(k)) for k in ("actor","triggering_actor")),"Wrong exact owner package run")
    job=collector.successful(collector.jobs(api,run,1)["jobs"],pin["job_name"],set(pin["steps"]))
    a=collector.artifact_for(collector.pages(api,f"actions/runs/{pin['run']}/artifacts","artifacts"),pin["artifact_name"])
    need(job["id"]==pin["job"] and a["id"]==pin["artifact_id"] and a["size_in_bytes"]==pin["artifact_size"] and a["digest"]=="sha256:"+pin["artifact_sha256"],"Wrong reviewed package artifact")
    payload,_=collector.authenticate_artifact(api,run,job,a,pin["artifact_name"],pin["upload"])
    result=verify_content(payload,pin,scope,focused_members,expected_xml)
    need(api.get(f"actions/runs/{pin['run']}")==run,"Package run changed")
    return result
