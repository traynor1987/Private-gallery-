"""Read-only Build 114 release preparation. Never grants signing or publication authority."""
from hashlib import sha256
from pathlib import Path
from zipfile import ZipFile
from io import BytesIO
import json
import sys

PRODUCT = "1bc8af6488ab8e867715de33c0d8501969922a1d"
PRODUCT_TREE = "edc03a40b182d2265e87fd67f1b861004414c3bf"
BASE = "2b6e0e8a4d68f2b69443f93846c271cd0a8cd25d"
BASE_TREE = "29cda9f4fa685f9a3411fb7c51c04c6de0e3140f"
BASE_SHA = "9797e3f10d981994d45b8be49bb3404fe130053726e5d01cc3c3f46318f597fd"
CERT = "94f2bfc6567f26d067d29077111cfd0ce86d38263c642ad115e43365f05b0d17"
APK_SHA = "ce6d9b7ea3477c48c0c5c095fb91bbd4a58fefdfe76dbccc3fe3df2c01da71db"
FIXTURE_SHA = "6fbfffc0a29297405297dbe1c1d07b94305b39bf989269718d38b1305d686268"
PRESERVATION = (53271773365,477590910,"0dae7bd5cfa3783bf695a06c2555e97a5f4b0fee","diagnostic/novaos114-preserve-unsigned-v2",164973830943,18455650701,"novaos114-preserved-exact-unsigned-archives-attempt-1",224611033,"d8e4428a776c091c2a379b5046abd3812158f4ab4103a34b3f4a9ecd75954344")
FIXTURE = (53202435596,477133779,"2dfef0d207780fb63dfb1ff6eef9936c4c7f40b2","diagnostic/novaos114-rehearsal-fixture-v2-once",164752453178,18426409435,"novaos114-rehearsal-fixture-v2-attempt-1",5164049,"99784f38d3bfcc1d27423963c70e4354452ca745edc3ae51967e9c7567251d9b")
CERTIFICATION = (53202161987,447771784,"21673410713545e068c05b38a77b00d8d894bd90","review/novaos-build114-certified-security-v1")
PASSING = {
 1:(18429725461,"97d1e5dd0a67b2cea2efb4987be58e02045b5fa585cc75a6106205d460e57c18"),
 3:(18428178497,"9fd8898a98f17f055f9e3299d585022c72c1afb3e65e81d39b0bf4c04e2de5bf"),
 5:(18428559745,"7ca03ddef87760754a463e149b3d73026d5ff2299ad0e908ddbcef017dba7951"),
 6:(18429615326,"e151f239e207edd6f434f281a51267c41bd2d8cc94cf1ed1abe7d57d9a7b7df4"),
 7:(18428857318,"e303ce87dfb1071f99ed3a86b8e695be7db21150e27a68bdb2ad2b5e96599c28"),
 8:(18429742432,"ca9c70607daec00a39a28e21e743890fbaa1ca99a0e62cabdd1f969dd59ae79f")}
REPOSITORY = 1374324372
OWNER = 16270479

def require(test, reason):
    if not test:
        raise ValueError(reason)

def hash_bytes(value): return sha256(value).hexdigest()
def read_exact(path, size, digest):
    require(path.is_file() and not path.is_symlink() and path.stat().st_size == size, "Wrong archive length")
    data=path.read_bytes()
    require(hash_bytes(data)==digest, "Wrong archive digest")
    return data

def unzip(data, names, maxsize):
    with ZipFile(BytesIO(data)) as z:
        members=z.infolist()
        require(len(members)==len(names) and {x.filename for x in members}==names
                and all(not x.is_dir() and x.file_size<=maxsize for x in members)
                and sum(x.file_size for x in members)<=maxsize, "Wrong bounded member inventory")
        return {x.filename:z.read(x) for x in members}

def check_archives(preserved, fixture):
    p=unzip(read_exact(preserved,PRESERVATION[-2],PRESERVATION[-1]),
       {"18429700810.zip","18428878301.zip","preservation-receipt.json"},256<<20)
    for name,size,digest in (
        ("18429700810.zip",224598454,"06529a28c7a2c5711625d36f40e31dff47a5e98efdc8807fba349d351f9eb204"),
        ("18428878301.zip",11311,"26ad0bb5102f657a33e97f9f6228371cb5b4ddde0143e37f5427d1cddae29cd0")):
        require(len(p[name])==size and hash_bytes(p[name])==digest, "Original archive differs")
    a=unzip(p["18429700810.zip"],{"unsigned-114.apk"},256<<20)["unsigned-114.apk"]
    require(len(a)==224598308 and hash_bytes(a)==APK_SHA, "Unsigned candidate differs")
    with ZipFile(BytesIO(p["18428878301.zip"])) as z:
        r=z.read("unsigned-package-receipt.json")
        require(hash_bytes(r)=="542b1671107c444c05e5119ce9b23916cb463dbfa008a6b294b2a7afba2854be", "Wrong original receipt")
        v=json.loads(r)
        require(v["product_commit"]==PRODUCT and v["identity"]["signed"] is False
                and v["identity"]["sha256"]==APK_SHA and v["identity"]["versionCode"]==114
                and v["identity"]["versionName"]=="2.6.11" and v["apk_retained"] is True, "Invalid receipt")
    receipt=json.loads(p["preservation-receipt.json"])
    require(receipt["decision"]=="PRESERVED_EXACT_UNSIGNED_ARCHIVES" and receipt["original_run"]==53206736698
            and receipt["product"]==PRODUCT and receipt["apk_sha256"]==APK_SHA
            and receipt["signed"] is False and receipt["rebuilt"] is False, "Wrong preservation chain")
    f=unzip(read_exact(fixture,FIXTURE[-2],FIXTURE[-1]),{"android17-sdk-source.properties","android17-sdk.json","compiled-instrumentation.apk","fixture-inputs.json"},32<<20)
    require(hash_bytes(f["compiled-instrumentation.apk"])==FIXTURE_SHA
            and hash_bytes(f["fixture-inputs.json"])=="98fde22c1c7bb5090134fb7226a42a44bff09c015405d7e9f000e1ce64da57a7", "Wrong fixture")
    return {"unsigned_sha256":APK_SHA,"fixture_sha256":FIXTURE_SHA,"original_run":53206736698,"preservation_run":PRESERVATION[0],"fixture_run":FIXTURE[0]}

def check_run(run, pin, *, success):
    run_id,workflow,source,branch=pin[:4]
    require((run["id"],run["workflow_id"],run["head_sha"],run["head_branch"],run["event"])==(run_id,workflow,source,branch,"push")
            and run["repository"]["id"]==run["head_repository"]["id"]==REPOSITORY
            and run["actor"]["id"]==run["triggering_actor"]["id"]==OWNER,"Wrong owner run")
    if success:
        require(run["run_attempt"]==1 and run["status"]=="completed" and run["conclusion"]=="success","Preparation run not successful")

def check_artifact(meta,pin):
    run_id,_,source,branch,_,aid,name,size,digest=pin
    w=meta["workflow_run"]
    require((meta["id"],meta["name"],meta["size_in_bytes"],meta["digest"],meta["expired"])==(aid,name,size,"sha256:"+digest,False)
            and (w["id"],w["head_sha"],w["head_branch"],w["repository_id"],w["head_repository_id"])==(run_id,source,branch,REPOSITORY,REPOSITORY),"Wrong artifact provenance")

def check_job(job,pin,upload):
    require((job["id"],job["run_id"],job["run_attempt"],job["head_sha"],job["status"],job["conclusion"])==(pin[4],pin[0],1,pin[2],"completed","success"),"Wrong preparation job")
    steps=[x for x in job["steps"] if x["name"]==upload]
    require(len(steps)==1 and steps[0]["conclusion"]=="success","Missing successful upload")

def check_records(root):
    def j(name):return json.loads((root/name).read_bytes())
    for pin,stem,upload in ((PRESERVATION,"preserve","Retain original verified ZIP archives without rebuilding or signing"),(FIXTURE,"fixture","Retain authenticated temporary baseline fixture")):
        check_run(j(stem+"-run.json"),pin,success=True)
        check_artifact(j(stem+"-artifact.json"),pin)
        check_job(j(stem+"-job.json"),pin,upload)
        logs=(root/(stem+"-job.log")).read_text(errors="strict")
        require(f"Artifact ID {pin[5]}" in logs and pin[-1] in logs and str(pin[-2]) in logs,"Upload log does not bind archive")
    pr=j("pr.json")
    require((pr["number"],pr["id"],pr["head"]["sha"],pr["base"]["sha"],pr["state"],pr["merged"],pr["user"]["id"])==(161,6185706412,PRODUCT,BASE,"open",False,OWNER),"PR changed")
    require(pr["head"]["repo"]["id"]==pr["base"]["repo"]["id"]==REPOSITORY,"PR repository changed")
    rel=j("release.json")
    require((rel["id"],rel["tag_name"],rel["draft"],rel["prerelease"])==(506643551,"v2.6.10",False,False),"Baseline release changed")
    require({x["name"]:(x["id"],x["size"],x["digest"]) for x in rel["assets"]}=={
        "private-gallery-release.apk":(984602789,224364592,"sha256:"+BASE_SHA),
        "private-gallery-release.apk.sha256":(984603548,94,"sha256:a6b6a500576f2e5f1d15e0ce861947363c593f2b5df34a5199fa93bc23ac112c"),
        "private-gallery-release.metadata.json":(984603606,250,"sha256:51de14052ea0447c5d44a4e5a9415c8a8f471dd74e1968ef3fca606fe03643a5")},"Baseline assets changed")
    cert=j("cert-run.json")
    check_run(cert,CERTIFICATION,success=False)
    artifacts=j("cert-artifacts.json")["artifacts"]
    jobs=j("cert-attempt1.json")["jobs"]
    for n,(aid,digest) in PASSING.items():
        rows=[x for x in artifacts if x["id"]==aid and x["name"]==f"novaos-security-shard-{n}-attempt-1"]
        require(len(rows)==1 and rows[0]["digest"]=="sha256:"+digest and rows[0]["expired"] is False
          and rows[0]["workflow_run"]["id"]==CERTIFICATION[0] and rows[0]["workflow_run"]["head_sha"]==CERTIFICATION[2],"Original passing artifact changed")
        rows=[x for x in jobs if x["name"]==f"Android 17 security shard {n}"]
        require(len(rows)==1 and rows[0]["conclusion"]=="success" and rows[0]["status"]=="completed","Original shard not successful")
    # No approval here even if all jobs are now green. The exact final aggregate
    # and attempt-specific shard provenance must be independently admitted.
    return {"certification_status":cert["status"],"certification_conclusion":cert["conclusion"],"certification_attempt":cert["run_attempt"],
      "original_passing_shards":sorted(PASSING),"release_admission":"BLOCKED_PENDING_FINAL_AGGREGATE_AND_REVIEW"}

def main():
    root=Path(sys.argv[1])
    result={**check_archives(root/"preserved.zip",root/"fixture.zip"),**check_records(root),
            "product":PRODUCT,"product_tree":PRODUCT_TREE,"baseline":BASE,"baseline_tree":BASE_TREE,
            "expected_certificate":CERT,"signing_authorized":False,"publishing_authorized":False}
    print(json.dumps(result,sort_keys=True))

if __name__=="__main__": main()
