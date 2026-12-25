#!/usr/bin/env python3
"""Build 109 owner-only isolated Test Edition journey; never signs or publishes.

Run after approved packaging, using the exact independently signed owner APK
and matching instrumentation APK. Requires an API 37 disposable emulator.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
from xml.etree import ElementTree as ET

from run_novaos106_test_edition import PACKAGE, adb, install_fresh, crash_log
from verify_novaos109_test_edition import check
from photointelligence.stage_packaged_models import admission_pins

ROOT = Path(__file__).resolve().parents[1]
PRODUCTION_CERT = "94f2bfc6567f26d067d29077111cfd0ce86d38263c642ad115e43365f05b0d17"
ANDROID = "{http://schemas.android.com/apk/res/android}"
INSTALLER_NAME = "NovaOS-2.6.6-Build109-Test-Edition.apk"
CASES = (
    "uk.co.traynor.privategallery.core.backup.TestEditionFirstLaunchTest#freshLauncherCreatesPinOpensWorkspaceAndImportsPortableArchive",
    "uk.co.traynor.privategallery.core.backup.TestEditionIsolation107Test#bothSpacesReencryptMediaCollectionsNotesAndPreferencesOnReplacementDevice",
    "uk.co.traynor.privategallery.core.backup.TestEditionIsolation107Test#restoredOptInsCannotActivateDeviceIntegration",
    "uk.co.traynor.privategallery.core.backup.BackupRuntimeTest#readerSevenRestoresOptInNovaConversationWithoutReplacingOrCrossingSpaces",
)

def require(condition, message):
    if not condition:
        raise ValueError(message)

def run_tool(*args):
    return subprocess.run([str(x) for x in args],check=True,text=True,capture_output=True,timeout=180).stdout

def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream,"sha256").hexdigest()

def verify_builder_receipt(apk, tests, expected_source, actual_source):
    """Bind the selected pair to the builder's exact checkout and byte inventory."""
    require(re.fullmatch(r"[0-9a-f]{40}", expected_source or "") is not None and
            actual_source == expected_source, "Wrong journey source commit")
    require(apk.name == INSTALLER_NAME and tests.name == "instrumentation.apk" and
            apk.parent.resolve() == tests.parent.resolve(), "Unexpected builder APK pair")
    root = apk.parent
    receipt = root/"source-sha.txt"
    sums = root/"SHA256SUMS"
    require(all(p.is_file() and not p.is_symlink() for p in (apk, tests, receipt, sums)),
            "Missing or symlinked builder output")
    require(receipt.read_text() == expected_source+"\n", "Builder source receipt mismatch")
    apk_sha, test_sha = digest(apk), digest(tests)
    require(sums.read_text() == f"{apk_sha}  {INSTALLER_NAME}\n{test_sha}  instrumentation.apk\n",
            "Builder SHA256SUMS mismatch")
    return apk_sha, test_sha

def certificate(report):
    require("Number of signers: 1" in report.splitlines(),"Expected exactly one signer")
    certs=re.findall(r"(?m)^Signer #1 certificate SHA-256 digest: ([0-9a-fA-F]{64})\s*$",report)
    require(len(certs)==1,"Missing exact signer fingerprint")
    value=certs[0].lower()
    require(value!=PRODUCTION_CERT,"Production certificate is forbidden in Test Edition")
    return value

def verify_test_manifest(path):
    root=ET.parse(path).getroot()
    require(root.get("package")==PACKAGE+".test","Wrong instrumentation package")
    nodes=root.findall("instrumentation")
    require(len(nodes)==1,"Expected one instrumentation runner")
    node=nodes[0]
    require(node.get(ANDROID+"targetPackage")==PACKAGE,"Wrong instrumentation target")
    require(node.get(ANDROID+"name")=="androidx.test.runner.AndroidJUnitRunner","Wrong instrumentation runner")

def verify_result(output, case):
    require("INSTRUMENTATION_CODE: -1" in output and re.search(r"(?m)^OK \(1 test\)\s*$",output),"Instrumentation did not pass exactly one test")
    require(not re.search(r"(?m)^INSTRUMENTATION_STATUS_CODE: -(?:1|2|3|4)\s*$",output),"Failed, ignored or skipped method")
    require("FAILURES!!!" not in output and "INSTRUMENTATION_FAILED" not in output,"Instrumentation failure")
    started=[]; passed=[]; data={}
    for line in output.splitlines():
        if line.startswith("INSTRUMENTATION_STATUS: "):
            key,_,value=line.removeprefix("INSTRUMENTATION_STATUS: ").partition("=")
            data[key]=value
        elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            code=line.split(": ",1)[1]
            if code in ("1","0"):
                identity=data.get("class","")+"#"+data.get("test","")
                (started if code=="1" else passed).append(identity)
            data={}
    require(started==[case] and passed==[case],"Unexpected method inventory")

def wait_for_workspace_label(label, evidence, timeout=150):
    """Require a live semantic node, not the legacy dump command's success wording."""
    dump = "/data/local/tmp/novaos109-workspace.xml"
    deadline = time.monotonic() + timeout
    last_summary = ""
    while time.monotonic() < deadline:
        adb("shell", "rm", "-f", dump)
        try:
            result = adb("shell", "uiautomator", "dump", dump, check=False, timeout=35)
            raw = adb("exec-out", "cat", dump, check=False, timeout=20)
            last_summary = (result.stdout + result.stderr).strip()
            if result.returncode == 0 and raw.returncode == 0:
                root = ET.fromstring(raw.stdout)
                (evidence/"workspace-last.xml").write_text(raw.stdout)
                nodes = [n for n in root.iter("node") if n.get("package") == PACKAGE]
                last_summary += " / labels: " + repr([(n.get("text"), n.get("content-desc")) for n in nodes if n.get("text") or n.get("content-desc")])
                for node in nodes:
                    if label in (node.get("text"), node.get("content-desc")):
                        print(f"Verified live Test Edition label: {label}", flush=True)
                        return node
        except (ET.ParseError, subprocess.TimeoutExpired) as error:
            last_summary = str(error)
        if f"Process: {PACKAGE}," in crash_log():
            break
        time.sleep(1)
    print(f"Workspace label {label!r} not found; last probe: {last_summary}", flush=True)
    focus = adb("shell", "dumpsys", "window", "windows", check=False).stdout
    print("\n".join(line for line in focus.splitlines() if "mCurrentFocus" in line or "mFocusedApp" in line), flush=True)
    print(crash_log(), flush=True)
    raise AssertionError(f"Test Edition did not display {label!r}")


def check_workspace(apk, evidence):
    install_fresh(apk)
    adb("logcat", "-b", "crash", "-c")
    adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
    adb("shell", "wm", "dismiss-keyguard")
    component = f"{PACKAGE}/uk.co.traynor.privategallery.TestEditionLauncherActivity"
    start = adb("shell", "am", "start", "-W", "-n", component,
                "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER")
    print(start.stdout, flush=True)
    require("Status: ok" in start.stdout, start.stdout + start.stderr)
    node = wait_for_workspace_label("Open Test Workspace", evidence)
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.attrib["bounds"]))
    require(x2 > x1 and y2 > y1, "Workspace action has empty bounds")
    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
    wait_for_workspace_label("Set up NovaOS", evidence)
    print("Fresh Test Edition opened its first-launch PIN screen.", flush=True)


def main():
    require(sys.flags.optimize == 0, "Optimization disables verification assertions")
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("apk",type=Path)
    cli.add_argument("tests",type=Path)
    cli.add_argument("exact_ort_aar",type=Path)
    cli.add_argument("evidence",type=Path)
    args=cli.parse_args()
    # Refuse pending before touching APKs, emulator, or credentials.
    admission_pins(json.loads((ROOT/"docs/novaos107/photo-model-release-admission.json").read_text()))
    require(os.environ.get("GITHUB_REPOSITORY")=="traynor1987/NovaOS-Test-Delivery" and
            os.environ.get("GITHUB_REPOSITORY_ID")=="1511445943" and
            os.environ.get("RUNNER_ENVIRONMENT")=="github-hosted","Use isolated repository CI only")
    source_sha = os.environ.get("NOVAOS_TEST_SOURCE")
    require(run_tool("git","-C",ROOT,"rev-parse","HEAD^{tree}").strip()==os.environ.get("NOVAOS_TEST_TREE"),"Wrong exact source tree")
    actual_source = run_tool("git","-C",ROOT,"rev-parse","HEAD").strip()
    require(not run_tool("git","-C",ROOT,"status","--porcelain=v1","--untracked-files=all").strip(),
            "Journey checkout is not clean")
    apk_sha,test_sha = verify_builder_receipt(args.apk,args.tests,source_sha,actual_source)
    args.evidence.mkdir(mode=0o700,parents=False,exist_ok=False)
    sdk=Path(os.environ["ANDROID_HOME"])
    tools=sdk/"build-tools/36.0.0"
    analyzer=sdk/"cmdline-tools/latest/bin/apkanalyzer"
    for path,label in ((args.apk,"installer"),(args.tests,"instrumentation")):
        run_tool(tools/"zipalign","-c","-P","16","4",path)
        report=run_tool(tools/"apksigner","verify","--verbose","--print-certs",path)
        manifest=run_tool(analyzer,"manifest","print",path)
        (args.evidence/(label+"-signature.txt")).write_text(report)
        (args.evidence/(label+"-manifest.xml")).write_text(manifest)
    cert=certificate((args.evidence/"installer-signature.txt").read_text())
    require(cert==certificate((args.evidence/"instrumentation-signature.txt").read_text()),"Signers differ")
    check(args.evidence/"installer-manifest.xml")
    verify_test_manifest(args.evidence/"instrumentation-manifest.xml")
    packaged=run_tool("python3",ROOT/"scripts/photointelligence/verify_packaged_models.py",args.apk,args.exact_ort_aar)
    (args.evidence/"packaged-models.json").write_text(packaged)
    require(json.loads(packaged)["apk_sha256"]==apk_sha,"Package receipt changed")
    require(adb("shell","getprop","ro.kernel.qemu").stdout.strip()=="1" and
            adb("shell","getprop","ro.build.version.sdk").stdout.strip()=="37","Wrong device")
    # The installed production package must not exist on this disposable runner.
    require(not adb("shell","pm","path","uk.co.traynor.privategallery",check=False).stdout.strip(),"Production package present")
    try:
        check_workspace(args.apk, args.evidence)
        for i,case in enumerate(CASES,1):
            install_fresh(args.apk)
            adb("uninstall",PACKAGE+".test",check=False)
            require("Success" in adb("install","-t",str(args.tests)).stdout,"Instrumentation install failed")
            result=adb("shell","am","instrument","-w","-r","-e","class",case,
                       PACKAGE+".test/androidx.test.runner.AndroidJUnitRunner",check=False,timeout=600)
            output=result.stdout+result.stderr
            (args.evidence/f"case-{i}.txt").write_text(output)
            print(f"Exact test {case}:\n{output}", flush=True)
            require(result.returncode==0,"Instrumentation command failed")
            verify_result(output,case)
            require(digest(args.apk)==apk_sha and digest(args.tests)==test_sha,"APK changed during testing")
        (args.evidence/"receipt.json").write_text(json.dumps({
            "source_sha":source_sha,"apk_sha256":apk_sha,"instrumentation_sha256":test_sha,"test_signer_sha256":cert,
            "cases":list(CASES),"decision":"PASS","scope":"Test Edition on disposable API37 only"
        },indent=2,sort_keys=True)+"\n")
    finally:
        (args.evidence/"crashes.txt").write_text(crash_log())
        adb("uninstall",PACKAGE+".test",check=False)
        adb("uninstall",PACKAGE,check=False)

if __name__=="__main__":
    main()
