"""Isolated Build114 recovery lane; never acts as the protected certification workflow."""
import os,json,subprocess,sys
from pathlib import Path
from shutil import copy2,copytree
from novaos_security_shard_runtime import (BUILD,OUT,APP,TEST,JVM,MODEL,toolchain,prepare_compose,
    acquire_apks,select,retain_shard,artifact_manifest,copy_proof,write_json,verify_apk_metadata,
    verify_input_hashes,verify_shard_reports,SHARD_EVIDENCE,STAGE)
from verify_novaos99_full_evidence import require,exact_cases,xml_cases,discovered_cases,same_text
from retained_evidence import authenticate_original,record,GitHub
from recovery_admission import validate_plan,verify_recovery_pair,hash_file
from novaos_build107_package_receipt import from_reviewed_checkout
ROOT=Path.cwd()
TEMP=Path(os.environ["RUNNER_TEMP"])/"nova114-recovery"
ORIGINAL=TEMP/STAGE
PLAN=TEMP/"recovery-plan.json"
BASE="21673410713545e068c05b38a77b00d8d894bd90"
PARENT="66337e851b6b2edb8d690cbad4d15fe883e7fa26"
BRANCH="refs/heads/review/novaos114-shard4-recovery-execution-v1"
WORKFLOW=".github/workflows/novaos114-shard4-recovery-execution.yml"
TEST_PATH="app/src/androidTest/java/uk/co/traynor/privategallery/launcher/WhatsUpLauncherTest.kt"
TEST_BLOB="bfe8b8503577f19974cc6f48534d43fe514dd6c2"
DIR="docs/novaos114/recovery-staging/"
def git(*args):return subprocess.check_output(["git",*args],text=True).strip()
def guard():
    e=os.environ
    require(e.get("GITHUB_ACTIONS")=="true" and e.get("RUNNER_ENVIRONMENT")=="github-hosted"
       and e.get("GITHUB_REPOSITORY")=="traynor1987/Private-gallery-" and e.get("GITHUB_REPOSITORY_ID")=="1374324372"
       and e.get("GITHUB_EVENT_NAME")=="push" and e.get("GITHUB_REF")==BRANCH and e.get("GITHUB_RUN_ATTEMPT")=="1"
       and e.get("GITHUB_ACTOR_ID")=="16270479" and e.get("GITHUB_JOB")=="shard" and e.get("NOVAOS_SECURITY_SHARD")=="4"
       and e.get("GITHUB_WORKFLOW_REF")=="traynor1987/Private-gallery-/"+WORKFLOW+"@"+BRANCH
       and e.get("GITHUB_SHA")==e.get("GITHUB_WORKFLOW_SHA")==git("rev-parse","HEAD")
       and git("rev-parse","HEAD^")==PARENT and git("rev-parse",BASE+"^{tree}")==record()["original_wrapper_tree"],
       "Invalid recovery workflow, runner or exact source")
    require(git("rev-parse","HEAD:"+TEST_PATH)==TEST_BLOB,"Wrong independently qualified test blob")
    require(set(git("diff","--name-only",PARENT,"HEAD").splitlines())=={
       TEST_PATH,WORKFLOW,DIR+"recovery_runner.py"},"Unexpected recovery commit paths")
    require(git("diff","--name-only",BASE,"HEAD","--","app").splitlines()==[TEST_PATH],
       "Product source differs")
    require(not git("diff","--name-only","HEAD"),"Tracked checkout changed")
def read(path):return json.loads(path.read_text())
def original_plan():return read(ORIGINAL/"plan.json")
def setup():
    guard()
    TEMP.mkdir(mode=0o700)
    shared,plan,_,proof=authenticate_original(GitHub(os.environ["GH_TOKEN"]),TEMP)
    require(shared==ORIGINAL and proof["android_cases"]==1547,"Historical receipt not authenticated")
    write_json(TEMP/"original-proof.json",proof)
    prepare_compose()
    # The original already admitted identical OCR model. Consumer task still validates it.
    model=TEMP/"eng.traineddata"
    copy2(shared/MODEL,model)
    require(hash_file(model)=="7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2","Wrong OCR")
    with open(os.environ["GITHUB_ENV"],"a") as f:f.write("EVIDENCE179_MODEL_CACHE="+str(model)+"\n")
    helpers()
def helpers():
    # Derive exact original runner logic with only recovery-lane dispatch substitutions.
    # Never spoof GITHUB_REF, GITHUB_JOB or the original protected scope.
    runtime=f'python3 -B {DIR}recovery_runner.py'
    shellguard=runtime+" guard"
    root=str(TEMP)
    connected=(ROOT/"scripts/run_novaos_security_connected.sh").read_text()
    connected=connected.replace("refs/heads/review/novaos-build114-certified-security-v1",BRANCH)
    connected=connected.replace('bash scripts/verify_novaos_security_context.sh "$GITHUB_JOB"',shellguard)
    connected=connected.replace("bash scripts/verify_novaos_security_context.sh prepare",shellguard)
    connected=connected.replace("bash scripts/verify_novaos_security_context.sh shard",shellguard)
    connected=connected.replace('"${GITHUB_JOB:-}" == prepare','"${GITHUB_JOB:-}" == shard')
    connected=connected.replace("preflight=true","preflight=true\n    export NOVAOS114_RECOVERY_GRAPH_PHASE=prepare")
    connected=connected.replace("scripts/novaos107_connected_graph.gradle",f"{root}/connected-graph.gradle")
    graph=(ROOT/"scripts/novaos107_connected_graph.gradle").read_text().replace("System.getenv('GITHUB_JOB') == 'prepare'","System.getenv('NOVAOS114_RECOVERY_GRAPH_PHASE') == 'prepare'")
    (TEMP/"connected-graph.gradle").write_text(graph)
    (TEMP/"connected.sh").write_text(connected)
    diag=(ROOT/"scripts/run_android_instrumentation_with_diagnostics.sh").read_text()
    diag=diag.replace("bash scripts/run_novaos_security_connected.sh",f"bash {root}/connected.sh")
    (TEMP/"diagnostics.sh").write_text(diag)
    for name in ("setup_hidden_vpn_fixture1762.sh","cleanup_hidden_vpn_fixture1762.sh"):
        fixture=(ROOT/"scripts"/name).read_text()
        require(fixture.count("bash scripts/verify_novaos_fixture_context.sh vpn")==2,"VPN context layout changed")
        fixture=fixture.replace("bash scripts/verify_novaos_fixture_context.sh vpn",shellguard)
        (TEMP/name).write_text(fixture)
    onion=(ROOT/"scripts/ci_onion_probe.py").read_text()
    require(onion.count("def guard():")==1,"Onion guard layout changed")
    onion=onion.replace("def guard():", "def guard():\n    subprocess.run("+repr(["python3","-B",DIR+"recovery_runner.py","guard"])+", check=True)")
    (TEMP/"ci_onion_probe.py").write_text(onion)
    shell=(ROOT/"scripts/run_novaos_security_shard.sh").read_text()
    for name in ("setup_hidden_vpn_fixture1762.sh","cleanup_hidden_vpn_fixture1762.sh"):
        shell=shell.replace("bash scripts/"+name,f"bash {root}/{name}")
    shell=shell.replace("python3 scripts/ci_onion_probe.py",f"python3 {root}/ci_onion_probe.py")
    shell=shell.replace("refs/heads/review/novaos-build114-certified-security-v1",BRANCH)
    shell=shell.replace("bash scripts/prepare_novaos107_security_approved_inputs.sh check",shellguard)
    shell=shell.replace('python3 -B scripts/novaos_build107_package_receipt.py "$apk" "$out/photo-package-verification.json"',runtime+" model-proof")
    shell=shell.replace("bash scripts/run_novaos_security_connected.sh",f"bash {root}/connected.sh")
    shell=shell.replace("bash scripts/run_android_instrumentation_with_diagnostics.sh",f"bash {root}/diagnostics.sh")
    shell=shell.replace("python3 -B scripts/novaos_security_shard_runtime.py",runtime)
    shell=shell.replace("python3 -B scripts/novaos_build114_scope.py",shellguard)
    shell=shell.replace("bash scripts/verify_novaos_security_context.sh prepare",shellguard)
    shell=shell.replace("bash scripts/verify_novaos_security_context.sh shard",shellguard)
    (TEMP/"shard.sh").write_text(shell)
def model_proof():from_reviewed_checkout(ROOT,APP,OUT/"photo-package-verification.json",original_plan())
def prepare_plan():
    same_text(OUT/"runtime-exit-status.txt","0")
    p=original_plan()
    q={**p,"source":git("rev-parse","HEAD"),"tree":git("rev-parse","HEAD^{tree}"),
       "run_id":int(os.environ["GITHUB_RUN_ID"]),"app_sha256":hash_file(APP),"instrumentation_sha256":hash_file(TEST),
       "discovery_sha256":hash_file(OUT/"discovery.txt"),"model_package_receipt_sha256":hash_file(OUT/"photo-package-verification.json")}
    validate_plan(p,q,q["source"],q["tree"],q["run_id"])
    members=verify_recovery_pair(ORIGINAL,ROOT,p,q,Path(os.environ["ANDROID_HOME"])/"build-tools/36.0.0/apksigner")
    write_json(PLAN,q)
    # Keep exact rebuilt shared inputs and raw discovery; no production APK.
    dst=TEMP/"shared-recovery"
    dst.mkdir()
    for path in (APP,TEST,APP.with_name("output-metadata.json"),TEST.with_name("output-metadata.json"),JVM,
         OUT/"discovery.txt",OUT/"toolchain.json",OUT/"debug-inputs.sha256",OUT/"photo-package-verification.json",
         OUT/"sdk.txt",OUT/"android-release.txt",OUT/"build-fingerprint.txt",
         OUT/"connected-test-classes.zip",OUT/"connected-class-roots.txt",OUT/"media-before.json",OUT/"media-after.json",
         OUT/"storage-before.json",OUT/"storage-after.json",OUT/"runtime-exit-status.txt",OUT/"arm64",OUT/"host-security.txt",OUT/"gradle-build.txt"):
        copy_proof(path,dst)
    copy2(PLAN,dst/"plan.json")
    copy2(TEMP/"original-proof.json",dst/"original-proof.json")
    copy2(TEMP/"producer-evidence"/"producer-reuse.json",dst/"producer-reuse.json")
    from novaos_security_shard_evidence import BINDINGS
    for name in ("media-before.json","media-after.json","storage-before.json","storage-after.json","runtime-exit-status.txt"):
        (OUT/name).unlink()
    write_json(dst/"receipt.json",{"schema":1,"scope":"RECOVERY_SHARED_NOT_CERTIFICATION","decision":"PASS",
         **{k:q[k] for k in BINDINGS},"app_members":members,
         "plan_sha256":hash_file(PLAN),"files":artifact_manifest(dst)})
    print("Exact rebuilt app payload equivalent; original complete discovery and JVM inventory matched")
def main():
    guard()
    cmd=sys.argv[1]
    if cmd=="guard":return
    if cmd=="setup":setup()
    elif cmd=="model-proof":model_proof()
    elif cmd=="capture-toolchain":
        t=toolchain()
        require(t==read(ORIGINAL/OUT/"toolchain.json"),"Exact original Android/JDK toolchain differs")
        # Original bytes, only after computing equality from actual runner.
        copy2(ORIGINAL/OUT/"toolchain.json",OUT/"toolchain.json")
    elif cmd=="verify-toolchain":
        require(toolchain()==read(OUT/"toolchain.json"),"Recovery toolchain changed")
        write_json(OUT/"toolchain-proof.json",{"sha256":hash_file(OUT/"toolchain.json"),"decision":"PASS"})
    elif cmd=="install":print(*acquire_apks(),sep="\n")
    elif cmd=="prepare-plan":prepare_plan()
    elif cmd=="select":select(read(PLAN),4)
    elif cmd=="retain-shard":retain_shard(TEMP/"shared-recovery",read(PLAN),4,1)
    else:raise ValueError("Invalid recovery operation")
if __name__=="__main__":main()
