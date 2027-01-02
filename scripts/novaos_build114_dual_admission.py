"""Dormant Build114 release adapter for the distinct formal recovery proof.

Never represents original run 53202161987 as successful. The original seven
passes and the corrected full 196-case recovery keep separate provenance.
No key access or release permission is granted here.
"""
from hashlib import sha256
from novaos_build100_intake import require,is_sha
from novaos_build100_evidence import ArtifactPin
from novaos_build104_dispatch import owner
from novaos_build104_receipts import verified_run,check_job,parse,attempt_jobs,latest_job
from novaos107_rehearsal_artifact import artifact
from novaos_build100_admission import same_repository
from novaos_security_shard_evidence import original_attempt_jobs
from novaos_build114_rehearsal_pins import (
    CANDIDATE,CANDIDATE_TREE,SHARDS,SCOPE,INVENTORY,INVENTORY_114,PARTITION,PREPARED,RECIPIENT,
    QUALIFICATION_PIN,MODEL_ADMISSION,RUNTIME_AAR,PLAN_SHA256,FORMAL_PINS)
ORIGINAL_RUN=53202161987
ORIGINAL_SOURCE="21673410713545e068c05b38a77b00d8d894bd90"
ORIGINAL_ATTEMPT=3
ORIGINAL_TREE="cd09370acbb99da51207925aea576ac0c20c9ed9"
ORIGINAL_BRANCH="review/novaos-build114-certified-security-v1"
ORIGINAL_WORKFLOW=".github/workflows/novaos-security-shards.yml"
ORIGINAL_RECORD="8e80c789d82f33f41f5d8ac49ffb0f3019b6c09f8dceea3ef3dd24922df95ce1"
ORIGINAL_APP="b952204a11ffc23b047db38bf92529c07fa6740dbe138dde4d569dfaf65f9918"
ORIGINAL_TEST="ce764735cd06fd78fdf580173afc571274ed74974d6dbdf305543c11fe756d55"
RECOVERY_RUN=53294593063
RECOVERY_SOURCE="6fc83be6170512bdf22b9e48f26d59edf9950093"
RECOVERY_TREE="bc5a02a595d4842fc808cebf24a9576d9ca03f99"
RECOVERY_WORKFLOW=477762127
RECOVERY_JOB=165046416077
FORMAL_PARENT="49437cb74cb09944380af9e1985c3f7fdc346824"
FORMAL_BRANCH="review/novaos114-shard4-recovery-staging"
FORMAL_WORKFLOW=".github/workflows/novaos114-formal-recovery-admission.yml"
FORMAL_ARTIFACT_NAME="novaos114-dual-provenance-proof-attempt-1"
FORMAL_JOB_NAME="Authenticate full Build 114 dual-provenance proof"
SEVEN={1:(288,164761799144),2:(138,164971856159),3:(195,164761799154),
       5:(246,164761799152),6:(196,164761799228),7:(253,164761799191),8:(231,164761799245)}
SEVEN_SIZES={1:5552344,2:14063349,3:5295859,5:3586902,6:2714759,7:3559148,8:3778178}
FIXED={"scope_sha256":SCOPE,"required_inventory_sha256":INVENTORY,
    "build114_inventory_sha256":INVENTORY_114,"build114_partition_sha256":PARTITION,
    "qualification_pin_sha256":QUALIFICATION_PIN,"model_admission_sha256":MODEL_ADMISSION,
    "runtime_aar_sha256":RUNTIME_AAR}
def check_pins(p):
    require(isinstance(p,dict) and set(p)=={"run","workflow","job","source","tree","parent","artifact","archive_sha256","archive_size",
        "receipt_sha256","recovery","toolchain_sha256","recovery_plan_sha256"},"Formal certification pins not admitted")
    require(all(type(p[k]) is int and p[k]>0 for k in ("run","workflow","job","artifact","archive_size"))
        and p["parent"]==FORMAL_PARENT and p["archive_size"]<=1<<20 and all(is_sha(p[k]) for k in ("source","tree","parent"))
        and all(is_sha(p[k],64) for k in ("archive_sha256","receipt_sha256","toolchain_sha256","recovery_plan_sha256")),
        "Incomplete or oversized formal certification pins")
    r=p["recovery"]
    require(isinstance(r,dict) and set(r)=={"status","run","source","tree","workflow","job","shared","shard","review_sha256"}
        and r["status"]=="INDEPENDENTLY_REVIEWED_RECOVERY_EVIDENCE"
        and (r["run"],r["source"],r["tree"],r["workflow"],r["job"])==(RECOVERY_RUN,RECOVERY_SOURCE,RECOVERY_TREE,RECOVERY_WORKFLOW,RECOVERY_JOB)
        and is_sha(r["review_sha256"],64),"Wrong actual recovery provenance")
    for name in ("shared","shard"):
        a=r[name]
        require(isinstance(a,dict) and set(a)=={"artifact_id","size","sha256"}
            and all(type(a[k]) is int and a[k]>0 for k in ("artifact_id","size"))
            and is_sha(a["sha256"],64),"Missing actual passing recovery artifact pins")
    require(len({p["artifact"],r["shared"]["artifact_id"],r["shard"]["artifact_id"],*(SHARDS[n][1] for n in SEVEN)})==10,
            "Duplicate certification artifact identity")
def verify_proof(raw,p):
    check_pins(p)
    require(sha256(raw).hexdigest()==p["receipt_sha256"],"Changed formal certification receipt")
    r=parse(raw)
    require(r["schema"]==1 and r["decision"]=="DUAL_PROVENANCE_CERTIFICATION_PROOF_NOT_RELEASE_AUTHORIZATION"
        and r["product_source"]==CANDIDATE and r["product_tree"]==CANDIDATE_TREE
        and r["original_plan_sha256"]==PLAN_SHA256 and r["recovery_plan_sha256"]==p["recovery_plan_sha256"]
        and r["original_debug_app_sha256"]==ORIGINAL_APP and r["original_test_sha256"]==ORIGINAL_TEST
        and is_sha(r["recovery_debug_app_sha256"],64) and r["recovery_debug_app_sha256"]!=ORIGINAL_APP
        and is_sha(r["recovery_test_sha256"],64) and r["recovery_test_sha256"]!=ORIGINAL_TEST
        and r["invariant_pins"]=={**FIXED,"toolchain_sha256":p["toolchain_sha256"]}
        and r["recovery"]==p["recovery"] and type(r["app_members"]) is int and r["app_members"]>0,
        "Wrong exact frozen product, plan, model or rebuilt pair")
    h=r["historical"]
    require(h["scope"]=="HISTORICAL_ONLY_NOT_CERTIFICATION" and h["run"]==ORIGINAL_RUN
        and h["record_sha256"]==ORIGINAL_RECORD and h["plan_sha256"]==PLAN_SHA256
        and (h["android_cases"],h["jvm_cases"],h["missing_shard"],h["missing_android_cases"])==(1547,1404,4,196),
        "Wrong original historical coverage")
    rows=h["retained"]
    require(len(rows)==7 and {x["shard"] for x in rows}==set(SEVEN),"Original seven incomplete")
    for row in rows:
        n=row["shard"];attempt,aid,digest=SHARDS[n];cases,job=SEVEN[n]
        require((row["attempt"],row["artifact_id"],row["sha256"],row["android_cases"],row["job_id"])
            ==(attempt,aid,digest,cases,job),"Substituted original passing shard")
    combined=r["combined"]
    require(combined["scope"]=="DUAL_PROVENANCE_LOCAL_PROOF_NOT_AUTHORITY"
        and (combined["original_run"],combined["recovery_run"],combined["original_source"],combined["recovery_source"])
        ==(ORIGINAL_RUN,RECOVERY_RUN,ORIGINAL_SOURCE,RECOVERY_SOURCE)
        and (combined["android_cases"],combined["jvm_cases"],combined["original_android"],combined["recovered_android"])
        ==(1743,1404,1547,196) and isinstance(combined["full_fixture_checks"],dict)
        and combined["full_fixture_checks"]["android_cases"]==1743 and combined["full_fixture_checks"]["jvm_cases"]==1404,
        "Wrong dual provenance or aggregate coverage")
    return r
def authenticate_formal(api,p=None):
    p=FORMAL_PINS if p is None else p
    check_pins(p)
    run=verified_run(api,p["run"],p["workflow"],FORMAL_WORKFLOW,p["source"],p["tree"],FORMAL_BRANCH,"push")
    require(run["run_attempt"]==1 and owner(run["actor"]) and owner(run["triggering_actor"]),
        "Require successful original owner formal admission")
    commit=api.get(f"git/commits/{p['source']}")
    require(commit["sha"]==p["source"] and commit["tree"]["sha"]==p["tree"]
        and [x["sha"] for x in commit["parents"]]==[p["parent"]],"Unexpected formal admission lineage")
    delta=api.get(f"compare/{p['parent']}...{p['source']}")
    require(delta["ahead_by"]==delta["total_commits"]==1 and delta["behind_by"]==0
        and {x["filename"] for x in delta["files"]}=={
            "docs/novaos114/recovery-staging/recovery-pins.json",
            "docs/novaos114/recovery-staging/recovery-artifact-review.json"}
        and all(x["status"]=="added" for x in delta["files"]),"Formal activation changed unexpected files")
    job=check_job(api.get(f"actions/jobs/{p['job']}"),run,1,FORMAL_JOB_NAME,{
        "Require exact owner-pinned formal evidence inputs",
        "Prepare APK certificate verification tool",
        "Authenticate original seven and full recovery against real archived reports",
        "Retain only authenticated combined proof"})
    inventory=attempt_jobs(api,run)
    require(set(inventory)=={1} and len(inventory[1])==1 and inventory[1][0]["id"]==job["id"],"Unexpected formal job inventory")
    data=artifact(api,run,job,ArtifactPin(p["run"],1,p["job"],p["artifact"],p["archive_sha256"]),
        FORMAL_ARTIFACT_NAME,"Retain only authenticated combined proof",{"receipt.json"},1<<20,exact_catalog=True)
    meta=api.get(f"actions/artifacts/{p['artifact']}")
    require(meta["size_in_bytes"]==p["archive_size"],"Formal receipt archive size changed")
    proof=verify_proof(data["receipt.json"],p)
    # Verify both source runs are still the same completed executions and raw archives are live.
    historical=api.get(f"actions/runs/{ORIGINAL_RUN}")
    require(historical["id"]==ORIGINAL_RUN and historical["head_sha"]==ORIGINAL_SOURCE
        and historical["workflow_id"]==447771784 and historical["run_attempt"]==ORIGINAL_ATTEMPT
        and historical["head_commit"]["tree_id"]==ORIGINAL_TREE and historical["head_branch"]==ORIGINAL_BRANCH
        and historical["path"] in (ORIGINAL_WORKFLOW,ORIGINAL_WORKFLOW+"@refs/heads/"+ORIGINAL_BRANCH)
        and historical["event"]=="push" and all(same_repository(historical[k]) for k in ("repository","head_repository"))
        and all(owner(historical[k]) for k in ("actor","triggering_actor"))
        and historical["status"]=="completed" and historical["conclusion"]=="failure",
        "Original historical run provenance changed")
    history=historical_jobs(api,historical)
    recovery=verified_run(api,RECOVERY_RUN,RECOVERY_WORKFLOW,
        ".github/workflows/novaos114-shard4-recovery-execution.yml",RECOVERY_SOURCE,RECOVERY_TREE,
        "review/novaos114-shard4-recovery-execution-v1","push")
    require(recovery["run_attempt"]==1 and all(owner(recovery[k]) for k in ("actor","triggering_actor")),
        "Recovery is not the exact first completed owner execution")
    recovery_job=check_job(api.get(f"actions/jobs/{RECOVERY_JOB}"),recovery,1,
        "Exact normal model-bearing pair and full 196-case shard 4",
        {"Authenticate original seven, exact scope and recovery test",
        "Authenticate and materialize only the independently admitted original model producer",
        "Prepare exact Android API 37 and source identity","Build exact normal debug pair, lint, JVM and package gates",
        "Run original host checks under recovery scope","Prepare exact emulator toolchain",
        "Discover all compiled Android cases and verify ARM64 runtime","Require exact APK payload equivalence and original full partition",
        "Retain actual recovery shared debug evidence","Start original disposable security fixtures",
        "Execute full original shard 4 including dedicated SMS role fixture","Remove original disposable security fixtures",
        "Verify exact full shard 4 reports","Retain genuine shard 4 recovery evidence","Remove runner-local source inputs and debug signer"})
    recovery_jobs=attempt_jobs(api,recovery)
    require(set(recovery_jobs)=={1} and len(recovery_jobs[1])==1 and recovery_jobs[1][0]["id"]==recovery_job["id"],"Unexpected recovery job inventory")
    def live(aid,digest,run_id,source,name,size=None):
        m=api.get(f"actions/artifacts/{aid}"); origin=m["workflow_run"]
        require(m["id"]==aid and m["name"]==name and m["digest"]=="sha256:"+digest and m["expired"] is False
            and (size is None or m["size_in_bytes"]==size) and origin["id"]==run_id and origin["head_sha"]==source
            and origin["head_branch"]==(ORIGINAL_BRANCH if run_id==ORIGINAL_RUN else "review/novaos114-shard4-recovery-execution-v1")
            and origin["repository_id"]==origin["head_repository_id"]==1374324372,"Evidence no longer available: "+name)
    live(18427023097,PREPARED,ORIGINAL_RUN,ORIGINAL_SOURCE,"novaos-security-inputs-attempt-1",128390822)
    live(18427383138,RECIPIENT,ORIGINAL_RUN,ORIGINAL_SOURCE,"novaos114-recipient-probe-attempt-1",145197)
    for n in SEVEN:
        attempt,aid,digest=SHARDS[n]; _,jobid=SEVEN[n]
        check_job(api.get(f"actions/jobs/{jobid}"),historical,attempt,f"Android 17 security shard {n}",
            {"Verify shared security inputs","Run Android security shard","Verify shard results","Retain shard evidence"})
        require(latest_job(api,historical,f"Android 17 security shard {n}",
            {"Verify shared security inputs","Run Android security shard","Verify shard results","Retain shard evidence"},inventory=history)["id"]==jobid,
            "Original latest passing shard changed")
        live(aid,digest,ORIGINAL_RUN,ORIGINAL_SOURCE,f"novaos-security-shard-{n}-attempt-{attempt}",SEVEN_SIZES[n])
    for key,name in (("shared","novaos114-recovery-shared-attempt-1"),("shard","novaos114-recovery-shard4-attempt-1")):
        a=p["recovery"][key];live(a["artifact_id"],a["sha256"],RECOVERY_RUN,RECOVERY_SOURCE,name,a["size"])
    return proof

def historical_jobs(api,run):
    registered=api.get("actions/workflows/447771784")
    require(registered["id"]==447771784 and registered["path"]==ORIGINAL_WORKFLOW and registered["state"]=="active",
            "Original workflow registration changed")
    wrapper=api.get(f"git/commits/{ORIGINAL_SOURCE}")
    require(wrapper["tree"]["sha"]==ORIGINAL_TREE and [x["sha"] for x in wrapper["parents"]]==[CANDIDATE],
            "Original certification wrapper ancestry changed")
    prepare="Prepare shared Android 17 security inputs"
    recipient="Focused authenticated APK recipient diagnostic"
    aggregate="Aggregate Android 17 security shards"
    active={prepare,recipient,aggregate}|{f"Android 17 security shard {n}" for n in range(1,9)}
    pages={}
    for a in range(1,ORIGINAL_ATTEMPT+1):
        page=api.get(f"actions/runs/{ORIGINAL_RUN}/attempts/{a}/jobs",per_page=100)
        require(page["total_count"]==len(page["jobs"]),"Incomplete original job inventory")
        rows=[x for x in page["jobs"] if x["name"] in active]
        pages[a]={"total_count":len(rows),"jobs":rows}
    # Scope older normalizer to original active jobs; formal collector validates
    # all legacy skipped placeholders with the exact Build 114 helper.
    history={a:x["jobs"] for a,x in original_attempt_jobs(run,pages).items()}
    require({x["name"] for x in history[1]}==active,"Incomplete original active jobs")
    for name,steps in ((prepare,{"Retain shared security inputs"}),(recipient,
        {"Verify shared security inputs","Run focused recipient diagnostic","Verify focused recipient execution","Retain recipient diagnostic proof"})):
        require(latest_job(api,run,name,steps,inventory=history)["run_attempt"]==1,
                "Original preparation or recipient execution replaced")
    for name in ("Android 17 security shard 4",aggregate):
        seen=[x for a in sorted(history) for x in history[a] if x["name"]==name]
        require(seen[-1]["conclusion"]=="failure" and seen[-1]["run_attempt"]==ORIGINAL_ATTEMPT,
                "Original historical failure unexpectedly changed")
    return history
