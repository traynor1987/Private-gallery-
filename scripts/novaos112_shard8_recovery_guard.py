"""Owner-pinned, recovery-only execution. Never a normal certification receipt."""
from hashlib import file_digest
import json
import os
from pathlib import Path
import re
import subprocess
import sys

BRANCH = "diagnostic/novaos112-shard8-recovery-v1"
REF = "refs/heads/" + BRANCH
WORKFLOW = ".github/workflows/novaos112-shard8-recovery.yml"
REPO = "traynor1987/Private-gallery-"
BASE = "8e81be82f0efefa9d4cd509c928b05439b670283"
PREVIOUS_RECOVERY = "c3af7f795ec3d55bd74f371404f8a5b429ace753"
CORRECTION = "e47a1f00901f1d2a614adba7b4ea0ed80f534255"
ORIGINAL = "75add727673a17ea3704eabe88094828d80b9a87"
ORIGINAL_TREE = "b6b56a5447adafb6283f224015bb5e8a58a984a3"
PLAN_SHA = "d0142b5589ee1f4c1883ee6ab78efe0acd852021a6c2ec56fedf3dc05dd9b921"
ROOT = Path("app/build/shard8-recovery")
OPLAN = ROOT / "original/plan.json"
ADMISSION = ROOT / "admission.json"
STAGE = ROOT / "execution"
PLAN = STAGE / "plan.json"
APP = Path("app/build/outputs/apk/debug/app-debug.apk")
TEST = Path("app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")
OUT = Path("app/build/full99")
SCOPE = "SHARD8_RECOVERY_EXECUTION_NOT_CERTIFICATION"
CHANGED = {
    WORKFLOW, "scripts/novaos112_shard8_recovery_guard.py",
    "docs/novaos112/recovery-staging/recovery_payload.py",
    "docs/novaos112/recovery-staging/test_recovery_payload.py",
    "scripts/novaos112_shard8_recovery_admission.py",
    "scripts/novaos112_shard8_recovery_execute.py",
    "scripts/run_novaos_security_shard.sh",
    "scripts/run_novaos_security_connected.sh",
    "scripts/verify_novaos_security_context.sh",
    "scripts/verify_novaos_fixture_context.sh",
    "scripts/ci_onion_probe.py",
    "scripts/novaos_security_shard_runtime.py",
}

def require(ok, why):
    if not ok:
        raise ValueError(why)

def git(*args):
    return subprocess.check_output(["git", *args])

def sha(path):
    path = Path(path)
    require(path.is_file() and not path.is_symlink(), "Missing or symlinked file: " + str(path))
    with path.open("rb") as f:
        return file_digest(f, "sha256").hexdigest()

def unique(items):
    out = {}
    for k, v in items:
        require(k not in out, "Duplicate JSON key")
        out[k] = v
    return out

def read(path):
    sha(path)
    return json.loads(Path(path).read_bytes(), object_pairs_hook=unique)

def write(path, obj):
    with Path(path).open("x") as f:
        json.dump(obj, f, sort_keys=True, indent=2)
        f.write("\n")

def inventory(old):
    require(old["source"] == ORIGINAL and old["tree"] == ORIGINAL_TREE
            and old["run_id"] == 52556203433 and len(old["shards"]) == 8,
            "Unexpected original scope")
    require([s["shard"] for s in old["shards"]] == list(range(1,9)), "Unexpected shard order")
    cases=[c for s in old["shards"] for t in s["work"] for c in t["cases"]]
    require(len(cases)==len(set(cases))==1729 and len(old["jvm_cases"])==len(set(old["jvm_cases"]))==1346,
            "Unexpected original inventory")
    work=old["shards"][7]["work"]
    require(len(work)==7 and all(t["fixture"] is None and len(t["selections"])==1 for t in work)
            and sum(len(t["cases"]) for t in work)==230, "Unexpected exact shard8 work")
    return set(cases)

def guard(mode):
    require(mode in ("bootstrap","admitted","ready"), "Unknown recovery guard mode")
    e=os.environ
    require(e.get("GITHUB_ACTIONS")=="true" and e.get("RUNNER_ENVIRONMENT")=="github-hosted"
            and e.get("GITHUB_REPOSITORY")==REPO and e.get("GITHUB_REPOSITORY_ID")=="1374324372"
            and e.get("GITHUB_EVENT_NAME")=="push" and e.get("GITHUB_REF")==REF
            and e.get("GITHUB_WORKFLOW_REF")==f"{REPO}/{WORKFLOW}@{REF}"
            and e.get("GITHUB_JOB")=="shard" and e.get("GITHUB_RUN_ATTEMPT")=="1"
            and e.get("GITHUB_ACTOR_ID")=="16270479" and e.get("GITHUB_TRIGGERING_ACTOR")=="traynor1987"
            and e.get("NOVAOS_SECURITY_SHARD")=="8", "Wrong owner recovery context")
    source,tree,parent=git("rev-parse","HEAD","HEAD^{tree}","HEAD^@").decode().splitlines()
    require(re.fullmatch("[0-9a-f]{40}",source) and re.fullmatch("[0-9a-f]{40}",tree)
            and parent==PREVIOUS_RECOVERY and source==e.get("GITHUB_SHA")==e.get("GITHUB_WORKFLOW_SHA")==e.get("NOVAOS112_SHARD8_RECOVERY_SOURCE")
            and tree==e.get("NOVAOS112_SHARD8_RECOVERY_TREE"), "Recovery source/tree not owner-pinned")
    require(re.fullmatch("[1-9][0-9]*",e.get("GITHUB_RUN_ID","")) and int(e["GITHUB_RUN_ID"]) not in (52556203433,52579371569),
            "Wrong recovery run")
    event=read(Path(e["GITHUB_EVENT_PATH"]))
    require(event.get("sender",{}).get("id")==16270479 and event.get("sender",{}).get("login")=="traynor1987"
            and event.get("repository",{}).get("id")==1374324372
            and event.get("repository",{}).get("full_name")==REPO and event.get("ref")==REF
            and event.get("before")==PREVIOUS_RECOVERY and event.get("after")==source and not event.get("forced") and not event.get("deleted"),
            "Not authenticated owner push")
    require(git("rev-parse",f"{PREVIOUS_RECOVERY}^").decode().strip()==BASE and
            set(git("diff","--name-only","--no-renames","-z",PREVIOUS_RECOVERY,source).decode().rstrip("\0").split("\0"))=={WORKFLOW,"scripts/novaos112_shard8_recovery_guard.py"},
            "Unexpected retry delta")
    paths=git("diff","--name-only","--no-renames","-z",BASE,source).decode().rstrip("\0").split("\0")
    require(set(paths)==CHANGED and len(paths)==len(CHANGED),"Unexpected recovery overlay: "+str(paths))
    require(not git("diff","--name-only","-z","HEAD","--") and not git("ls-files","--others","--exclude-standard","-z"),
            "Recovery checkout not clean")
    require(git("rev-parse",f"{BASE}^").decode().strip()==CORRECTION and
            git("rev-parse",f"{CORRECTION}^").decode().strip()==ORIGINAL, "Wrong reviewed correction lineage")
    require(git("rev-parse",f"{ORIGINAL}^{{tree}}").decode().strip()==ORIGINAL_TREE, "Original frozen tree changed")
    # Prohibit all unreviewed product, test or dependency changes after the single correction.
    test="app/src/androidTest/java/uk/co/traynor/privategallery/launcher/RemoteMessageWizard108UiTest.kt"
    require(git("diff","--name-only","--no-renames","-z",ORIGINAL,CORRECTION).decode()==test+"\0"
            and not git("diff","--name-only","-z",CORRECTION,source,"--","app","gradle","gradle.properties"),
            "Recovery product/test/dependency scope changed")
    current={"source":source,"tree":tree,"run_id":int(e["GITHUB_RUN_ID"]),"branch":BRANCH,"attempt":1}
    if mode=="bootstrap":
        return current
    receipt=read(ADMISSION)
    require(receipt.get("schema")==1 and receipt.get("scope")=="ORIGINAL_EVIDENCE_ADMITTED_FOR_SHARD8_RECOVERY_NOT_CERTIFICATION"
            and receipt.get("execution")==current and receipt.get("original_run")==52556203433
            and receipt.get("original_attempt")==2 and receipt.get("plan_sha256")==PLAN_SHA
            and [x.get("shard") for x in receipt.get("retained",[])]==list(range(1,8))
            and receipt.get("diagnostic",{}).get("id")==18171071105, "Missing original authentication")
    require(sha(OPLAN)==PLAN_SHA, "Original plan changed")
    old=read(OPLAN); inventory(old)
    if mode=="ready":
        plan=read(PLAN)
        require(plan.get("scope")==SCOPE and plan.get("execution")==current
                and plan.get("original_plan_sha256")==PLAN_SHA and plan.get("admission_sha256")==sha(ADMISSION)
                and plan.get("shards")==old["shards"] and plan.get("toolchain_sha256")==old["toolchain_sha256"]
                and (plan.get("source"),plan.get("tree"),plan.get("run_id"))==(source,tree,current["run_id"])
                and plan.get("app_sha256")==sha(APP) and plan.get("instrumentation_sha256")==sha(TEST)
                and plan.get("equivalence_sha256")==sha(ROOT/"payload-equivalence.json")
                and plan.get("class_proof_sha256")==sha(ROOT/"compiled-classes-proof.json")
                and sha(OUT/"toolchain.json")==old["toolchain_sha256"], "Recovery execution pair/plan changed")
        expected=f"{plan['app_sha256']}  {APP}\n{plan['instrumentation_sha256']}  {TEST}\n"
        require((OUT/"debug-inputs.sha256").read_text()==expected,"Recovery APK checksum list changed")
    return current

if __name__=="__main__":
    require(sys.argv[1:] in (["guard"],["bootstrap"],["admitted"]), "Recovery operation required")
    print(json.dumps(guard({"guard":"ready","bootstrap":"bootstrap","admitted":"admitted"}[sys.argv[1]]),sort_keys=True))
