"""Authenticate pinned Build109 qualification metadata; never certifies the full suite."""
import hashlib, json, stat
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile
SOURCE="e2033c381704b33d1c08d35113c12cc265153087"
TREE="b92c9226be118fd1a5c0f87f43b4820934f7d712"
PIN=Path("docs/novaos109/certification-staging/qualification-receipts.json")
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
def members(payload, record):
    need(len(payload)==record["size"] and digest(payload)==record["sha256"],"Wrong artifact bytes")
    with ZipFile(BytesIO(payload)) as z:
        entries=z.infolist()
        expected=record["members"]
        need(len(entries)==len(expected) and {x.filename for x in entries}==set(expected),"Wrong exact artifact members")
        need(sum(x.file_size for x in entries)<=4*1024*1024,"Oversized metadata")
        result={}
        for x in entries:
            m=expected[x.filename]
            need(not x.is_dir() and not x.flag_bits&1 and stat.S_IFMT(x.external_attr>>16) in (0,stat.S_IFREG)
                 and x.file_size==m["size"] and 0<x.file_size<=262144,"Unsafe metadata member")
            raw=z.read(x)
            need(digest(raw)==m["sha256"],"Wrong member digest "+x.filename)
            result[x.filename]=raw
        return result
def verify_payloads(pin,payloads):
    runs=pin["runs"]
    need(pin["source"]==SOURCE and pin["tree"]==TREE and pin["repository_id"]==1374324372 and pin["owner_id"]==16270479,"Wrong frozen product")
    need(set(payloads)=={"model","release","focused","recovery"},"Missing qualification artifact")
    rows={k:members(v,runs[k]["artifact"]) for k,v in payloads.items()}
    for k,rr in rows.items():
        r=runs[k]
        text=rr["provenance.txt"].decode()
        # All scopes have an exact source + tree/run/attempt/wrapper header and pinned whole file.
        source_key="product" if k in ("focused","recovery") else "source"
        wrapper_key="workflow_commit" if k in ("focused","recovery") else "wrapper"
        for line in (f"{source_key}={SOURCE}",f"{source_key}_tree={TREE}",f"run={r['run']}",f"attempt=1",f"{wrapper_key}={r['wrapper']}"):
            need(line in text.splitlines(),"Provenance mismatch "+k)
        for name,v in r["artifact"].items():
            if name.endswith(".json"):
                need(parse(rr[name])==v,"Wrong reviewed semantic receipt "+name)
    def inventory(k):
        return parse(rows[k]["android-inventory.json"])
    f,r=inventory("focused"),inventory("recovery")
    for obj,count in ((f,51),(r,3)):
        need(obj["count"]==obj["required_count"]==count and obj["exact"] is True
             and len(obj["expected"])==len(set(obj["expected"]))==count
             and len(obj["observed"])==count and sorted(x["case"] for x in obj["observed"])==sorted(obj["expected"]),"Wrong exact Android case inventory")
    failed={x["case"] for x in f["observed"] if x["status"]=="failure"}
    passed={x["case"] for x in f["observed"] if x["status"]=="pass"}
    need(f["pass"] is False and len(failed)==2 and len(passed)==49 and passed.isdisjoint(failed),"Not the original exact two failures")
    need(r["pass"] is True and set(r["expected"])==failed|{"uk.co.traynor.privategallery.launcher.LauncherHomeLibraryPager73UiTest#coverDockRemainsStationaryDuringAndAfterSwipeAndLibraryScroll"} and set(r["expected"])-failed <= passed and all(x["status"]=="pass" for x in r["observed"]),"Original failures not recovered")
    m=inventory("model")
    wa=parse(rows["model"]["android-whats-up.json"])
    other=parse(rows["model"]["android-other.json"])
    for group,count,whats_up in ((wa,5,True),(other,27,False)):
        need(group["count"]==len(group["cases"])==len(set(group["cases"]))==count and all(group[x]==0 for x in ("failures","errors","skipped")) and all((".WhatsUpLauncherTest#" in c)==whats_up for c in group["cases"]),"Wrong isolated Android group")
    need(sorted(wa["cases"]+other["cases"])==sorted(m["cases"]),"Combined Android inventory differs from isolated groups")
    j=parse(rows["model"]["jvm-inventory.json"])
    for obj,count in ((m,32),(j,13)):
        need(obj["count"]==len(obj["cases"])==len(set(obj["cases"]))==count and all(obj[x]==0 for x in ("failures","errors","skipped")),"Wrong exact model-equipped inventory")
    need(all(digest(rows["model"][name])==h for name,h in j["report_sha256"].items()),"Wrong JVM report bytes")
    for name in ("network-scope.txt","network-scope-whats-up.txt","network-scope-other.txt"):
        need(rows["model"][name]==b"fresh emulated device; airplane-mode on; wifi/data off; no API credentials\n","Unexpected network scope "+name)
    for k in ("model","release"):
        need(rows[k]["cleanup.txt"]==b"runner-local binaries and source inputs disposed\n","Missing cleanup")
    need(rows["model"]["producer-reuse.json"]==rows["release"]["producer-reuse.json"],"Different admitted inputs")
    u=parse(rows["release"]["unsigned-package-receipt.json"])
    need(u["product_commit"]==SOURCE and u["apk_retained"] is False and u["identity"]["signed"] is False
         and u["identity"]["package"]=="uk.co.traynor.privategallery" and u["identity"]["versionCode"]==109
         and u["identity"]["versionName"]=="2.6.6" and u["identity"]["source_manifest_declarations_checked"]==74
         and u["status"]=="unsigned-candidate-verified-not-retained","Wrong unsigned package")
    return {"v4":{"android_cases":sorted(passed|failed),"recovered":sorted(failed)},
            "focused":{"android_cases":sorted(m["cases"]),"jvm_cases":sorted(j["cases"])},
            "release":{"identity":u["identity"],"signed":False}}
def authenticate(api,collector,owner,pin):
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
             and [x["sha"] for x in commit["parents"]]==p["parents"],"Wrong exact wrapper commit")
        if "wrapper_delta" in p:
            diff=api.get(f"compare/{SOURCE}...{p['wrapper']}")
            need(p["parents"]==[SOURCE] and diff["status"]=="ahead" and diff["ahead_by"]==1 and diff["behind_by"]==0
                 and len(diff["files"])==len(p["wrapper_delta"]) and all(not x.get("previous_filename") for x in diff["files"])
                 and {x["filename"]:[x["status"],x["sha"]] for x in diff["files"]}==p["wrapper_delta"],"Unexpected exact wrapper overlay")
        jobs=collector.jobs(api,run,1)["jobs"]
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
            job=observed[p["job"][0]["id"]]
            payloads[lane]=collector.authenticate_artifact(api,run,job,artifact,a["name"],a["upload"])[0]
    return verify_payloads(pin,payloads)
