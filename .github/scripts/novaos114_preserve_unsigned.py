"""Validate/copy the original unsigned Build 114 CI archive, never build or sign."""
import hashlib
import json
import pathlib
import sys
import zipfile

RUN = 53206736698
JOB = 164766068601
REPO_ID = 1374324372
WORKFLOW = 477173910
OWNER = 16270479
SOURCE = "1bc8af6488ab8e867715de33c0d8501969922a1d"
WRAPPER = "81f302a380be5804d41fc204481e955ec33d2e2c"
TREE = "e27f64fb97d6912316c7a79637f2af66bd610062"
DERIVATIVE = "f9ce03fcc14274cf4a629aae33635d1566b0d175"
PINS = {
    18429700810: ("novaos114-retained-unsigned-apk-attempt-1",224598454,"06529a28c7a2c5711625d36f40e31dff47a5e98efdc8807fba349d351f9eb204"),
    18428878301: ("novaos114-retained-unsigned-metadata-attempt-1",11311,"26ad0bb5102f657a33e97f9f6228371cb5b4ddde0143e37f5427d1cddae29cd0"),
}
APK_SHA = "ce6d9b7ea3477c48c0c5c095fb91bbd4a58fefdfe76dbccc3fe3df2c01da71db"
APK_SIZE = 224598308
RECEIPT_SHA = "542b1671107c444c05e5119ce9b23916cb463dbfa008a6b294b2a7afba2854be"
PRIOR_SHA = "bf1d27474e9dffa7a6c356ebee639b605d96cc394031e8a0d4b98d08d0a193a5"
def require(condition, reason):
    if not condition: raise ValueError(reason)
def digest(data):
    return hashlib.sha256(data).hexdigest()
def digest_file(path):
    with path.open("rb") as f: return hashlib.file_digest(f,"sha256").hexdigest()
def read_json(path):
    return json.loads(path.read_bytes())
def verify_archives(folder):
    for i,(_,size,h) in PINS.items():
        p=folder/f"{i}.zip"
        require(p.is_file() and not p.is_symlink() and p.stat().st_size==size and digest_file(p)==h,"archive identity mismatch")
    with zipfile.ZipFile(folder/"18429700810.zip") as z:
        require(z.namelist()==["unsigned-114.apk"],"unexpected APK archive members")
        i=z.infolist()[0]
        require(i.file_size==APK_SIZE and not i.is_dir(),"wrong APK size")
        with z.open(i) as f: require(hashlib.file_digest(f,"sha256").hexdigest()==APK_SHA,"APK bytes changed")
    with zipfile.ZipFile(folder/"18428878301.zip") as z:
        require(len(z.namelist())==len(set(z.namelist()))==17,"unexpected metadata archive")
        a=z.read("unsigned-package-receipt.json"); b=z.read("prior-unsigned-package-receipt.json")
        require(digest(a)==RECEIPT_SHA and digest(b)==PRIOR_SHA,"receipt changed")
        r,p=json.loads(a),json.loads(b)
        require(r["apk_retained"] is True and p["apk_retained"] is False and r["identity"]["signed"] is False
                and r["identity"]["sha256"]==APK_SHA and r["identity"]["bytes"]==APK_SIZE
                and r["product_commit"]==SOURCE and r["derivative_commit"]==DERIVATIVE
                and dict(r,status=p["status"],apk_retained=False)==p,"receipt identity mismatch")
        require(z.read("cleanup.txt")==b"runner-local binaries and source inputs disposed\n","cleanup missing")
    return {"schema":1,"decision":"PRESERVED_EXACT_UNSIGNED_ARCHIVES","original_run":RUN,"original_job":JOB,
            "original_wrapper":WRAPPER,"original_tree":TREE,"product":SOURCE,"apk_sha256":APK_SHA,
            "apk_bytes":APK_SIZE,"original_archives":{str(i):{"name":n,"bytes":s,"sha256":h} for i,(n,s,h) in PINS.items()},
            "original_receipt_sha256":RECEIPT_SHA,"rebuilt":False,"signed":False}
def verify_hosted(folder):
    run=read_json(folder/"run.json")
    require((run["id"],run["workflow_id"],run["head_sha"],run["head_branch"],run["status"],run["conclusion"],run["run_attempt"],run["event"])==
            (RUN,WORKFLOW,WRAPPER,"diagnostic/novaos114-retained-unsigned-once","completed","success",1,"push"),"original run mismatch")
    require(run["actor"]["id"]==run["triggering_actor"]["id"]==OWNER and run["repository"]["id"]==run["head_repository"]["id"]==REPO_ID,"owner/repository mismatch")
    commit=read_json(folder/"commit.json")
    require(commit["sha"]==WRAPPER and commit["tree"]["sha"]==TREE and [p["sha"] for p in commit["parents"]]==[SOURCE],"original wrapper mismatch")
    job=read_json(folder/"job.json")
    require(job["id"]==JOB and job["run_id"]==RUN and job["head_sha"]==WRAPPER and job["run_attempt"]==1 and job["conclusion"]=="success"
            and job["name"]=="Exact previously verified unsigned package custody","original job mismatch")
    steps={s["name"]:s["conclusion"] for s in job["steps"]}
    for name in ("Admit exact owner push and temporary qualification scope","Verify exact unsigned production-equivalent APK",
                 "Retain exact unsigned APK only (public Actions artifact; separately owner-authorized)",
                 "Dispose of runner-local admitted binaries","Retain exact bounded manifest and JVM text evidence"):
        require(steps.get(name)=="success","missing original successful step")
    catalog=read_json(folder/"catalog.json")
    require(catalog["total_count"]==2 and {x["id"] for x in catalog["artifacts"]}==set(PINS),"wrong original artifact catalog")
    logs=(folder/"job.log").read_text()
    for i,(n,s,h) in PINS.items():
        a=read_json(folder/f"{i}.json")
        require(a["id"]==i and a["name"]==n and a["size_in_bytes"]==s and a["digest"]=="sha256:"+h and a["expired"] is False,"original artifact metadata mismatch")
        w=a["workflow_run"]
        require(w["id"]==RUN and w["head_sha"]==WRAPPER and w["repository_id"]==w["head_repository_id"]==REPO_ID,"original artifact source mismatch")
        require(f"SHA256 digest of uploaded artifact zip is {h}" in logs and
                f"Artifact {n} has been successfully uploaded! Final size is {s} bytes. Artifact ID is {i}" in logs,"original upload receipt missing")
    return verify_archives(folder)
if __name__=="__main__":
    folder=pathlib.Path(sys.argv[1]); result=verify_hosted(folder)
    (folder/"preservation-receipt.json").write_text(json.dumps(result,sort_keys=True,separators=(",",":"))+"\n")
    print(json.dumps(result,sort_keys=True))
