#!/usr/bin/env python3
"""Stage the exact already-tested APK for private owner-only artifact retention.

This never signs, writes a release, uses a production key, or publishes. It is
called only by the separately reviewed, admitted Test Edition workflow.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

from photointelligence.stage_packaged_models import admission_pins
from run_novaos107_test_edition import (
    CASES, INSTALLER_NAME, certificate, digest, require, run_tool,
    verify_builder_receipt, verify_result,
)
from verify_novaos107_test_edition import check
from verify_novaos107_owned_runtime import gate as owned_runtime_gate, AAR_SHA256, NATIVE_PINS
from novaos_build107_package_receipt import verify_receipt
import verify_packaged_models as package_checks

ROOT = Path(__file__).resolve().parents[1]
ADMISSION_PATH = Path("docs/novaos107/photo-model-release-admission.json")
DELIVERY_PATH = Path("docs/novaos107/test-edition-private-delivery-approval.json")
OWNER = "traynor1987"
REPO = OWNER + "/Private-gallery-"
SCOPE = "private-owner-only-test-edition-artifact"
PACKAGE = "uk.co.traynor.privategallery.testedition"
BRANCH = "refs/heads/diagnostic/novaos107-test-edition-admitted-once"

def unique_json(path):
    def unique_pairs(items):
        result = {}
        for key, value in items:
            require(key not in result, "Duplicate receipt field")
            result[key] = value
        return result
    return json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique_pairs)

def regular_file(path):
    require(path.is_file() and not path.is_symlink(), "Missing or symlinked receipt: " + str(path))
    return path

def tracked_file(root, relative):
    require(not relative.is_absolute() and ".." not in relative.parts, "Unexpected receipt path")
    path = root / relative
    require(not any((root/Path(*relative.parts[:i])).is_symlink() for i in range(1,len(relative.parts)+1)),
            "Symlinked approval source")
    subprocess.run(["git","-C",str(root),"ls-files","--error-unmatch","--",str(relative)],
                   check=True,stdout=subprocess.DEVNULL)
    return regular_file(path)

def verify_record(record, admission, admission_sha):
    expected = {
        "schema": 1,
        "decision": "approved",
        "approved_by": OWNER,
        "scope": SCOPE,
        "package": PACKAGE,
        "version_code": 107,
        "model_admission_sha256": admission_sha,
        "candidate_source_commit": admission["approval"]["source_commit"],
    }
    require(set(record)==set(expected)|{"reviewer","review_receipt"}, "Unexpected private delivery record fields")
    require(all(record.get(key)==value for key,value in expected.items()), "Private delivery approval scope mismatch")
    for key in ("reviewer","review_receipt"):
        require(isinstance(record[key],str) and bool(record[key].strip()), "Missing independent delivery review receipt")

def verify_approval(root, reviewed_parent, expected_record_sha):
    require(sys.flags.optimize==0, "Optimized Python is forbidden")
    require(os.environ.get("GITHUB_REPOSITORY")==REPO and os.environ.get("RUNNER_ENVIRONMENT")=="github-hosted",
            "Use isolated repository CI only")
    require(os.environ.get("GITHUB_ACTOR")==OWNER and os.environ.get("GITHUB_TRIGGERING_ACTOR")==OWNER,
            "Private retention requires owner-authenticated workflow activation")
    require(os.environ.get("GITHUB_REF")==BRANCH, "Wrong private retention branch")
    require(os.environ.get("GITHUB_EVENT_NAME")=="push" and os.environ.get("GITHUB_RUN_ATTEMPT")=="1",
            "Private retention requires fresh owner push")
    sha=os.environ.get("GITHUB_SHA","")
    require(re.fullmatch(r"[0-9a-f]{40}",sha) is not None, "Invalid workflow source")
    require(re.fullmatch(r"[0-9a-f]{40}",reviewed_parent) is not None, "Invalid reviewed parent")
    require(re.fullmatch(r"[0-9a-f]{64}",expected_record_sha) is not None, "Private delivery review digest missing")
    event=unique_json(regular_file(Path(os.environ["GITHUB_EVENT_PATH"])))
    require(event.get("ref")==BRANCH and event.get("after")==sha and event.get("before")==reviewed_parent and
            all(event.get(k) is False for k in ("created","deleted","forced")) and
            event.get("repository",{}).get("full_name")==REPO and
            event["repository"].get("private") is True and
            event.get("sender",{}).get("login")==OWNER,
            "Private owner push required; public repository or actor mismatch")
    require(run_tool("git","-C",root,"rev-list","--parents","-n","1","HEAD").strip()==sha+" "+reviewed_parent,
            "Workflow must use exact reviewed parent and no merge")
    require(not run_tool("git","-C",root,"status","--porcelain=v1","--untracked-files=all").strip(),
            "Private delivery checkout is not clean")
    # No private result/APK access until both genuine admission and the explicit
    # exact reviewed private-delivery record are validated.
    admission_path=tracked_file(root,ADMISSION_PATH)
    admission=unique_json(admission_path)
    pins = admission_pins(admission)
    owned_runtime_gate()
    approval_path=tracked_file(root,DELIVERY_PATH)
    require(digest(approval_path)==expected_record_sha,"Private delivery review digest mismatch")
    record=unique_json(approval_path)
    verify_record(record,admission,digest(admission_path))
    return sha,record,pins

def verify_journey(result, source, pins):
    apk=result/"installer"/INSTALLER_NAME
    tests=result/"installer"/"instrumentation.apk"
    require(not (result/"installer").is_symlink() and not (result/"journey").is_symlink(),"Symlinked private result")
    apk_sha,test_sha=verify_builder_receipt(apk,tests,source,source)
    receipt=unique_json(regular_file(result/"journey"/"receipt.json"))
    require(receipt.get("decision")=="PASS" and receipt.get("source_sha")==source and
            receipt.get("apk_sha256")==apk_sha and receipt.get("instrumentation_sha256")==test_sha and
            receipt.get("cases")==list(CASES) and receipt.get("scope")=="Test Edition on disposable API37 only",
            "Private owner APK journey receipt does not match exact passing pair")
    for index, case in enumerate(CASES,1):
        verify_result(regular_file(result/"journey"/f"case-{index}.txt").read_text(),case)
    packaged_path=regular_file(result/"journey"/"packaged-models.json")
    packaged=unique_json(packaged_path)
    require(packaged.get("apk_sha256")==apk_sha,"Journey package-byte receipt mismatch")
    native=packaged.get("native")
    require(packaged.get("aar_sha256")==AAR_SHA256 and isinstance(native,dict) and
            set(native)==set(NATIVE_PINS) and all(isinstance(native[k],dict) and
            native[k].get("sha256")==v and type(native[k].get("bytes")) is int and native[k]["bytes"]>0
            for k,v in NATIVE_PINS.items()),"Journey owned-runtime package receipt mismatch")
    # Independently re-read the owner APK and hash every admitted model, notice
    # and native entry; a valid APK digest alone does not prove package contents.
    verified=verify_receipt(apk,packaged_path.read_bytes(),AAR_SHA256,pins,NATIVE_PINS,package_checks)
    require(verified==unique_json(regular_file(result/"installer"/"packaged-models.json")),
            "Builder and journey package receipts differ")
    tools=Path(os.environ["ANDROID_HOME"])/"build-tools/36.0.0"
    for path in (apk,tests):
        run_tool(tools/"zipalign","-c","-P","16","4",path)
        require(certificate(run_tool(tools/"apksigner","verify","--verbose","--print-certs",path))==
                receipt.get("test_signer_sha256"),"Owner installer signer does not match exact passing journey")
    check(regular_file(result/"journey"/"installer-manifest.xml"))
    require(digest(apk)==apk_sha and digest(tests)==test_sha,"Exact APK pair changed during owner-retention verification")
    return apk,apk_sha,receipt

def stage_owner(result, output, runner, source, reviewed_parent, approval_digest, pins):
    require(result.is_dir() and not result.is_symlink() and result.resolve().parent==runner and
            result.name.startswith("nova107-private-journey."),"Wrong runner-local passing result")
    require(output.resolve().parent==runner and not output.exists() and not output.is_symlink(),"Owner output must be new and runner-local")
    apk,apk_sha,receipt=verify_journey(result,source,pins)
    # Construct only the exact owner APK and small allowlisted receipts. No
    # instrumentation, keys, raw model files, AAR, logs or production outputs.
    scratch=Path(tempfile.mkdtemp(prefix="nova107-owner-stage.",dir=runner))
    reserved=False
    try:
        staged=scratch/INSTALLER_NAME
        shutil.copyfile(apk,staged)
        require(digest(staged)==apk_sha and digest(apk)==apk_sha,"Owner installer changed during staging")
        (scratch/"SHA256SUMS").write_text(f"{apk_sha}  {INSTALLER_NAME}\n")
        (scratch/"delivery-receipt.json").write_text(json.dumps({
            "scope":SCOPE,"source_sha":source,"reviewed_parent":reviewed_parent,
            "private_delivery_record_sha256":approval_digest,"apk_sha256":apk_sha,
            "test_signer_sha256":receipt["test_signer_sha256"],
            "complete_journey":receipt,
        },sort_keys=True,indent=2)+"\n")
        output.mkdir(mode=0o700)
        reserved=True
        for path in scratch.iterdir():
            path.rename(output/path.name)
    except BaseException:
        if reserved:
            shutil.rmtree(output)
        raise
    finally:
        shutil.rmtree(scratch)
    return apk_sha

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reviewed-parent",required=True)
    parser.add_argument("--delivery-digest",required=True)
    parser.add_argument("--result",type=Path)
    parser.add_argument("--output",type=Path)
    args=parser.parse_args()
    source,_,pins=verify_approval(ROOT,args.reviewed_parent,args.delivery_digest)
    if args.result is None and args.output is None:
        print("Exact reviewed private-owner retention gate passed; no APK accessed.")
        return
    require(args.result is not None and args.output is not None,"Specify both actual passing result and new owner output")
    runner=Path(os.environ["RUNNER_TEMP"]).resolve(strict=True)
    require(runner!=Path("/") and runner.is_dir(),"Invalid runner temp")
    os.umask(0o077)
    sha=stage_owner(args.result,args.output,runner,source,args.reviewed_parent,args.delivery_digest,pins)
    print("Private owner-only retention staged; exact tested APK SHA-256:",sha)

if __name__=="__main__":
    main()
