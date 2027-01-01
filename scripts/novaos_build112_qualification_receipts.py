"""Authenticate pinned Build112 qualification metadata; never certifies the full suite."""
import hashlib, json, stat
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile
SOURCE="6035995aec007c5409b880e6d288274bbe933dfc"
TREE="4f5339266b7a8fd6a5b1f39be138b304d2e827ee"
PIN=Path("docs/novaos112/certification-staging/qualification-receipts.json")
PIN_SHA256="a582b5c932f01e4c2edc7c671549de7d548134b8665775c665a645a9b379de66"
def need(ok,message):
    if not ok: raise ValueError(message)
def digest(raw): return hashlib.sha256(raw).hexdigest()
def unique(items):
    result={}
    for k,v in items:
        need(k not in result, "Duplicate JSON key")
        result[k]=v
    return result
def parse(raw): return json.loads(raw,object_pairs_hook=unique)
SHOTS = ['launcher-111-settings-cover-menu', 'launcher-111-settings-cover-layout', 'launcher-111-settings-inner-layout', 'whats-up-111-history-cover', 'whats-up-111-history-inner', 'nova-111-compact-components-cover', 'nova-111-compact-components-inner', 'nova-111-permissions-cover', 'nova-111-companion-cover-chat', 'nova-111-companion-inner-chat', 'nova-111-companion-reminder', 'nova-111-companion-real-reminder-receipt']
def members(payload, record, lane):
    images = {"synthetic-screenshots/"+name+".png" for name in SHOTS} if lane=="development" else set()

    need(len(payload)==record["size"] and digest(payload)==record["sha256"],"Wrong artifact bytes")
    with ZipFile(BytesIO(payload)) as z:
        entries=z.infolist()
        expected=record["members"]
        need(len(entries)==len(expected) and {x.filename for x in entries}==set(expected),"Wrong exact artifact members")
        need({x.filename for x in entries if x.filename.endswith(".png")}==images,"Unexpected or missing screenshot")
        need(sum(x.file_size for x in entries if x.filename not in images)<=4*1024*1024,"Oversized metadata")
        result={}
        for x in entries:
            m=expected[x.filename]
            need(not x.is_dir() and not x.flag_bits&1 and stat.S_IFMT(x.external_attr>>16) in (0,stat.S_IFREG)
                 and x.file_size==m["size"] and 0<x.file_size<=(12582912 if x.filename in images else 262144),"Unsafe metadata member")
            raw=z.read(x)
            need(digest(raw)==m["sha256"],"Wrong member digest "+x.filename)
            if x.filename in images:
                import struct
                need(raw.startswith(bytes.fromhex("89504e470d0a1a0a0000000d49484452")) and raw.endswith(bytes.fromhex("0000000049454e44ae426082")) and all(0<n<=4096 for n in struct.unpack(">II",raw[16:24])), "Invalid screenshot")
            result[x.filename]=raw
        return result
def verify_payloads(pin,payloads):
    need(pin.get("schema")==1 and pin.get("status")=="REVIEWED_BOUNDED_QUALIFICATION_NOT_CERTIFICATION","Unexpected qualification schema or scope")
    need(pin["source"]==SOURCE and pin["tree"]==TREE and pin["repository_id"]==1374324372 and pin["owner_id"]==16270479,"Wrong exact frozen product")
    need(set(payloads)=={"model","release","development"} and set(pin["runs"])=={"compiler","model","release","development"},"Missing exact qualification bundle or compiler pin")
    rows={k:members(v,pin["runs"][k]["artifact"],k) for k,v in payloads.items()}
    for k,rr in rows.items():
        r=pin["runs"][k]
        source_key="product" if k=="development" else "source"
        wrapper_key="workflow_commit" if k=="development" else "wrapper"
        lines=rr["provenance.txt"].decode().splitlines()
        for line in (f"{source_key}={SOURCE}",f"{source_key}_tree={TREE}",f"run={r['run']}",f"attempt=1",f"{wrapper_key}={r['wrapper']}"):
            need(line in lines,"Wrong receipt provenance "+k)
    need(rows["development"]["synthetic-screenshot-status.txt"].decode().splitlines()==["captured "+name for name in SHOTS],"Incomplete synthetic screenshot record")
    d=parse(rows["development"]["android-inventory.json"])
    need(d["count"]==d["required_count"]==134 and d["exact"] is True and d["pass"] is True and len(set(d["expected"]))==len(d["expected"])==134 and len(d["observed"])==134 and sorted(x["case"] for x in d["observed"])==sorted(d["expected"]) and all(x["status"]=="pass" for x in d["observed"]),"Development exact inventory not passed")
    need("uk.co.traynor.privategallery.core.guardian.GuardianContextConsent110Test#legacyGrantsCannotSendContextAndEncryptedReceiptsSurviveReconsent" in d["expected"],"Missing encrypted context-consent regression")
    m=parse(rows["model"]["android-inventory.json"])
    wa=parse(rows["model"]["android-whats-up.json"])
    other=parse(rows["model"]["android-other.json"])
    j=parse(rows["model"]["jvm-inventory.json"])
    for obj,n in ((m,32),(wa,5),(other,27),(j,13)):
        need(obj["count"]==len(obj["cases"])==len(set(obj["cases"]))==n and all(obj[x]==0 for x in ("failures","errors","skipped")),"Wrong exact model-equipped inventory")
    need(sorted(wa["cases"]+other["cases"])==sorted(m["cases"]),"Wrong Android grouping")
    need(all(digest(rows["model"][name])==h for name,h in j["report_sha256"].items()),"Wrong JVM report bytes")
    for name in ("network-scope.txt","network-scope-whats-up.txt","network-scope-other.txt"):
        need(rows["model"][name]==b"fresh emulated device; airplane-mode on; wifi/data off; no API credentials\n","Unexpected model network scope")
    for k in ("model","release"):
        need(rows[k]["cleanup.txt"]==b"runner-local binaries and source inputs disposed\n","Missing cleanup")
    need(rows["model"]["producer-reuse.json"]==rows["release"]["producer-reuse.json"],"Different admitted inputs")
    producer=parse(rows["model"]["producer-reuse.json"])
    need(producer=={
        "scope":"REUSED_EXACT_ADMITTED_INPUTS_ONLY","source":"cc1560b8ff46787f8f60632f7d9f688c79d1099b","wrapper":"5c570b345070c69573f816d20df43357731c2229","run":52520375183,
        "job_id":162488021103,"metadata_id":18150049514,"metadata_sha256":"ede32969499b28334f39a69380e0bf4db975e679d2bb012ee2ead99b4250642c",
        "artifact_id":18151696824,"artifact_sha256":"526161c3d1a198dd4014ffa9e6e1c6ca9a7e8ee9f31acc5f6c482e6ee65618e3",
        "bundle_sha256":"9d87bf7006cd13b20a9574604c7e0010624570d23d4377c5f83878add18a0055","entries":34},"Unexpected exact producer record")
    pre=parse(rows["release"]["unsigned-preflight-auth.json"])
    need(pre["status"]=="prior-certified-authenticated-witness-reused-not-fresh-original-retrieval" and pre["prior_unsigned_run"]==52257416745 and pre["prior_unsigned_artifact"]==18034489013 and pre["prior_unsigned_sha256"]=="2370e603abb34d9ed2ee71da46f50724baf7ff9b865a8fb5a5632ab6877d83a3" and pre["prior_certification_run"]==52283861172 and pre["prior_certification_artifact"]==18053461984 and pre["prior_certification_sha256"]=="1f6b198c1dfef38ba89d55ba11ce5ae8e8aaffeca7ce10c2b49a1904e260aef9","Prior original authenticated manifest witness continuity differs")
    u=parse(rows["release"]["unsigned-package-receipt.json"])
    i=u["identity"]
    need(u["product_commit"]==SOURCE and u["derivative_commit"]=="83df7588081270eef59d59833479049ccfd939bb" and u["apk_retained"] is False and i["signed"] is False and i["package"]=="uk.co.traynor.privategallery" and i["versionCode"]==112 and i["versionName"]=="2.6.9" and i["source_manifest_declarations_checked"]==77 and u["status"]=="unsigned-candidate-verified-not-retained","Wrong unsigned package")
    need(i["expected_manifest_sha256"]=="575ce2b6365d9490811d075cd94865c9504b902e3a948146095889ec455a7eff" and i["merged_manifest_contract_sha256"]=="46308f11dc63d01c32af26389513946c509e6febdef748538b901cfdf726b156","Wrong independent voice and version manifest witness")
    need(u["checks"]==["compile","lint","classpath-and-assets","merged-manifest","unsigned-zip","no-signer","backup-exclusions","pinned-model-and-runtime","Tor-native","OCR-two-64-bit-ABI","16KiB-alignment"],"Unsigned checks incomplete")
    return {"scope":"QUALIFICATION_METADATA_ONLY_NOT_CERTIFICATION","development":{"android_cases":sorted(d["expected"])},"focused":{"android_cases":sorted(m["cases"]),"jvm_cases":sorted(j["cases"])},"release":{"identity":i,"signed":False}}

def authenticate(api,collector,owner,pin):
    raw=PIN.read_bytes()
    need(digest(raw)==PIN_SHA256 and parse(raw)==pin,"Unreviewed frozen qualification pin")
    payloads={}
    for lane,p in pin["runs"].items():
        run=api.get(f"actions/runs/{p['run']}")
        need(run.get("id")==p["run"] and run.get("head_sha")==p["wrapper"] and run.get("head_commit",{}).get("tree_id")==p["wrapper_tree"]
             and run.get("head_branch")==p["branch"] and run.get("event")=="push" and run.get("workflow_id")==p["workflow_id"]
             and collector.evidence.matching_path(run.get("path"),p["workflow"],p["branch"])
             and run.get("run_attempt")==1 and run.get("status")=="completed" and run.get("conclusion")==p["conclusion"]
             and all(owner(run.get(k)) for k in ("actor","triggering_actor"))
             and all(collector.same_repository(run.get(k)) for k in ("repository","head_repository")),"Wrong exact run "+lane)
        registered=api.get(f"actions/workflows/{p['workflow_id']}")
        need(registered.get("id")==p["workflow_id"] and registered.get("path")==p["workflow"] and registered.get("state")=="active","Wrong workflow registration")
        commit=api.get(f"git/commits/{p['wrapper']}")
        need(commit["sha"]==p["wrapper"] and commit["tree"]["sha"]==p["wrapper_tree"]
             and ("parents" not in p or [x["sha"] for x in commit["parents"]]==p["parents"]),"Wrong exact wrapper commit")
        if lane in ("model","release"):
            need("wrapper_delta" in p and bool(p["wrapper_delta"]),"Missing exact wrapper delta")
            diff=api.get(f"compare/{SOURCE}...{p['wrapper']}")
            need(p["parents"]==[SOURCE] and diff["status"]=="ahead" and diff["ahead_by"]==1 and diff["behind_by"]==0
                 and len(diff["files"])==len(p["wrapper_delta"]) and all(not x.get("previous_filename") for x in diff["files"])
                 and {x["filename"]:[x["status"],x["sha"]] for x in diff["files"]}==p["wrapper_delta"],"Unexpected exact wrapper overlay")
        jobs=collector.jobs(api,run,1)["jobs"]
        need(p["conclusion"]=="success" and all(j["conclusion"]=="success" and all(s["conclusion"]=="success" for s in j["steps"]) for j in jobs),"Non-passing prerequisite job or step")
        observed={x["id"]:x for x in jobs}
        need(set(observed)=={x["id"] for x in p["job"]},"Wrong job inventory")
        for j in p["job"]:
            actual=observed[j["id"]]
            need(actual["name"]==j["name"] and actual["conclusion"]==j["conclusion"] and actual["status"]=="completed"
                 and [{"name":x["name"],"conclusion":x["conclusion"]} for x in actual["steps"]]==j["steps"],"Wrong job or step outcome")
        if "artifact" in p:
            a=p["artifact"]
            catalog=collector.pages(api,f"actions/runs/{p['run']}/artifacts","artifacts")
            artifact=collector.artifact_for(catalog,a["name"])
            need(artifact["id"]==a["id"] and artifact["digest"]=="sha256:"+a["sha256"] and artifact["size_in_bytes"]==a["size"],"Wrong artifact pin")
            job=observed[p["artifact"]["producer_job"]]
            payloads[lane]=collector.authenticate_artifact(api,run,job,artifact,a["name"],a["upload"])[0]
    return verify_payloads(pin,payloads)

