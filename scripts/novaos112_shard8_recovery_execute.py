"""Create and retain a distinct recovery execution, never certify mixed APKs."""
import json
import hashlib
import io
import re
from zipfile import ZipFile
from novaos107_connected_classes import safe
import os
from pathlib import Path
import shutil
import subprocess
import sys

from novaos112_shard8_recovery_guard import (
    guard, require, read, write, sha, inventory, ROOT, OPLAN, ADMISSION,
    STAGE, PLAN, APP, TEST, OUT, SCOPE, PLAN_SHA, CORRECTION,
)
import novaos_security_shard_runtime as runtime
from verify_novaos99_full_evidence import discovered_cases, exact_cases

ORIGINAL=ROOT/"original"
EVIDENCE=ROOT/"shard-evidence"
PAYLOAD=ROOT/"payload-equivalence.json"
DISCOVERY=ROOT/"discovery.txt"
DISCOVERY_PROOF=ROOT/"discovery-proof.json"
COMPARATOR=Path("docs/novaos112/recovery-staging/recovery_payload.py")

CLASS_PROOF=ROOT/"compiled-classes-proof.json"
def class_proof():
    roots=(ORIGINAL/OUT/"connected-class-roots.txt").read_text().splitlines()
    require(roots and len(roots)==len(set(roots)), "Invalid original class roots")
    actual={}
    def digest(data):
        return hashlib.sha256(data).hexdigest()
    def normalized(name,data):
        if not name.endswith(".jar"):
            return digest(data)
        with ZipFile(io.BytesIO(data)) as jar:
            names=jar.namelist()
            require(len(names)==len(set(names)), "Duplicate class jar entry")
            return digest(json.dumps({n:digest(jar.read(n)) for n in sorted(names)},sort_keys=True).encode())
    for r in roots:
        root=safe(r)
        require(root.exists() and not root.is_symlink(),"Missing compiled root")
        for p in ([root] if root.is_file() else root.rglob("*")):
            require(not p.is_symlink(),"Symlink in compiled classes")
            if p.is_file():
                name=p.as_posix()
                safe(name)
                require(name not in actual, "Duplicated compiled class")
                actual[name]=normalized(name,p.read_bytes())
    with ZipFile(ORIGINAL/OUT/"connected-test-classes.zip") as archive:
        names=archive.namelist()
        require(len(names)==len(set(names))==1428,"Unexpected original compiled inventory")
        original={n:normalized(n,archive.read(n)) for n in names if safe(n)}
    changed={n for n in original.keys()|actual.keys() if original.get(n)!=actual.get(n)}
    family=r".*/uk/co/traynor/privategallery/launcher/RemoteMessageWizard108UiTest(?:\$[^/]+)?\.class"
    require(changed and all(re.fullmatch(family,n) for n in changed),
            "Unrelated class changes: "+str(sorted(n for n in changed if not re.fullmatch(family,n))[:20]))
    return {"scope":"COMPILED_TEST_CLASS_EQUIVALENCE_NOT_CERTIFICATION",
            "original_count":len(original),"recovery_count":len(actual),
            "original_inventory_sha256":digest(json.dumps(original,sort_keys=True).encode()),
            "recovery_inventory_sha256":digest(json.dumps(actual,sort_keys=True).encode()),
            "changed":[{"path":n,"original_sha256":original.get(n),"recovery_sha256":actual.get(n)} for n in sorted(changed)]}

def prepare():
    current=guard("admitted")
    old=read(OPLAN)
    inventory(old)
    runtime.verify_apk_metadata(Path("."))
    # Original normal debug variant, not version 112 source-only preview.
    for apk in (APP, TEST):
        metadata=apk.with_name("output-metadata.json")
        require(metadata.read_bytes()==(ORIGINAL/metadata).read_bytes(),"Debug variant metadata differs")
    equivalent=subprocess.check_output([
        sys.executable,"-B",str(COMPARATOR),str(ORIGINAL/APP),str(ORIGINAL/TEST),str(APP),str(TEST),
        str(Path(os.environ["ANDROID_HOME"])/"build-tools/36.0.0/apksigner")],text=True)
    report=json.loads(equivalent)
    require(report["scope"]=="DEBUG_PAYLOAD_EQUIVALENCE_ONLY_NOT_CERTIFICATION"
            and report["original_app_sha256"]==old["app_sha256"]
            and report["original_test_sha256"]==old["instrumentation_sha256"]
            and report["recovery_app_sha256"]==sha(APP)
            and report["recovery_test_sha256"]==sha(TEST), "APK equivalence proof differs")
    write(PAYLOAD,report)
    write(CLASS_PROOF,class_proof())
    require(runtime.toolchain()==read(ORIGINAL/OUT/"toolchain.json"),"Recovery toolchain differs from original")
    producer=Path(os.environ["RUNNER_TEMP"])/"nova112-shard8-model-evidence/producer-reuse.json"
    producer_receipt=read(producer)
    require(producer_receipt.get("scope")=="REUSED_EXACT_ADMITTED_INPUTS_ONLY"
            and producer_receipt.get("run")==52520375183
            and producer_receipt.get("artifact_id")==18151696824
            and producer_receipt.get("metadata_id")==18150049514,"Wrong approved input producer")
    OUT.mkdir(parents=True,exist_ok=True)
    shutil.copy2(ORIGINAL/OUT/"toolchain.json",OUT/"toolchain.json")
    # Staged shared device identity expectations from original exact preparation.
    (STAGE/OUT).mkdir(parents=True)
    for name in ("sdk.txt","android-release.txt","build-fingerprint.txt"):
        shutil.copy2(ORIGINAL/OUT/name,STAGE/OUT/name)
    plan={"schema":1,"scope":SCOPE,"execution":current,"source":current["source"],"tree":current["tree"],
          "run_id":current["run_id"],"original_plan_sha256":PLAN_SHA,"admission_sha256":sha(ADMISSION),
          "correction_source":CORRECTION,"shards":old["shards"],"expected_discovery_count":1729,
          "app_sha256":sha(APP),"instrumentation_sha256":sha(TEST),
          "toolchain_sha256":old["toolchain_sha256"],"equivalence_sha256":sha(PAYLOAD),
          "producer_receipt_sha256":sha(producer),"class_proof_sha256":sha(CLASS_PROOF)}
    write(PLAN,plan)
    with (OUT/"debug-inputs.sha256").open("x") as f:
        f.write(f"{plan['app_sha256']}  {APP}\n{plan['instrumentation_sha256']}  {TEST}\n")
    guard("ready")
    print("Exact original 230-case recovery selection staged; no aggregate authority.")

def discover():
    current=guard("ready")
    require(not DISCOVERY.exists() and not DISCOVERY_PROOF.exists(),"Discovery already exists")
    subprocess.run(["sha256sum","--check",str(OUT/"debug-inputs.sha256")],check=True)
    # Same verified disposable API37 toolchain, packages and runner as original.
    subprocess.run(["bash","scripts/verify_android17_device.sh",str(OUT)],check=True)
    require(subprocess.check_output(["adb","shell","getprop","ro.kernel.qemu"],text=True).strip()=="1","Not a disposable emulator")
    runtime.acquire_apks()
    with DISCOVERY.open("x") as f:
        subprocess.run(["adb","shell","am","instrument","-w","-r","-e","log","true",
                        "uk.co.traynor.privategallery.hiddenprototype.test/androidx.test.runner.AndroidJUnitRunner"],
                       check=True,stdout=f)
    original=inventory(read(OPLAN))
    found=discovered_cases(DISCOVERY.read_text())
    exact_cases(found,original,"Exact complete recovery APK discovery")
    subprocess.run(["sha256sum","--check",str(OUT/"debug-inputs.sha256")],check=True)
    write(DISCOVERY_PROOF,{"scope":"EXACT_RECOVERY_DISCOVERY_NOT_CERTIFICATION","execution":current,
                           "plan_sha256":sha(PLAN),"discovery_sha256":sha(DISCOVERY),"android_cases":len(found)})
    print("Exact recovery APK discovery: 1729/1729")

def retain():
    current=guard("ready")
    plan=read(PLAN)
    proof=read(DISCOVERY_PROOF)
    require(proof=={"scope":"EXACT_RECOVERY_DISCOVERY_NOT_CERTIFICATION","execution":current,
                   "plan_sha256":sha(PLAN),"discovery_sha256":sha(DISCOVERY),"android_cases":1729},
            "Discovery not authenticated for this execution")
    exact_cases(discovered_cases(DISCOVERY.read_text()),inventory(read(OPLAN)),"Exact recovery discovery")
    subprocess.run(["sha256sum","--check",str(OUT/"debug-inputs.sha256")],check=True)
    actual=runtime.verify_shard_reports(Path("."),STAGE,plan,8)
    require(len(actual)==230,"Incomplete shard 8")
    producer=Path(os.environ["RUNNER_TEMP"])/"nova112-shard8-model-evidence/producer-reuse.json"
    require(sha(producer)==plan["producer_receipt_sha256"],"Model producer receipt changed")
    require(class_proof()==read(CLASS_PROOF),"Compiled classes changed during recovery")
    EVIDENCE.mkdir()
    for path in (*[OUT/name for name in runtime.SHARD_REPORTS], OUT/"broad-results",
                 OUT/"tor-publication.json", OUT/"broad-vpn-observations", OUT/"sms-role",
                 *[runtime.BUILD/name for name in runtime.OTHER_REPORTS]):
        if path.exists():
            runtime.copy_proof(path,EVIDENCE)
    for p in (ADMISSION,PLAN,PAYLOAD,CLASS_PROOF,DISCOVERY,DISCOVERY_PROOF,OUT/"debug-inputs.sha256",
              OUT/"toolchain.json",OUT/"photo-package-verification.json",OUT/"tor-distribution.json",
              OUT/"ocr-distribution.json",OUT/"debug-alignment.txt",OUT/"android17-sdk.json",
              Path(os.environ["RUNNER_TEMP"])/"nova112-shard8-model-evidence/producer-reuse.json"):
        shutil.copy2(p,EVIDENCE/p.name)
    write(EVIDENCE/"receipt.json",{"schema":1,"scope":"SHARD8_RECOVERY_PASS_NOT_CERTIFICATION",
        "decision":"PASS","execution":current,"original_plan_sha256":PLAN_SHA,
        "execution_plan_sha256":sha(PLAN),"original_admission_sha256":sha(ADMISSION),
        "app_sha256":plan["app_sha256"],"instrumentation_sha256":plan["instrumentation_sha256"],
        "android_cases":sorted(actual),"files":runtime.artifact_manifest(EVIDENCE)})
    print("Recovered all 230 shard 8 cases; distinct recovery evidence only.")

if __name__=="__main__":
    require(len(sys.argv)==2 and sys.argv[1] in ("prepare","discover","retain"),"Unknown recovery operation")
    {"prepare":prepare,"discover":discover,"retain":retain}[sys.argv[1]]()
