#!/usr/bin/env python3
"""Inactive, admission-first owned-runtime producer verification.

The exact V6 diagnostics are pinned but final source/model/native redistribution
admission is still required. The draft deliberately has no actual pin record.
"""
from __future__ import annotations
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import stat
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/"scripts/photointelligence"))
sys.path.insert(0,str(ROOT/"diagnostics/novaos107/owned-aar-review"))
from stage_packaged_models import admission_pins
from verify_packaged_models import AAR_SHA256, NATIVE_PINS
import owned_aar_inventory as owned

V6_RUN = 50632685075
V6_WRAPPER = "7ea4864ed5cdaaf1b037298b4a04607ff30b1cc2"
V6_BASE = "fffeea212701d8fa6a812d81c136121ccbdd42d5"
V6_WORKFLOW_SHA256 = "95ab45fd4dafd122a51785575dc3910601c519a584378a5ed717cf7fca30e191"
# Independently retained diagnostic identity; this is NOT distribution admission.
V6_IDENTITY = {
    "v6_artifact_id": 17372871454,
    "v6_artifact_sha256": "078d822397ffae955639f52e82386f688873cc4f8233366137f7d1f85e09811c",
    "v6_merge_report_sha256": "e26bad4878b5146e8efee3ebadea05e74c2540efa78c779b987ab79cd805a629",
    "aar_size": 41165668,
    "canonical_classes_jar": {"sha256": "933c0be53d56cd88948f6b47e52f5686e30f3044c099827df65f2c855daad134", "size": 235402},
    "aar_sha256": "8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e",
    "native_sha256": {
        "arm64-v8a/libonnxruntime.so": "51e1f8b84883a44a49f8e1df06b9b0056fbcfad724b6a6b8013d855774026cab",
        "arm64-v8a/libonnxruntime4j_jni.so": "d6fbd689a40b315c6748b6e7e2b359479df08fefc0be2530a36145b6c52cd7a2",
        "x86_64/libonnxruntime.so": "53086f5b2bc50838cebe064af8a7ce826b7d579bcf1f18c942dba99ce2723501",
        "x86_64/libonnxruntime4j_jni.so": "0f56c31438a06aa16450667ddf4a883032fd1a7e0d9e440c60c232a6dfc9f708"
    }
}
RECIPE_SHA256 = "d3d2b77f99e2b966673e2cc1ab921fd4abd295df7c6b3e45f16789bf0d380966"
HELPER_SHA256 = "ff1c77c950e1bce83915d0e611aea5834af3d4fa18753f4157b55cc1e4934193"
V5 = {
    "arm64-v8a": {"id": 17367879241, "sha256": "10d6ab92d4f6614e4b9cc3c9d5c5f374debc1802f2d4c351d48a5b1ff50f03ce"},
    "x86_64": {"id": 17368430888, "sha256": "4495ddbfd3c8f9167916770afc82efa6d925cf73acbe2be178548e733a94b722"},
}
NATIVES = {f"{abi}/{name}" for abi in owned.ABIS for name in owned.NAMES}
CHECKS = {
    "ort.why-extract.tsv","jni.why-extract.tsv","native-link-commands.txt",
    "vcpkg-status.txt","source-manifest-sha256.txt","downloaded-source-and-tool-sha256.txt","native-tool-sha256.txt",
}
PIN_RECORD = ROOT/"docs/novaos107/owned-runtime-production-pins.json"
RECIPE = ROOT/"scripts/photointelligence/rebuilt-test-runtime-recipes/owned-runtime-v6-build.txt"
HELPER = ROOT/"diagnostics/novaos107/owned-aar-review/owned_aar_inventory.py"

def need(value, message):
    if not value:
        raise ValueError(message)

def digest(raw):
    return hashlib.sha256(raw).hexdigest()

def read_bounded(path, maximum):
    fd=os.open(path,os.O_RDONLY | getattr(os,"O_NOFOLLOW",0))
    with os.fdopen(fd,"rb") as stream:
        info=os.fstat(stream.fileno())
        need(stat.S_ISREG(info.st_mode) and 0<info.st_size<=maximum,"Nonregular or oversized input")
        raw=stream.read(maximum+1)
        need(len(raw)==info.st_size and len(raw)<=maximum,"Input changed during verification")
        return raw

def verify_v6_identity(record):
    need(all(record.get(k)==v for k,v in V6_IDENTITY.items()),
         "V6 exact diagnostic identity mismatch")

def gate():
    # Existing admission always remains mandatory; no candidate diagnostic can approve this.
    canonical=owned.parse_json(read_bounded(ROOT/"docs/novaos107/photo-model-release-admission.json",5_000_000))
    admission_pins(canonical)
    runtime=canonical.get("runtime")
    need(isinstance(runtime,dict),"Canonical runtime missing")
    selection=runtime.get("owned_source")
    need(isinstance(selection,dict) and selection.get("kind")=="novaos-owned-two-abi-v6-reviewed",
         "Canonical admission has not selected the reviewed owned-source runtime")
    pin_raw=read_bounded(PIN_RECORD,100_000)
    need(selection.get("review_record_sha256")==digest(pin_raw),"Exact owned-runtime review record mismatch")
    p=owned.parse_json(pin_raw)
    need(isinstance(p,dict) and p.get("schema")==1 and p.get("status")=="reviewed","Owned-runtime pins not reviewed")
    need(p.get("v6_run")==V6_RUN and p.get("v6_wrapper")==V6_WRAPPER and p.get("v6_workflow_sha256")==V6_WORKFLOW_SHA256,
         "Wrong V6 provenance")
    verify_v6_identity(p)
    need(p.get("v5_artifacts")==V5 and p.get("recipe_sha256")==RECIPE_SHA256 and p.get("merge_helper_sha256")==HELPER_SHA256,
         "Pinned source recipe or V5 predecessor mismatch")
    need(owned.valid_sha(p.get("aar_sha256")) and runtime.get("aar_sha256")==p["aar_sha256"]==AAR_SHA256,
         "Whole AAR does not match approved canonical/post-package runtime pin")
    need(type(p.get("aar_size")) is int and 0<p["aar_size"]<=owned.MAX_ZIP,"Missing exact reviewed AAR size")
    native=p.get("native_sha256")
    need(isinstance(native,dict) and set(native)==NATIVES and all(owned.valid_sha(v) for v in native.values())
         and native==NATIVE_PINS,"Native ABI pins differ from exact post-package verifier")
    need(p.get("prefab_allowlist")==[],"V6 reviewed empty prefab allowlist required")
    # The currently admitted publisher AAR cannot be relabelled as source-owned.
    need(p["aar_sha256"]!="04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2",
         "Publisher AAR rejected on owned-source route")
    need(digest(read_bounded(RECIPE,100_000))==RECIPE_SHA256 and digest(read_bounded(HELPER,100_000))==HELPER_SHA256,
         "Reviewed V6 build block or merge helper changed")
    return p

def verify_evidence(p, evidence):
    prior={}
    for abi,item in V5.items():
        raw=read_bounded(evidence/f"{abi}-v5.zip",20_000_000)
        # Verify artifact and exact source ABI provenance; unpack nothing to disk.
        owned.read_v5_evidence(raw,item["sha256"],abi)
        prior[abi]=raw
    v6=read_bounded(evidence/"v6.zip",20_000_000)
    need(digest(v6)==p["v6_artifact_sha256"],"V6 artifact SHA mismatch")
    entries=owned.read_entries(v6)
    prov=entries.get("provenance.txt",b"")
    expected=f"scope=OWNED_RUNTIME_SOURCE_REPEAT_DIAGNOSTIC_ONLY\nrelease_admitted=false\nrun={V6_RUN}\nwrapper={V6_WRAPPER}\nbase={V6_BASE}\nV5_run={owned.V5_RUN}\n".encode()
    need(prov==expected,"V6 exact provenance mismatch")
    report_raw=entries.get("owned-aar-merge-report.json",b"")
    need(digest(report_raw)==p["v6_merge_report_sha256"],"V6 exact merge report mismatch")
    report=owned.parse_json(report_raw)
    need(report.get("scope")=="OWNED_SOURCE_AAR_MERGE_DIAGNOSTIC_ONLY" and report.get("release_admitted") is False
         and report.get("binary_retained") is False and report.get("prefab_allowlist")==[],"Unexpected V6 diagnostic evidence scope")
    need(report.get("ort_source_commit")==owned.ORT_COMMIT and report.get("v5_run")==owned.V5_RUN and report.get("v5_wrapper")==owned.V5_WRAPPER,
         "V6 source or V5 linkage mismatch")
    need(report.get("hypothetical_canonical_aar_sha256")==p["aar_sha256"] and report.get("hypothetical_canonical_aar_size")==p["aar_size"],
         "V6 prospective merged AAR differs from reviewed exact pins")
    merged=owned.read_inventory(json.dumps(report["merged_entry_inventory"]))
    need(merged.get("classes.jar")==p["canonical_classes_jar"],"V6 canonical classes.jar mismatch")
    native={name.removeprefix("jni/"):row["sha256"] for name,row in merged.items() if name.startswith("jni/")}
    need(native==p["native_sha256"],"V6 merged JNI digest mismatch")
    for abi in owned.ABIS:
        rep=owned.parse_json(entries.get(f"{abi}-repeat-comparison.json",b""))
        checks=rep.get("evidence_checks")
        need(rep.get("abi")==abi and isinstance(checks,dict) and set(checks)==CHECKS,"V6 per-ABI repeat checks missing")
        for row in checks.values():
            need(isinstance(row,dict) and row.get("exact") is True and owned.valid_sha(row.get("current_sha256"))
                 and row["current_sha256"]==row.get("v5_sha256"),"V6 source/linker/tool evidence mismatch")
        want=rep.get("verified_input",{}).get("native_entry_inventory")
        need(want==report["inputs"][abi]["native_entry_inventory"],"V6 per-ABI native evidence mismatch")
    return prior,report

def emit(p,evidence,work,destination):
    prior,reference=verify_evidence(p,evidence)
    inputs={abi:owned.bounded_file(work/f"{abi}.aar") for abi in owned.ABIS}
    report=owned.inspect_pair(inputs["arm64-v8a"],inputs["x86_64"],prior["arm64-v8a"],prior["x86_64"],
                              V5["arm64-v8a"]["sha256"],V5["x86_64"]["sha256"],set())
    # Raw AAR ZIP timestamps are not evidence identity. Verify exact canonical
    # entries and all JNI bytes against the independently reviewed V6 metadata.
    for key in ("hypothetical_canonical_aar_sha256","hypothetical_canonical_aar_size","merged_entry_inventory",
                "canonical_java_entry_inventory","canonical_archive_method","prefab_allowlist"):
        need(report[key]==reference[key],"Reproduced canonical AAR differs: "+key)
    # Same reviewed deterministic merge: only after identical normalized inventory.
    verified={abi:owned.verify_input(abi,inputs[abi],prior[abi],V5[abi]["sha256"],set()) for abi in owned.ABIS}
    ac,an,aj,_,_=verified["arm64-v8a"]
    xc,xn,xj,_,_=verified["x86_64"]
    need(ac==xc and aj==xj and not (set(an)&set(xn)),"Unsafe merged entry disagreement")
    merged={**ac,"classes.jar":owned.canonical_zip(aj),**an,**xn}
    need(owned.inventory(merged)==reference["merged_entry_inventory"],"Final merged entry inventory differs")
    raw=owned.canonical_zip(merged)
    need(len(raw)==p["aar_size"] and digest(raw)==p["aar_sha256"]==AAR_SHA256,"Final exact AAR mismatch")
    fd=os.open(destination,os.O_CREAT|os.O_EXCL|os.O_WRONLY|getattr(os,"O_NOFOLLOW",0),0o600)
    try:
        with os.fdopen(fd,"wb") as stream:
            stream.write(raw); stream.flush(); os.fsync(stream.fileno())
        need(digest(read_bounded(destination,owned.MAX_ZIP))==p["aar_sha256"],"Written AAR digest mismatch")
    except BaseException:
        destination.unlink(missing_ok=True)
        raise
    print("Verified exact reviewed owned-runtime AAR retained in private runner scratch only")

def main():
    a=argparse.ArgumentParser(description=__doc__)
    a.add_argument("mode",choices=("gate","verify","emit"))
    a.add_argument("--evidence",type=Path)
    a.add_argument("--work",type=Path)
    a.add_argument("--output",type=Path)
    args=a.parse_args()
    p=gate()
    if args.mode=="gate":
        print(json.dumps({"v5":V5,"v6":{"id":p["v6_artifact_id"],"sha256":p["v6_artifact_sha256"]}}))
        return
    need(args.evidence is not None,"Exact evidence directory required")
    if args.mode=="verify":
        verify_evidence(p,args.evidence)
        print("Owned runtime evidence verified; no AAR emitted")
    else:
        need(args.work is not None and args.output is not None,"Private merge inputs/output required")
        need(os.environ.get("GITHUB_REPOSITORY")=="traynor1987/Private-gallery-" and os.environ.get("RUNNER_ENVIRONMENT")=="github-hosted","Private GitHub-owned runner required")
        runner=Path(os.environ.get("RUNNER_TEMP","/"))
        need(runner.is_absolute() and runner!=Path("/") and runner.resolve()==runner,"Private canonical runner directory required")
        for actual,want in ((args.evidence,runner/"nova107-reviewed-runtime-evidence"),
                            (args.work,runner/"nova107-owned-repeat"/"private"),(args.output,runner/"nova107-reviewed-runtime.aar")):
            need(actual==want and actual.resolve()==want,"Exact private runner-only path required")
        emit(p,args.evidence,args.work,args.output)

if __name__=="__main__":
    main()
