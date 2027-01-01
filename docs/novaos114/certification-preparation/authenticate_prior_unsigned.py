"""Reauthenticate certified Build 113 unsigned receipt and derive exact Build 114 manifest."""
import hashlib, json, os, subprocess, sys
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile
import xml.etree.ElementTree as ET
from collect_novaos_whats_up_pr_first import GitHub
import collect_novaos_security_shards as c
from novaos_release_dispatch import owner

P113="13d4b78edb06244cdb654b8061a9ac16323f5fd9"
T113="29cda9f4fa685f9a3411fb7c51c04c6de0e3140f"
P114="1bc8af6488ab8e867715de33c0d8501969922a1d"
T114="edc03a40b182d2265e87fd67f1b861004414c3bf"
OLD_SHA="58c97d3557745f0c439ad42094c5046b623e6fbc9a6fe2ae2a0e08ea44c10850"
NEW_SHA="8a589eaabc9ff4bc971395d53d6e5d49cd68eb548e6de1dcca2aa5b0628baca5"
OLD_CONTRACT="2e8cd1fc0cd9aad556fc4f1e9d3680960ade938e60ce2083590aa2ddf18adc93"
def need(ok,why):
    if not ok: raise ValueError(why)
def sha(raw): return hashlib.sha256(raw).hexdigest()
def git(*args): return subprocess.check_output(["git",*args])
def unique(pairs):
    d={}
    for k,v in pairs:
        need(k not in d,"Duplicate JSON key")
        d[k]=v
    return d
def parse(raw):return json.loads(raw,object_pairs_hook=unique)
def canonical_node(node):
    return (node.tag,sorted(node.attrib.items()),(node.text or "").strip(),sorted((canonical_node(child) for child in node),key=repr))
def replace_once(raw, pairs):
    for old,new in pairs:
        need(raw.count(old)==1,"Unexpected version witness field")
        raw=raw.replace(old,new)
    return raw
def derive(prior):
    need(sha(prior)==OLD_SHA and sha(repr(canonical_node(ET.fromstring(prior))).encode())==OLD_CONTRACT,"Wrong adopted certified manifest")
    raw=replace_once(prior,[(b'android:versionCode="113"',b'android:versionCode="114"'),(b'android:versionName="2.6.10"',b'android:versionName="2.6.11"')])
    need(sha(raw)==NEW_SHA,"Wrong Build 114 manifest digest")
    return raw
def authenticate(p):
    api=GitHub(os.environ.pop("GH_TOKEN",""))
    run=c.owner_run(api,p["run"],p["wrapper"],p["wrapper_tree"],p["branch"],p["workflow"],completed=True)
    need(run["workflow_id"]==p["workflow_id"] and run["run_attempt"]==1 and all(owner(run.get(k)) for k in ("actor","triggering_actor")),"Wrong prior owner run")
    commit=api.get(f"git/commits/{p['wrapper']}")
    need(commit["sha"]==p["wrapper"] and commit["tree"]["sha"]==p["wrapper_tree"] and [q["sha"] for q in commit["parents"]]==[P113],"Wrong prior exact wrapper")
    delta=api.get(f"compare/{P113}...{p['wrapper']}")
    need(delta["status"]=="ahead" and delta["ahead_by"]==1 and delta["behind_by"]==0 and len(delta["files"])==len(p["wrapper_delta"]) and all(not x.get("previous_filename") for x in delta["files"]) and {x["filename"]:[x["status"],x["sha"]] for x in delta["files"]}==p["wrapper_delta"],"Wrong prior wrapper overlay")
    jobs=c.jobs(api,run,1)["jobs"]
    need(len(jobs)==1 and len(p["job"])==1,"Wrong prior job inventory")
    j=jobs[0]; expected=p["job"][0]
    need(j["id"]==expected["id"] and j["name"]==expected["name"] and j["status"]=="completed" and j["conclusion"]=="success" and [{"name":x["name"],"conclusion":x["conclusion"]} for x in j["steps"]]==expected["steps"] and all(x["conclusion"]=="success" for x in j["steps"]),"Wrong prior job or steps")
    a=p["artifact"]; art=c.artifact_for(c.pages(api,f"actions/runs/{p['run']}/artifacts","artifacts"),a["name"])
    need(art["id"]==a["id"] and art["digest"]=="sha256:"+a["sha256"] and art["size_in_bytes"]==a["size"] and j["id"]==a["producer_job"],"Wrong prior receipt artifact")
    payload,_=c.authenticate_artifact(api,run,j,art,a["name"],a["upload"])
    with ZipFile(BytesIO(payload)) as z:
        entries=z.infolist()
        need(len(entries)==len(a["members"]) and {x.filename for x in entries}==set(a["members"]),"Unexpected prior receipt ZIP inventory")
        rows={}
        for item in entries:
            pin=a["members"][item.filename]
            need(item.file_size==pin["size"] and item.file_size<=100000,"Wrong prior member size")
            raw=z.read(item);need(sha(raw)==pin["sha256"],"Wrong prior member digest")
            rows[item.filename]=raw
    u=parse(rows["unsigned-package-receipt.json"]);i=u["identity"]
    need(u["status"]=="unsigned-candidate-verified-not-retained" and u["product_commit"]==P113 and u["derivative_commit"]=="41ce23193bad8fbbedabee5488c9a57ae340312c" and u["apk_retained"] is False and i["signed"] is False and i["package"]=="uk.co.traynor.privategallery" and i["versionCode"]==113 and i["versionName"]=="2.6.10" and i["source_manifest_declarations_checked"]==77 and i["expected_manifest_sha256"]==OLD_SHA and i["merged_manifest_contract_sha256"]==OLD_CONTRACT,"Wrong prior manifest receipt")
    need(api.get(f"actions/runs/{p['run']}")==run,"Prior run changed")
    return {"prior_run":p["run"],"prior_artifact":a["id"],"prior_receipt_sha256":a["sha256"],"prior_contract":OLD_CONTRACT,"prior_manifest_sha256":OLD_SHA,"expected_manifest_sha256":NEW_SHA}
def source_delta():
    need(git("rev-parse",P113+"^{tree}").decode().strip()==T113 and git("rev-parse",P114+"^{tree}").decode().strip()==T114,"Wrong exact product trees")
    roadmap="app/src/main/res/raw/discover_roadmap.json"
    expected={"app/build.gradle.kts",roadmap}
    changed=git("diff","--name-only","--no-renames","-z",P113,P114,"--","**/AndroidManifest.xml","**/res/**","**/*.gradle*","gradle/**","gradle.properties").rstrip(b"\0").decode().split("\0")
    need(set(changed)==expected and len(changed)==2,"Unexpected manifest/resource/Gradle changes")
    for path, pairs in [("app/build.gradle.kts",[(b"val novaosVersionCode = 113",b"val novaosVersionCode = 114"),(b'val novaosVersionName = "2.6.10"',b'val novaosVersionName = "2.6.11"')]),(roadmap,[(b'"sourceBuild": 113',b'"sourceBuild": 114'),(b'"targetBuild": 114',b'"targetBuild": 115')])]:
        need(replace_once(git("show",P113+":"+path),pairs)==git("show",P114+":"+path),"Non-version input change: "+path)
    for path,blob in [("app/src/main/AndroidManifest.xml","3686703addaaa4aedb9c29df31614aa6dc3ecf95"),("app/src/release/AndroidManifest.xml","d01566078a0cb85a21982ab856933b58aaa440f3")]:
        need(all(git("rev-parse",source+":"+path).decode().strip()==blob for source in (P113,P114)),"Source manifest changed")
    probe=subprocess.run(["git","grep","-n","-F","discover_roadmap",P114,"--","**/AndroidManifest.xml","**/res/**/*.xml"],capture_output=True)
    need(probe.returncode==1 and probe.stdout==probe.stderr==b"","Roadmap manifest/XML reference or ambiguous scan")
def main():
    pin,expected,evidence=sys.argv[1:]
    p=parse(Path(pin).read_bytes())
    need(p["run"]==53124325454 and p["wrapper"]=="6aa291e27692a7a182ff59a36deb9dec6f3b7d7f" and p["artifact"]["id"]==18395644861,"Wrong prior receipt anchor")
    source_delta()
    receipt=authenticate(p)
    prior=Path(pin).with_name("prior-manifest.xml").read_bytes()
    raw=derive(prior)
    Path(expected).write_bytes(raw)
    receipt.update({"scope":"EXACT_PUBLIC_UNSIGNED_MANIFEST_WITNESS_ONLY","source":P114,"tree":T114,"version_only_inputs":True})
    Path(evidence).write_text(json.dumps(receipt,sort_keys=True)+"\n")
if __name__=="__main__":main()
