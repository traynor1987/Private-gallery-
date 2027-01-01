"""Authenticate exact Build 113 qualification metadata. Inactive until independent final pin review.
No certifications, uploads, signing, publication, private credentials or retries.
"""
import hashlib, json, re, stat
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile
import xml.etree.ElementTree as ET

SOURCE="13d4b78edb06244cdb654b8061a9ac16323f5fd9"
TREE="29cda9f4fa685f9a3411fb7c51c04c6de0e3140f"
DERIVATIVE="41ce23193bad8fbbedabee5488c9a57ae340312c"
PIN=Path("docs/novaos113/certification-staging/qualification-receipts.json")
# Must be replaced only by independently reviewed final pin SHA256 after successful public receipt admission.
PIN_SHA256="f3160d234b64876a2ee1512eb7ccf3d3413c51fbecb7713828f53038fa814f07"
HASH64=re.compile(r"[a-f0-9]{64}\Z")
HASH40=re.compile(r"[a-f0-9]{40}\Z")
MANIFEST_SHA="58c97d3557745f0c439ad42094c5046b623e6fbc9a6fe2ae2a0e08ea44c10850"
MANIFEST_CONTRACT="2e8cd1fc0cd9aad556fc4f1e9d3680960ade938e60ce2083590aa2ddf18adc93"
PRODUCER={"scope":"REUSED_EXACT_ADMITTED_INPUTS_ONLY","source":"cc1560b8ff46787f8f60632f7d9f688c79d1099b",
 "wrapper":"5c570b345070c69573f816d20df43357731c2229","run":52520375183,"job_id":162488021103,
 "metadata_id":18150049514,"metadata_sha256":"ede32969499b28334f39a69380e0bf4db975e679d2bb012ee2ead99b4250642c",
 "artifact_id":18151696824,"artifact_sha256":"526161c3d1a198dd4014ffa9e6e1c6ca9a7e8ee9f31acc5f6c482e6ee65618e3",
 "bundle_sha256":"9d87bf7006cd13b20a9574604c7e0010624570d23d4377c5f83878add18a0055","entries":34}
FOCUSED={
 "model-vault":(34,"2339f852725cf0b648cd0901367de78b3f5dd9acccdb2332b2a828269f3ff4e6"),
 "focused-1":(48,"7caec660debb3e3d93abcf9e034a6c934cfc10ff702796be1f71bec217b46a0c"),
 "focused-2":(47,"79be53b84c13533034221711c8c0424c61a95454d6f7577d703a707f3ab6e068"),
 "focused-3":(48,"be4d476bd8bb0ad54b20678f375cc392eb92f89756e78b1ffb6c0bb4b56305b2")}
RISK={"prior-shard8-stop":(1,"fc14264137270ad1f20a67f02cded8897e744ccb52392f917b63a8683f897878"),
 "restored-flight":(1,"1aea3a6559c7ba42b7d6966ff1f73ec4ef246b6089c14d62d965ce0e27302193"),
 "failed-revoke":(1,"870cb87e8fb431a373820a45a0683a7311d86350f5588b6623a58d0ab1daef8d")}
FOCUSED_UNION="5eccd58c3b10d29d818cfce36f515f47e85bcf87bcc8fa89a6893aba74323e11"
RISK_UNION="149f4e2489dfa7b35ba579b6c8fa6724885982c24b90b82b582ca97aa328630f"
RUNS={
 "compiler":(53054905389,SOURCE,TREE,"build-113-stability",".github/workflows/novaos113-development.yml",476109862),
 "model":(53122209849,"e50fbda75411150727fb3c9104df547ca7cf770a","83e7c429cd07e7a2a33debebdba4aad933d753d5","diagnostic/novaos113-final-focused-model-v1",".github/workflows/novaos113-final-focused-model.yml",476561850),
 # Exact wrapper SHA fixes its tree; final reviewed receipt pin must carry authenticated tree.
 "risk":(53119234754,"090782d7a890a1ae71d5a81843736b5d3536e478","115234beb9eea1cbe93e7deccbe1edfcbe21b48a","diagnostic/novaos113-pre-shard-risk-v1",".github/workflows/novaos113-pre-shard-risk.yml",476542097),
 "release":(53124325454,"6aa291e27692a7a182ff59a36deb9dec6f3b7d7f","c261927b301d57ff63f28b7b808e8d09f61d494c","diagnostic/novaos113-public-unsigned-v1",".github/workflows/novaos113-public-unsigned.yml",476576006)}
DELTAS={
 "model":{".github/workflows/novaos113-final-focused-model.yml":["added","bbd97e6b98d86e49828e4ac63bba1f4a572a9ce4"],
          "scripts/qualification-producer-pin.json":["added","c92a9751e018ff4d7a261a27463d63e3701e2bcc"]},
 "risk":{".github/workflows/novaos113-pre-shard-risk.yml":["added","e3ef08ae6ed331484f2a89f3e5740e84dbed96d1"]},
 "release":{".github/workflows/novaos113-public-unsigned.yml":["added","6db2400266e36539ebd2ad727fcfac605f5d8c7f"],
 "docs/novaos113/certification-preparation/authenticate_prior_unsigned.py":["added","67fc3402346954f2749c2cc97e84bc6987e726f2"],
 "docs/novaos113/certification-preparation/prior-unsigned-pin.json":["added","a1ab8dcfa4e000416ea774b4fa61c1f36d75c8e1"],
 "scripts/qualification-producer-pin.json":["added","c92a9751e018ff4d7a261a27463d63e3701e2bcc"]}}
JOB_IDS={"compiler":{"compiler":164285808773},"model":{"focused-1":164499826847,"focused-2":164499827205,"focused-3":164499827093,"model-vault":164499827148},
         "risk":{"failed-revoke":164490484906,"restored-flight":164490485114,"prior-shard8-stop":164490485269},"release":{"release":164506452751}}
BASE_MEMBERS={"android-inventory.json","android17-sdk.json","android17-sdk-source.properties",
 "app-debug-androidTest.apk.debug-certs.txt","app-debug.apk.debug-certs.txt","debug-apk-sha256.txt",
 "effective-debug-manifest-sha256.txt","network-scope.txt","provenance.txt","version-code.txt","version-name.txt"}
MODEL_MEMBERS=BASE_MEMBERS|{"model-package-receipt.json","producer-reuse.json","runtime-evidence.txt","semantic.json","semantic.python-versions.txt","sensitive.json","sensitive.python-versions.txt"}
JVM_CLASSES=("uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest","uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest")
JVM_REPORTS={"jvm-TEST-"+cls+".xml" for cls in JVM_CLASSES}
JVM_UNION="b1208ab4b2695d71ed98978a07253f0d552f901f8f0f8a84c67308cbc5784089"
RELEASE_MEMBERS={"provenance.txt","producer-reuse.json","android17-sdk.json","android17-sdk-source.properties","cleanup.txt","unsigned-package-receipt.json","unsigned-preflight-auth.json","runtime-evidence.txt","semantic.json","semantic.python-versions.txt","sensitive.json","sensitive.python-versions.txt","jvm-inventory.json"}|JVM_REPORTS
PRIOR_UNSIGNED={"prior_run":52546597804,"prior_artifact":18155924349,"prior_receipt_sha256":"69702e19ee28d7c3b8f83e3a656945b2639ca7e4b4f79e1c99dc018b7e4345c3","prior_contract":"46308f11dc63d01c32af26389513946c509e6febdef748538b901cfdf726b156","prior_manifest_sha256":"575ce2b6365d9490811d075cd94865c9504b902e3a948146095889ec455a7eff","expected_manifest_sha256":MANIFEST_SHA,"scope":"EXACT_PUBLIC_UNSIGNED_MANIFEST_WITNESS_ONLY","source":SOURCE,"tree":TREE,"version_only_inputs":True}
CHECKS=["compile","lint","classpath-and-assets","merged-manifest","unsigned-zip","no-signer","backup-exclusions","pinned-model-and-runtime","Tor-native","OCR-two-64-bit-ABI","16KiB-alignment"]
AAR_SHA="8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e"
MODEL_PACKAGE_CONTRACT="da600ee62dba9b6a81479bf89d70d38f0a8a23da8107e242537a3e8bf17293f6"
OFFLINE=b"fresh emulated device; airplane-mode on; WiFi disabled; no active default network or IPv4/IPv6 default routes; no API credentials\n"

def need(condition,message):
    if not condition: raise ValueError(message)
def digest(raw): return hashlib.sha256(raw).hexdigest()
def canonical(value): return digest(json.dumps(value,sort_keys=True,separators=(",",":")).encode())
def unique(pairs):
    result={}
    for k,v in pairs:
        need(k not in result,"Duplicate JSON key")
        result[k]=v
    return result
def parse(raw): return json.loads(raw,object_pairs_hook=unique)
def hash64(value): return isinstance(value,str) and HASH64.fullmatch(value)
def hash40(value): return isinstance(value,str) and HASH40.fullmatch(value)

def members(payload, record, lane):
    need(type(payload) is bytes and 0<len(payload)==record["size"]<=4*1024*1024 and digest(payload)==record["sha256"],"Wrong exact receipt bytes")
    expected=record["members"]
    with ZipFile(BytesIO(payload)) as z:
        entries=z.infolist()
        names={e.filename for e in entries}
        need(len(entries)==len(expected)==len(names) and names==set(expected),"Wrong exact receipt member inventory")
        if lane=="release":
            need(names==RELEASE_MEMBERS,"Unexpected exact public release receipt names")
        else:
            need(names==(MODEL_MEMBERS if lane=="model" else BASE_MEMBERS),"Unexpected diagnostic receipt members")
        need(sum(x.file_size for x in entries)<=4*1024*1024,"Oversized metadata bundle")
        result={}
        for x in entries:
            m=expected[x.filename]
            need(not x.is_dir() and not x.flag_bits&1 and stat.S_IFMT(x.external_attr>>16) in (0,stat.S_IFREG)
                 and x.file_size==m["size"] and 0<x.file_size<=262144 and hash64(m["sha256"]),"Unsafe metadata member")
            raw=z.read(x)
            need(digest(raw)==m["sha256"] and b"\x00" not in raw,"Unexpected binary or changed metadata "+x.filename)
            raw.decode("utf-8",errors="strict")
            result[x.filename]=raw
        return result

def provenance(rows, run, lane):
    lines=rows["provenance.txt"].decode().splitlines()
    data={}
    for line in lines:
        key,sep,value=line.partition("=")
        if sep:
            need(key not in data,"Duplicate provenance key")
            data[key]=value
    if lane=="release":
        # Existing release wrapper uses source/source_tree/wrapper. Reviewed pin binds exact receipt schema.
        need(data.get("scope")=="EXACT_BUILD113_UNSIGNED_PRODUCTION_EQUIVALENT_CANDIDATE_NO_SIGNING_OR_PUBLICATION"
             and data.get("source")==SOURCE and data.get("source_tree")==TREE and data.get("wrapper")==run["wrapper"]
             and data.get("derivative")==DERIVATIVE,"Wrong exact release provenance")
    else:
        scope=("PUBLIC_ADMITTED_MODEL_EQUIPPED_FOCUSED_DIAGNOSTIC_ONLY" if lane=="model"
               else "SOURCE_ONLY_DEBUG_DIAGNOSTIC_NO_MODEL_RELEASE_CERTIFICATION")
        need(data.get("scope")==scope and data.get("product")==SOURCE and data.get("product_tree")==TREE
             and data.get("workflow_commit")==run["wrapper"],"Wrong exact diagnostic provenance")
    need(data.get("run")==str(run["run"]) and data.get("attempt")=="1","Wrong receipt run/attempt")

def verify_android(rows,group,run,lane):
    provenance(rows,run,lane)
    d=parse(rows["android-inventory.json"])
    expected=d["expected"]; observed=d["observed"]
    n,h=(FOCUSED if lane=="model" else RISK)[group]
    scope="PUBLIC_ADMITTED_MODEL_EQUIPPED_FOCUSED_DIAGNOSTIC_ONLY" if lane=="model" else "SYNTHETIC_DEBUG_DIAGNOSTIC_ONLY"
    need(d["scope"]==scope and d["count"]==d["required_count"]==n and d["exact"] is True and d["pass"] is True
         and len(expected)==len(set(expected))==len(observed)==n and expected==sorted(expected)
         and canonical(expected)==h and [x["case"] for x in observed]==expected
         and all(x["status"]=="pass" and set(x)=={"case","status"} for x in observed),"Wrong exact passing Android inventory "+group)
    need(rows["network-scope.txt"]==OFFLINE and rows["version-code.txt"]==b"113\n"
         and rows["version-name.txt"]==b"2.6.10-TEST-ONLY\n","Wrong diagnostic offline/version identity")
    sdk=parse(rows["android17-sdk.json"])
    need(sdk["api_level"]==37 and sdk["minor_api_level"]==1 and sdk["reported_api_level"]=="37.1"
         and sdk["platform"]=="android-37.1" and sdk["preview"] is False
         and sdk["metadata_sha256"]==digest(rows["android17-sdk-source.properties"]),"Wrong pinned Android SDK")
    checks={}
    for line in rows["debug-apk-sha256.txt"].decode().splitlines():
        sha,path=line.split("  ",1);need(hash64(sha) and path not in checks,"Malformed debug hash");checks[path]=sha
    need(set(checks)=={"app/build/outputs/apk/debug/app-debug.apk","app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"},"Wrong debug package inventory")
    for name in ("app-debug.apk.debug-certs.txt","app-debug-androidTest.apk.debug-certs.txt"):
        need(b"CN=Android Debug" in rows[name],"Wrong diagnostic signing identity")
    if lane=="model":
        need(parse(rows["producer-reuse.json"])==PRODUCER,"Wrong exact admitted producer")
        package=parse(rows["model-package-receipt.json"])
        need(package.pop("apk_sha256")==checks["app/build/outputs/apk/debug/app-debug.apk"] and package.get("aar_sha256")==AAR_SHA
             and canonical(package)==MODEL_PACKAGE_CONTRACT,"Wrong exact model/native package inventory")
    return expected

def verify_jvm(rows):
    report=parse(rows["jvm-inventory.json"])
    expected=report["cases"]; hashes=report["report_sha256"]
    need(report["count"]==len(expected)==len(set(expected))==13 and expected==sorted(expected) and canonical(expected)==JVM_UNION
         and all(report[k]==0 for k in ("failures","errors","skipped")) and set(hashes)==JVM_REPORTS,"Wrong exact model-focused JVM inventory")
    found=[]
    for cls in JVM_CLASSES:
        name="jvm-TEST-"+cls+".xml";raw=rows[name]
        need(digest(raw)==hashes[name] and b"<!DOCTYPE" not in raw.upper() and b"<!ENTITY" not in raw.upper(),"Wrong bounded JVM report bytes")
        suite=ET.fromstring(raw);cases=suite.findall("testcase")
        need(suite.tag=="testsuite" and suite.get("name")==cls and suite.get("tests")==str(len(cases))
             and all(suite.get(k)=="0" for k in ("failures","errors","skipped")),"Nonpassing JVM suite")
        need(not any(x.tag in ("failure","error","skipped") for x in suite.iter())
             and not any((x.text or "").strip() for tag in ("system-out","system-err") for x in suite.iter(tag)),"Unexpected JVM outcome or output")
        for case in cases:
            need(case.get("classname")==cls and case.get("name"),"Wrong JVM case identity")
            found.append(cls+"#"+case.get("name"))
    need(sorted(found)==expected,"Wrong XML exact JVM case inventory")
    return expected

def verify_release(rows,run):
    provenance(rows,run,"release")
    need(parse(rows["producer-reuse.json"])==PRODUCER,"Wrong release input producer")
    need(parse(rows["unsigned-preflight-auth.json"])==PRIOR_UNSIGNED,"Wrong exact prior authenticated manifest witness")
    sdk=parse(rows["android17-sdk.json"])
    need(sdk["api_level"]==37 and sdk["minor_api_level"]==1 and sdk["reported_api_level"]=="37.1" and sdk["preview"] is False
         and sdk["platform"]=="android-37.1" and sdk["metadata_sha256"]==digest(rows["android17-sdk-source.properties"]),"Wrong release Android SDK")
    jvm=verify_jvm(rows)
    need(rows["cleanup.txt"]==b"runner-local binaries and source inputs disposed\n","Release cleanup not proven")
    u=parse(rows["unsigned-package-receipt.json"]);i=u["identity"]
    need(u["status"]=="unsigned-candidate-verified-not-retained" and u["product_commit"]==SOURCE
         and u["derivative_commit"]==DERIVATIVE and u["apk_retained"] is False
         and u["checks"]==CHECKS and u["runtime_aar_sha256"]==AAR_SHA,"Incomplete unsigned package verification")
    need(i["signed"] is False and i["package"]=="uk.co.traynor.privategallery" and i["versionCode"]==113
         and i["versionName"]=="2.6.10" and i["source_manifest_declarations_checked"]==77
         and i["expected_manifest_sha256"]==MANIFEST_SHA and i["merged_manifest_contract_sha256"]==MANIFEST_CONTRACT
         and i["native_abis"]==["arm64-v8a","armeabi-v7a","x86","x86_64"] and hash64(i["sha256"])
         and type(i["bytes"]) is int and i["bytes"]>0,"Wrong release manifest, identity or ABI")
    return {"identity":i,"signed":False,"jvm_cases":jvm}

def verify_payloads(pin,payloads):
    need(set(payloads)=={"model","risk","release"} and set(payloads["model"])==set(FOCUSED)
         and set(payloads["risk"])==set(RISK) and set(payloads["release"])=={"release"},"Missing exact qualification artifacts")
    result={}
    for lane,groups,union,count in (("model",FOCUSED,FOCUSED_UNION,177),("risk",RISK,RISK_UNION,3)):
        expected=[]
        for group in groups:
            run=pin["runs"][lane];record=run["artifacts"][group]
            expected+=verify_android(members(payloads[lane][group],record,lane),group,run,lane)
        need(len(expected)==len(set(expected))==count and canonical(sorted(expected))==union,"Combined qualification case inventory differs")
        result["focused" if lane=="model" else "risk"]={"android_cases":sorted(expected)}
    run=pin["runs"]["release"]
    result["release"]=verify_release(members(payloads["release"]["release"],run["artifacts"]["release"],"release"),run)
    result["focused"]["jvm_cases"]=result["release"]["jvm_cases"]
    result["scope"]="QUALIFICATION_METADATA_ONLY_NOT_CERTIFICATION"
    return result

def authenticate(api,collector,owner,pin,*,reviewed_pin_sha256,raw=None):
    raw=PIN.read_bytes() if raw is None else raw
    need(hash64(PIN_SHA256) and reviewed_pin_sha256==PIN_SHA256==digest(raw) and parse(raw)==pin,"Pending independent exact qualification pin review")
    need(pin["schema"]==1 and pin["status"]=="REVIEWED_BOUNDED_QUALIFICATION_NOT_CERTIFICATION"
         and pin["source"]==SOURCE and pin["tree"]==TREE and pin["repository_id"]==1374324372 and pin["owner_id"]==16270479
         and set(pin["runs"])=={"compiler","model","risk","release"},"Wrong exact Build113 qualification scope")
    payloads={}
    for lane,p in pin["runs"].items():
        need(p["attempt"]==1 and p["conclusion"]=="success" and hash40(p["wrapper"]) and hash40(p["wrapper_tree"]),"Unexpected reviewed run pin")
        if lane in RUNS:
            run_id,wrapper,tree,branch,workflow,workflow_id=RUNS[lane]
            need((p["run"],p["wrapper"],p["branch"],p["workflow"],p["workflow_id"])==(run_id,wrapper,branch,workflow,workflow_id)
                 and (tree is None or p["wrapper_tree"]==tree),"Known exact prerequisite run changed")
        else:
            # Mandatory public equivalent. This branch and wrapper delta are pinned only after independent review;
            # never allow a private archive token, private receipt, disconnected self-attestation or generic previous build.
            need(p["branch"]=="diagnostic/novaos113-public-unsigned-v1" and p["workflow"]==".github/workflows/novaos113-public-unsigned.yml"
                 and p["parents"]==[SOURCE] and p["wrapper_delta"]==DELTAS["release"],"Wrong public unsigned qualification wrapper")
        run=collector.owner_run(api,p["run"],p["wrapper"],p["wrapper_tree"],p["branch"],p["workflow"],completed=True)
        need(run["workflow_id"]==p["workflow_id"] and run["run_attempt"]==1 and all(owner(run.get(k)) for k in ("actor","triggering_actor")),"Wrong owner run")
        commit=api.get(f"git/commits/{p['wrapper']}")
        need(commit["sha"]==p["wrapper"] and commit["tree"]["sha"]==p["wrapper_tree"]
             and [x["sha"] for x in commit["parents"]]==p["parents"],"Wrong immutable reviewed wrapper commit")
        if lane!="compiler":
            if lane in DELTAS:
                need(p["parents"]==[SOURCE] and p["wrapper_delta"]==DELTAS[lane],"Wrong reviewed known wrapper overlay")
            diff=api.get(f"compare/{p['parents'][0]}...{p['wrapper']}")
            need(diff["status"]=="ahead" and diff["ahead_by"]==1 and diff["behind_by"]==0
                 and len(diff["files"])==len(p["wrapper_delta"]) and all(not x.get("previous_filename") for x in diff["files"])
                 and {x["filename"]:[x["status"],x["sha"]] for x in diff["files"]}==p["wrapper_delta"],"Unexpected exact qualification wrapper delta")
        actual_jobs=collector.jobs(api,run,1)["jobs"]
        observed={x["id"]:x for x in actual_jobs}
        expected_jobs=p["jobs"]
        if lane in JOB_IDS:
            need({k:x["id"] for k,x in expected_jobs.items()}==JOB_IDS[lane],"Known exact job IDs changed")
        else:
            need(set(expected_jobs)=={"release"},"Wrong release job count")
        need(len(actual_jobs)==len(observed)==len(expected_jobs) and set(observed)=={x["id"] for x in expected_jobs.values()},"Wrong exact job inventory")
        for group,j in expected_jobs.items():
            actual=observed[j["id"]]
            need(actual["name"]==j["name"] and actual["status"]=="completed" and actual["conclusion"]==j["conclusion"]=="success"
                 and all(s["status"]=="completed" and s["conclusion"]=="success" for s in actual["steps"])
                 and [{"name":s["name"],"conclusion":s["conclusion"]} for s in actual["steps"]]==j["steps"],"Wrong exact job/step outcomes")
        catalog=collector.pages(api,f"actions/runs/{p['run']}/artifacts","artifacts")
        artifacts=p["artifacts"]
        need(set(artifacts)==(set(expected_jobs) if lane!="compiler" else set())
             and {a["name"] for a in catalog["artifacts"]}=={a["name"] for a in artifacts.values()}
             and len(catalog["artifacts"])==len(artifacts),"Wrong exact artifact inventory")
        if lane!="compiler":
            payloads[lane]={}
            for group,a in artifacts.items():
                need(a["producer_job"]==expected_jobs[group]["id"],"Wrong artifact producer lane")
                expected_name=(f"novaos113-final-focused-model-{group}-metadata" if lane=="model" else f"novaos113-pre-shard-risk-{group}-metadata" if lane=="risk" else "novaos113-public-unsigned-v1-metadata-attempt-1")
                expected_upload=("Retain exact focused model-equipped text receipts" if lane=="model" else "Retain sanitized affected-path diagnostic receipts" if lane=="risk" else "Retain exact bounded manifest and JVM text evidence")
                need(a["name"]==expected_name and a["upload"]==expected_upload,"Wrong expected public artifact name/upload")
                artifact=collector.artifact_for(catalog,a["name"])
                need(artifact["id"]==a["id"] and artifact["digest"]=="sha256:"+a["sha256"] and artifact["size_in_bytes"]==a["size"],"Wrong artifact pin")
                payloads[lane][group]=collector.authenticate_artifact(api,run,observed[a["producer_job"]],artifact,a["name"],a["upload"])[0]
    result=verify_payloads(pin,payloads)
    result["development"]={"compiler_run":53054905389,"focused_jvm_step":"success","exact_prior_model_focused_jvm_cases":len(result["focused"]["jvm_cases"])}
    return result
