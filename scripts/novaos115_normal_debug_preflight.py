"""Normal-debug discovery and focused result gates. No certification authority."""
import hashlib, json, os, re, sys, xml.etree.ElementTree as ET
from pathlib import Path

HEX40 = re.compile(r"[a-f0-9]{40}")
HEX64 = re.compile(r"[a-f0-9]{64}")
BRANCH = "refs/heads/diagnostic/novaos115-model-prequalification-v1"
REPO = "traynor1987/Private-gallery-"
CASE = re.compile(r"uk\.co\.traynor\.privategallery\.[A-Za-z0-9_.$]+#[A-Za-z0-9_.$]+")
HISTORICAL_PLAN = "a47ea96f9d2051de46a9ba9504be947d3bad802fc798bcbfe051584918ca651f"

def need(ok, msg):
    if not ok: raise ValueError(msg)

def unique(items):
    d={}
    for k,v in items:
        need(k not in d, "Duplicate JSON key")
        d[k]=v
    return d

def read(path):
    return json.loads(Path(path).read_bytes(), object_pairs_hook=unique)

def hash_file(path):
    with Path(path).open("rb") as f:
        return hashlib.file_digest(f,"sha256").hexdigest()

def identity_list(values, android=False):
    need(type(values) is list and values and all(type(v) is str and v.count("#")==1 and all(v.split("#")) for v in values), "Invalid test identity")
    need(values==sorted(set(values)), "Unsorted or duplicate identities")
    if android:
        need(all(CASE.fullmatch(v) for v in values), "Invalid Android method identity")
    return set(values)

def check_review(historical, review, source, tree):
    need(HEX40.fullmatch(source) and HEX40.fullmatch(tree),"Invalid product identity")
    need(historical["scope"]=="HISTORICAL_114_COMPILED_CASES_ONLY" and historical["plan_sha256"]==HISTORICAL_PLAN,"Wrong historical continuity")
    olda=identity_list(historical["android"],True); oldj=identity_list(historical["jvm"])
    isolated=identity_list(historical["excluded_focused_android"],True)
    need(len(olda)==1743 and len(oldj)==1404 and isolated<=olda,"Wrong historical inventory")
    need(set(review)=={"scope","source","tree","draft_required_android","focused_android"} and review["scope"]=="REVIEWED_SYNTHETIC_DIAGNOSTIC_SELECTION_NOT_CERTIFICATION" and (review["source"],review["tree"])==(source,tree),"Wrong reviewed focused selection")
    required=identity_list(review["draft_required_android"],True)
    focused=identity_list(review["focused_android"],True)
    need(not (focused&isolated),"Dedicated or standalone historical case cannot enter synthetic focused lane")
    return olda,oldj,required,focused

def transcript_cases(text):
    # Same AndroidJUnitRunner terminal status contract as the historical plan,
    # plus terminal/start equality and rejection of ignored/failure statuses.
    seen=set(); ended=set(); status={}; final=[]
    for line in text.splitlines():
        if line.startswith("INSTRUMENTATION_STATUS: "):
            k,sep,v=line.removeprefix("INSTRUMENTATION_STATUS: ").partition("=")
            need(sep and k not in status, "Malformed instrumentation status")
            status[k]=v
        elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            code=line.removeprefix("INSTRUMENTATION_STATUS_CODE: ")
            need(code in {"1","0"},"Failed/ignored/skipped instrumentation status")
            case=status.get("class","")+"#"+status.get("test","")
            need(CASE.fullmatch(case),"Invalid instrumentation case")
            target=seen if code=="1" else ended
            need(case not in target,"Duplicate instrumentation case")
            if code=="0": need(case in seen,"Unstarted result")
            target.add(case);status={}
        elif line.startswith("INSTRUMENTATION_CODE: "):
            final.append(line)
    need(seen and seen==ended and final==["INSTRUMENTATION_CODE: -1"],"Incomplete instrumentation")
    need(re.search(rf"(?m)^OK \({len(seen)} tests?\)\s*$",text),"Wrong exact instrumentation count")
    return seen

def jvm_cases(root):
    result=set()
    for p in sorted(Path(root).rglob("TEST-*.xml")):
        raw=p.read_bytes()
        need(b"<!DOCTYPE" not in raw.upper() and b"<!ENTITY" not in raw.upper(),"Unsafe XML")
        x=ET.fromstring(raw); cases=x.findall("testcase")
        need(x.tag=="testsuite" and int(x.attrib["tests"])==len(cases) and all(int(x.attrib[k])==0 for k in ("failures","errors","skipped")),"Nonpassing JVM suite")
        for c in cases:
            name=c.attrib["classname"]+"#"+c.attrib["name"]
            need(name not in result and not any(t.tag in ("failure","error","skipped") for t in c.iter()),"Duplicate or nonpassing JVM case")
            result.add(name)
    need(result,"No JVM results")
    return result

def write(path,data):
    Path(path).write_text(json.dumps(data,sort_keys=True)+"\n")

def main():
    op,review_path,historical_path,out,source,tree,*args=sys.argv[1:]
    need(hash_file(historical_path)=="5ca98a182afd2687ef49689ca64edd62b4704e2915f860d07e820b6fce73c5e6", "Historical continuity bytes changed")
    review=read(review_path); history=read(historical_path)
    olda,oldj,required,focused=check_review(history,review,source,tree)
    if op=="review":
        print(",".join(sorted(focused))); return
    if op=="jvm":
        j=jvm_cases(args[0]);need(oldj<=j,"Historical JVM case omitted")
        write(out,{"scope":"NORMAL_DEBUG_JVM_PASS_ONLY_NOT_CERTIFICATION","cases":sorted(j),"count":len(j),"historical_count":len(oldj),"historical_missing":[]}); return
    if op=="android":
        discovered=transcript_cases(Path(args[0]).read_text())
        need(olda|required|focused<=discovered,"Historical, required or focused case missing from normal debug APK")
        write(out,{"scope":"NORMAL_DEBUG_DISCOVERY_ONLY_NOT_TEST_PASS_OR_CERTIFICATION","cases":sorted(discovered),"count":len(discovered),"historical_count":len(olda),"historical_missing":[],"draft_additions_missing":[],"pass":True});return
    if op=="focused":
        observed=set()
        for path in args:
            cases=transcript_cases(Path(path).read_text())
            need(len(cases)==1 and not (cases & observed),"Focused case not unique or isolated")
            observed.update(cases)
        need(focused==observed,"Focused results differ from reviewed selection")
        write(out,{"scope":"NORMAL_DEBUG_MODEL_EQUIPPED_SYNTHETIC_FOCUSED_ONLY_NOT_CERTIFICATION","expected":sorted(focused),"observed":[{"case":x,"status":"pass"} for x in sorted(observed)],"count":len(observed),"pass":True});return
    raise ValueError("Unknown operation")
if __name__=="__main__":main()
