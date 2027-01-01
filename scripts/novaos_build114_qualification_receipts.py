"""Authenticate exact Build 114 qualification metadata. Inactive until independent final pin review.
No certifications, uploads, signing, publication, private credentials or retries.
"""
import hashlib, json, re, stat
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile
import xml.etree.ElementTree as ET

SOURCE="1bc8af6488ab8e867715de33c0d8501969922a1d"
TREE="edc03a40b182d2265e87fd67f1b861004414c3bf"
DERIVATIVE="f9ce03fcc14274cf4a629aae33635d1566b0d175"
PIN=Path("docs/novaos114/certification-staging/qualification-receipts.json")
# Must be replaced only by independently reviewed final pin SHA256 after successful public receipt admission.
PIN_SHA256="70023066957c7383721f105b30b476b79bad1bd56f36fc680f310903dbb888a8"
HASH64=re.compile(r"[a-f0-9]{64}\Z")
HASH40=re.compile(r"[a-f0-9]{40}\Z")
MANIFEST_SHA="8a589eaabc9ff4bc971395d53d6e5d49cd68eb548e6de1dcca2aa5b0628baca5"
MANIFEST_CONTRACT="74f1961ab0770e1226bdb7b6fcfe7ed999ce4bd093c3d6418e6ee6176560b115"
PRODUCER={"scope":"REUSED_EXACT_ADMITTED_INPUTS_ONLY","source":"cc1560b8ff46787f8f60632f7d9f688c79d1099b",
 "wrapper":"5c570b345070c69573f816d20df43357731c2229","run":52520375183,"job_id":162488021103,
 "metadata_id":18150049514,"metadata_sha256":"ede32969499b28334f39a69380e0bf4db975e679d2bb012ee2ead99b4250642c",
 "artifact_id":18151696824,"artifact_sha256":"526161c3d1a198dd4014ffa9e6e1c6ca9a7e8ee9f31acc5f6c482e6ee65618e3",
 "bundle_sha256":"9d87bf7006cd13b20a9574604c7e0010624570d23d4377c5f83878add18a0055","entries":34}
FOCUSED={'model-vault': (34, '2339f852725cf0b648cd0901367de78b3f5dd9acccdb2332b2a828269f3ff4e6'), 'focused-1': (48, '7caec660debb3e3d93abcf9e034a6c934cfc10ff702796be1f71bec217b46a0c'), 'focused-2': (47, '79be53b84c13533034221711c8c0424c61a95454d6f7577d703a707f3ab6e068'), 'focused-3': (48, 'be4d476bd8bb0ad54b20678f375cc392eb92f89756e78b1ffb6c0bb4b56305b2'), 'companion-114': (11, '7206e318f8beeab71b88f773fdec670090cc7ecd28e02ba0a4a4f0f8d897dd72')}
RISK={"prior-shard8-stop":(1,"fc14264137270ad1f20a67f02cded8897e744ccb52392f917b63a8683f897878"),
 "restored-flight":(1,"1aea3a6559c7ba42b7d6966ff1f73ec4ef246b6089c14d62d965ce0e27302193"),
 "failed-revoke":(1,"870cb87e8fb431a373820a45a0683a7311d86350f5588b6623a58d0ab1daef8d")}
FOCUSED_UNION="26e30cf369d6037784b8b464deb643cd9442f4f9437e21fd83f09a8969429997"
RISK_UNION="149f4e2489dfa7b35ba579b6c8fa6724885982c24b90b82b582ca97aa328630f"
RUNS={'compiler': (53195708807, '1bc8af6488ab8e867715de33c0d8501969922a1d', 'edc03a40b182d2265e87fd67f1b861004414c3bf', 'feature/novaos-build114-companion-ai', '.github/workflows/novaos114-development.yml', 476791571), 'model': (53197936789, '8b5fb85af55c65228318eb4bc63a94d38d10687d', '3f54616be1f975b13b34b88ebb030f7157f244f5', 'diagnostic/novaos114-final-focused-model-v4-privacy', '.github/workflows/novaos114-final-focused-model.yml', 477000151), 'risk': (53198825669, '26ef5160f711ff47c2aefd7238cac0a8ee8b90ff', 'fd220a9bba58f34f3a3865e7955fa69b70848040', 'diagnostic/novaos114-pre-shard-risk-v1', '.github/workflows/novaos114-pre-shard-risk.yml', 477120667), 'release': (53198051839, '479ea2bdd1c4d903b13f44fd860887fc1874a41f', '011ab4867452332d106412e7693ae5354b46b450', 'diagnostic/novaos114-public-unsigned-v2-privacy', '.github/workflows/novaos114-public-unsigned.yml', 477078595)}
DELTAS={'model': {'.github/workflows/novaos114-final-focused-model.yml': ['added', '19eb730ed74886a21838ece34f6b6f555c0f21dc'], 'scripts/qualification-producer-pin.json': ['added', 'c92a9751e018ff4d7a261a27463d63e3701e2bcc']}, 'risk': {'.github/workflows/novaos114-pre-shard-risk.yml': ['added', 'cec180c4f2f6a243498c70fb376ed74b8889312f']}, 'release': {'.github/workflows/novaos114-public-unsigned.yml': ['added', 'ee6b5910514278573b70ac85bdc8ac7f32bcc1d4'], 'docs/novaos114/certification-preparation/authenticate_prior_unsigned.py': ['added', '55235c07935475843318b2a5d23fb7637a0adc47'], 'docs/novaos114/certification-preparation/prior-unsigned-pin.json': ['added', 'df528ea3dab13fe5d6ea0fd6cd30f891e78abc60'], 'scripts/qualification-producer-pin.json': ['added', 'c92a9751e018ff4d7a261a27463d63e3701e2bcc'], 'docs/novaos114/certification-preparation/prior-manifest.xml': ['added', '8748449ac00d518032edeee13ce747e3ec163db9']}}
JOB_IDS={'compiler': {'compiler': 164731098266}, 'model': {'companion-114': 164738181434, 'focused-3': 164738181656, 'focused-1': 164738181672, 'model-vault': 164738181685, 'focused-2': 164738181758}, 'risk': {'prior-shard8-stop': 164741025817, 'failed-revoke': 164741026115, 'restored-flight': 164741026146}, 'release': {'release': 164738545975}}
BASE_MEMBERS={"android-inventory.json","android17-sdk.json","android17-sdk-source.properties",
 "app-debug-androidTest.apk.debug-certs.txt","app-debug.apk.debug-certs.txt","debug-apk-sha256.txt",
 "effective-debug-manifest-sha256.txt","network-scope.txt","provenance.txt","version-code.txt","version-name.txt"}
MODEL_MEMBERS=BASE_MEMBERS|{"model-package-receipt.json","producer-reuse.json","runtime-evidence.txt","semantic.json","semantic.python-versions.txt","sensitive.json","sensitive.python-versions.txt"}
JVM_CLASSES=("uk.co.traynor.privategallery.core.brain.PrimaryMemoryDurableOutboxTest","uk.co.traynor.privategallery.home2.NovaNoteLocalExtractTest","uk.co.traynor.privategallery.home2.NovaTaskLocalDurableConsentTest")
JVM_REPORTS={"jvm-TEST-"+cls+".xml" for cls in JVM_CLASSES}
JVM_UNION="b1208ab4b2695d71ed98978a07253f0d552f901f8f0f8a84c67308cbc5784089"
RELEASE_MEMBERS={"provenance.txt","producer-reuse.json","android17-sdk.json","android17-sdk-source.properties","cleanup.txt","unsigned-package-receipt.json","unsigned-preflight-auth.json","runtime-evidence.txt","semantic.json","semantic.python-versions.txt","sensitive.json","sensitive.python-versions.txt","jvm-inventory.json"}|JVM_REPORTS
PRIOR_UNSIGNED={'expected_manifest_sha256': '8a589eaabc9ff4bc971395d53d6e5d49cd68eb548e6de1dcca2aa5b0628baca5', 'prior_artifact': 18395644861, 'prior_contract': '2e8cd1fc0cd9aad556fc4f1e9d3680960ade938e60ce2083590aa2ddf18adc93', 'prior_manifest_sha256': '58c97d3557745f0c439ad42094c5046b623e6fbc9a6fe2ae2a0e08ea44c10850', 'prior_receipt_sha256': '74c285f8c608c1550cbf006ad14d13fe2486a8c4eb39c3a026ab0a7ba4b224bc', 'prior_run': 53124325454, 'scope': 'EXACT_PUBLIC_UNSIGNED_MANIFEST_WITNESS_ONLY', 'source': '1bc8af6488ab8e867715de33c0d8501969922a1d', 'tree': 'edc03a40b182d2265e87fd67f1b861004414c3bf', 'version_only_inputs': True}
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
        need(data.get("scope")=="EXACT_BUILD114_UNSIGNED_PRODUCTION_EQUIVALENT_CANDIDATE_NO_SIGNING_OR_PUBLICATION"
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
    need(rows["network-scope.txt"]==OFFLINE and rows["version-code.txt"]==b"114\n"
         and rows["version-name.txt"]==b"2.6.11-TEST-ONLY\n","Wrong diagnostic offline/version identity")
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
    need(i["signed"] is False and i["package"]=="uk.co.traynor.privategallery" and i["versionCode"]==114
         and i["versionName"]=="2.6.11" and i["source_manifest_declarations_checked"]==77
         and i["expected_manifest_sha256"]==MANIFEST_SHA and i["merged_manifest_contract_sha256"]==MANIFEST_CONTRACT
         and i["native_abis"]==["arm64-v8a","armeabi-v7a","x86","x86_64"] and hash64(i["sha256"])
         and type(i["bytes"]) is int and i["bytes"]>0,"Wrong release manifest, identity or ABI")
    return {"identity":i,"signed":False,"jvm_cases":jvm}

def verify_payloads(pin,payloads):
    need(set(payloads)=={"model","risk","release"} and set(payloads["model"])==set(FOCUSED)
         and set(payloads["risk"])==set(RISK) and set(payloads["release"])=={"release"},"Missing exact qualification artifacts")
    result={}
    for lane,groups,union,count in (("model",FOCUSED,FOCUSED_UNION,188),("risk",RISK,RISK_UNION,3)):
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
         and set(pin["runs"])=={"compiler","model","risk","release"},"Wrong exact Build114 qualification scope")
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
            need(p["branch"]=="diagnostic/novaos114-public-unsigned-v2-privacy" and p["workflow"]==".github/workflows/novaos114-public-unsigned.yml"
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
                expected_name=(f"novaos114-final-focused-model-{group}-metadata" if lane=="model" else f"novaos114-pre-shard-risk-{group}-metadata" if lane=="risk" else "novaos114-public-unsigned-v2-privacy-metadata-attempt-1")
                expected_upload=("Retain exact focused model-equipped text receipts" if lane=="model" else "Retain sanitized affected-path diagnostic receipts" if lane=="risk" else "Retain exact bounded manifest and JVM text evidence")
                need(a["name"]==expected_name and a["upload"]==expected_upload,"Wrong expected public artifact name/upload")
                artifact=collector.artifact_for(catalog,a["name"])
                need(artifact["id"]==a["id"] and artifact["digest"]=="sha256:"+a["sha256"] and artifact["size_in_bytes"]==a["size"],"Wrong artifact pin")
                payloads[lane][group]=collector.authenticate_artifact(api,run,observed[a["producer_job"]],artifact,a["name"],a["upload"])[0]
    result=verify_payloads(pin,payloads)
    result["development"]={"compiler_run":53195708807,"focused_jvm_step":"success","exact_prior_model_focused_jvm_cases":len(result["focused"]["jvm_cases"])}
    return result

