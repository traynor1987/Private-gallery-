"""Inactive dual-provenance verifier. No release authorization or signer access.

The old seven shards retain their original run/plan; shard 4 must use its
own genuine recovery run/plan. Never edit or relabel a received report.
"""
import json
from hashlib import sha256
from pathlib import Path
from shutil import copytree,copy2
import os
from novaos_security_shard_runtime import (BUILD, OUT, APP, TEST, JVM,
    verify_apk_metadata, verify_input_hashes, verify_shard_reports)
from verify_novaos99_full_evidence import (require, exact_cases, xml_cases,
    discovered_cases, verify)
from recovery_payload import compare, cert

CHANGE_KEYS={"source","tree","run_id","app_sha256","instrumentation_sha256","discovery_sha256","model_package_receipt_sha256"}
OLD_SHARDS={1,2,3,5,6,7,8}
RECOVERY_SHARD=4
# Real protected recovery pins must be set by reauthentication after the run;
# a diagnostic or synthetic receipt cannot activate this policy.
RECOVERY_RUN=None
RECOVERY_SOURCE=None
RECOVERY_TREE=None
RECOVERY_WORKFLOW=None
RECOVERY_ARTIFACT=None
RECOVERY_ARCHIVE_SHA256=None
INDEPENDENT_REVIEW_SHA256=None

def complete_pins():
    import re
    return (type(RECOVERY_RUN) is int and RECOVERY_RUN>0
            and type(RECOVERY_WORKFLOW) is int and RECOVERY_WORKFLOW>0
            and type(RECOVERY_ARTIFACT) is int and RECOVERY_ARTIFACT>0
            and all(isinstance(x,str) and re.fullmatch("[0-9a-f]{40}",x) for x in (RECOVERY_SOURCE,RECOVERY_TREE))
            and all(isinstance(x,str) and re.fullmatch("[0-9a-f]{64}",x) for x in (RECOVERY_ARCHIVE_SHA256,INDEPENDENT_REVIEW_SHA256)))

def validate_plan(original,recovery,source,tree,run):
    require(original.keys()==recovery.keys(),"Recovery plan schema differs")
    require(all(recovery[k]==original[k] for k in original.keys()-CHANGE_KEYS),
            "Recovery plan changes product, coverage, partition, model or toolchain")
    require(recovery["source"]==source and recovery["tree"]==tree and str(recovery["run_id"])==str(run)
            and source!=original["source"] and tree!=original["tree"]
            and str(run)!=str(original["run_id"]),"Recovery execution must have genuine separate provenance")
    require(recovery["app_sha256"]!=original["app_sha256"]
            and recovery["instrumentation_sha256"]!=original["instrumentation_sha256"]
            and recovery["model_package_receipt_sha256"]!=original["model_package_receipt_sha256"],
            "Recovery requires separate disposable debug pair")
    import re
    require(all(isinstance(recovery[k],str) and re.fullmatch("[0-9a-f]{64}",recovery[k])
                for k in ("app_sha256","instrumentation_sha256","discovery_sha256","model_package_receipt_sha256")),"Invalid recovery input digests")
    shards = recovery["shards"]
    require([s["shard"] for s in shards]==list(range(1,9)),"Invalid full shard inventory")
    want={c for s in shards for w in s["work"] for c in w["cases"]}
    count=sum(len(w["cases"]) for s in shards for w in s["work"])
    require(count==len(want)==1743 and len(set(recovery["jvm_cases"]))==len(recovery["jvm_cases"])==1404,
            "Wrong full exact inventory")
    recovery_work=next(s["work"] for s in shards if s["shard"]==4)
    require(sum(len(w["cases"]) for w in recovery_work)==196
            and [w["fixture"] for w in recovery_work if w["fixture"]]==["sms-role"],
            "Recovery must cover all shard-4 cases and its exact dedicated SMS fixture")

def hash_file(path):
    with path.open("rb") as stream:
        from hashlib import file_digest
        return file_digest(stream,"sha256").hexdigest()

def verify_recovery_pair(original_shared,new_shared,original,recovery,apksigner):
    from novaos_build107_package_receipt import from_reviewed_checkout
    model_proofs=[]
    checkout=Path(__file__).resolve().parents[3]
    for shared,plan in ((original_shared,original),(new_shared,recovery)):
        verify_apk_metadata(shared)
        verify_input_hashes(shared,plan)
        require(hash_file(shared/APP)==plan["app_sha256"] and hash_file(shared/TEST)==plan["instrumentation_sha256"],
                "Actual APK bytes differ from plan")
        require(hash_file(shared/OUT/"discovery.txt")==plan["discovery_sha256"]
                and hash_file(shared/OUT/"toolchain.json")==plan["toolchain_sha256"],"Discovery or toolchain bytes changed")
        receipt=shared/OUT/"photo-package-verification.json"
        require(hash_file(receipt)==plan["model_package_receipt_sha256"],"Model package receipt digest changed")
        model_proofs.append(from_reviewed_checkout(checkout,shared/APP,receipt,plan))
    require({k:v for k,v in model_proofs[0].items() if k!="apk_sha256"}==
            {k:v for k,v in model_proofs[1].items() if k!="apk_sha256"},"Model or native payload proof differs")
    a=cert(apksigner,original_shared/APP)
    b=cert(apksigner,new_shared/APP)
    require(a==cert(apksigner,original_shared/TEST) and b==cert(apksigner,new_shared/TEST) and a!=b,
            "Wrong or reused disposable debug signer")
    members=compare(original_shared/APP,new_shared/APP)
    old_cases=discovered_cases((original_shared/OUT/"discovery.txt").read_text())
    new_cases=discovered_cases((new_shared/OUT/"discovery.txt").read_text())
    want={c for s in original["shards"] for w in s["work"] for c in w["cases"]}
    exact_cases(old_cases,want,"Original APK discovery")
    exact_cases(new_cases,want,"Recovered APK discovery")
    # The recovery compiler must also retain actual exact JVM test results.
    exact_cases(xml_cases(new_shared/JVM),set(original["jvm_cases"]),"Recovered compiler JVM inventory")
    return members

def mixed_full_proof(staging,original_shared,recovered_shared,original_paths,recovered_path,original,recovery):
    """All old source-bound fixtures remain old; only the newly checked SMS fixture is recovered.
    The broad XML files are not edited or re-labelled. Run the same original aggregate verifier
    after each shard's raw reports have been separately verified against its actual plan.
    """
    require(set(original_paths)==OLD_SHARDS,"Missing or additional original shard paths")
    copytree(original_shared/BUILD,staging/BUILD)
    paths={**original_paths,RECOVERY_SHARD:recovered_path}
    all_cases=set()
    for n,archive in sorted(paths.items()):
        active_shared,plan=(recovered_shared,recovery) if n==RECOVERY_SHARD else (original_shared,original)
        cases=verify_shard_reports(archive,active_shared,plan,n)
        want={c for s in plan["shards"] if s["shard"]==n for w in s["work"] for c in w["cases"]}
        require(cases==want and not all_cases.intersection(cases),"Cross-run case overlap or incomplete report")
        all_cases.update(cases)
        for directory in sorted((archive/OUT/"broad-results").iterdir()):
            copytree(directory,staging/OUT/"broad-results"/f"batch-{n}-{directory.name[6:]}")
        for task in plan["shards"][n-1]["work"]:
            fixture=task["fixture"]
            require(n!=RECOVERY_SHARD or fixture in (None,"sms-role"),"Source-bound fixture cannot cross recovery boundary")
            if fixture=="native-routes":
                copy2(archive/OUT/"tor-publication.json",staging/OUT)
                copytree(archive/BUILD/"hidden-space",staging/BUILD/"hidden-space")
            elif fixture=="evidence-locker":
                copytree(archive/BUILD/"evidence179",staging/BUILD/"evidence179")
            elif fixture=="process-restarts":
                copytree(archive/BUILD/"acceptance-diagnostics/hidden-browser-preflight",
                         staging/BUILD/"acceptance-diagnostics/hidden-browser-preflight")
                for folder in ("launcher-process-70","backup-restart62"):
                    copytree(archive/BUILD/"home2-evidence"/folder,staging/BUILD/"home2-evidence"/folder)
            elif fixture=="sms-role":
                copytree(archive/OUT/"sms-role",staging/OUT/"sms-role")
            elif fixture=="guardian":
                from verify_novaos99_full_evidence import GUARDIAN_REPORTS
                for folder in GUARDIAN_REPORTS.values():
                    copytree(archive/BUILD/"home2-evidence"/folder,staging/BUILD/"home2-evidence"/folder)
    require(len(all_cases)==1743,"Incomplete combined Android inventory")
    from contextlib import redirect_stdout
    from io import StringIO
    previous=Path.cwd()
    try:
        os.chdir(staging)
        with redirect_stdout(StringIO()):
            verify(BUILD,original["source"],original["tree"],whats_up_build100=True,sms_role=True)
        local_receipt=OUT/"receipt.json"
        result=json.loads(local_receipt.read_text())
        local_receipt.unlink()
    finally:
        os.chdir(previous)
    require(result["android_cases"]==1743 and result["jvm_cases"]==1404 and result["decision"]=="PASS",
            "Original aggregate fixture verifier rejected combined evidence")
    # Original verifier result is a local proof, not original run success. Keep the distinct provenance.
    return {"scope":"DUAL_PROVENANCE_LOCAL_PROOF_NOT_AUTHORITY","original_source":original["source"],
            "recovery_source":recovery["source"],"original_run":original["run_id"],
            "recovery_run":recovery["run_id"],"android_cases":1743,"jvm_cases":1404,
            "original_android":1547,"recovered_android":196,"full_fixture_checks":{k:v for k,v in result.items() if k not in {"source_sha","source_tree","decision","version_code","version_name"}}}

def require_release_admission():
    # Until the separate workflow, exact receipts, and independent review are available,
    # absolutely no callers may use this module to authorize a signing rehearsal.
    require(complete_pins(),"Recovery evidence and independent review are not admitted")
    raise ValueError("Inactive staging: authenticated hosted approval integration not deployed")
