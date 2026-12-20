#!/usr/bin/env python3
"""Exact model-free Restore Only synthetic journey. No real owner data in CI."""
import json, os, sys
from pathlib import Path
from xml.etree import ElementTree as ET

from run_novaos107_test_edition import CASES, verify_result, certificate, require, digest, run_tool
from run_novaos106_test_edition import adb, crash_log
from verify_novaos107_restore_only_probe import PACKAGE, ANDROID, check, check_apk

INSTALLER="NovaOS-2.6.0-Build107-Restore-Only.apk"

def test_manifest(path):
    root=ET.parse(path).getroot()
    require(root.get("package")==PACKAGE+".test","Wrong instrumentation package")
    nodes=root.findall("instrumentation")
    require(len(nodes)==1 and nodes[0].get(ANDROID+"targetPackage")==PACKAGE and
            nodes[0].get(ANDROID+"name")=="androidx.test.runner.AndroidJUnitRunner","Wrong instrumentation target")

def require_no_crashes():
    crash=adb("logcat","-b","crash","-d").stdout
    require(not any(line.strip() and not line.lstrip().startswith("---------") for line in crash.splitlines()),"Crash buffer is not empty")

def installed(package):
    return "package:"+package in adb("shell","pm","list","packages").stdout.splitlines()

def uninstall_fresh(package):
    adb("uninstall",package,check=False)
    require(not installed(package),"Stale package after uninstall")

def main(root):
    require(sys.flags.optimize==0,"Optimized verification forbidden")
    require(os.environ.get("GITHUB_REPOSITORY")=="traynor1987/Private-gallery-" and
            os.environ.get("GITHUB_REPOSITORY_ID")=="1374324372" and
            os.environ.get("GITHUB_ACTOR_ID")=="16270479" and os.environ.get("RUNNER_ENVIRONMENT")=="github-hosted",
            "Use only exact isolated owner workflow")
    apk=root/INSTALLER; tests=root/"instrumentation.apk"
    source=os.environ["GITHUB_SHA"]
    require(run_tool("git","rev-parse","HEAD").strip()==source,"Wrong source")
    lint_file=root/"lint-receipt.json"
    require(lint_file.is_file() and not lint_file.is_symlink(),"Missing reviewed lint receipt")
    lint=json.loads(lint_file.read_text())
    require(lint.get("decision")=="PASS" and lint.get("policy")=="existing restricted edition lint policy, distinct task names only","Lint denied")
    sha,test_sha=check_apk(apk),check_apk(tests)
    require((root/"SHA256SUMS").read_text()==f"{sha}  {INSTALLER}\n{test_sha}  instrumentation.apk\n","Builder hash mismatch")
    sdk=Path(os.environ["ANDROID_HOME"]); tools=sdk/"build-tools/36.0.0"
    certs=[]
    for path,label in ((apk,"installer"),(tests,"instrumentation")):
        run_tool(tools/"zipalign","-c","-P","16","4",path)
        certs.append(certificate(run_tool(tools/"apksigner","verify","--verbose","--print-certs",path)))
        manifest=root/(label+"-manifest.xml")
        manifest.write_text(run_tool(sdk/"cmdline-tools/latest/bin/apkanalyzer","manifest","print",path))
        (check if label=="installer" else test_manifest)(manifest)
    require(certs[0]==certs[1],"Mismatched disposable signers")
    require(adb("shell","getprop","ro.kernel.qemu").stdout.strip()=="1" and
            adb("shell","getprop","ro.build.version.sdk").stdout.strip()=="37","Wrong disposable emulator")
    for forbidden in ("uk.co.traynor.privategallery","uk.co.traynor.privategallery.testedition"):
        require(not installed(forbidden),"Other NovaOS package present")
    try:
        for idx,case in enumerate(CASES,1):
            for package in (PACKAGE+".test",PACKAGE): uninstall_fresh(package)
            adb("logcat","-b","crash","-c")
            require_no_crashes()
            require("Success" in adb("install",str(apk)).stdout and installed(PACKAGE),"Installer failed")
            require("Success" in adb("install","-t",str(tests)).stdout and installed(PACKAGE+".test"),"Instrumentation install failed")
            result=adb("shell","am","instrument","-w","-r","-e","class",case,
                       PACKAGE+".test/androidx.test.runner.AndroidJUnitRunner",check=False,timeout=600)
            output=result.stdout+result.stderr
            (root/f"case-{idx}.txt").write_text(output)
            require(result.returncode==0,"Instrumentation command failed")
            verify_result(output,case)
            require_no_crashes()
            for package in (PACKAGE+".test",PACKAGE): uninstall_fresh(package)
            require_no_crashes()
            require(digest(apk)==sha and digest(tests)==test_sha,"APK changed during journey")
        (root/"receipt.json").write_text(json.dumps({"source":source,"package":PACKAGE,"decision":"PASS",
            "scope":"RESTORE_ONLY_SYNTHETIC_NO_MODELS_NOT_RELEASE", "apk_sha256":sha,"instrumentation_sha256":test_sha,
            "test_signer_sha256":certs[0],"lint":lint,"cases":list(CASES)},sort_keys=True,indent=2)+"\n")
    finally:
        (root/"crashes.txt").write_text(adb("logcat","-b","crash","-d").stdout)
        adb("uninstall",PACKAGE+".test",check=False); adb("uninstall",PACKAGE,check=False)

if __name__=="__main__":
    main(Path(sys.argv[1]))
