#!/usr/bin/env bash
set -euo pipefail
unset PYTHONOPTIMIZE
umask 077
source_sha=d5eff545b3a40e0dd68dd2026e754a94635ef1a6
source_tree=307318d10fb70b66e13e4562c6bf4859a672b6bb
compile_sha=619f84369095a6abce5e1f0526d03fa974363d0e
compile_tree=0daad809db87eed863bc4b81831c24e62bcc2bc2
branch=refs/heads/diagnostic/novaos107-restore-only-v4-once
workflow=.github/workflows/novaos107-restore-only.yml
helper=.github/scripts/novaos107_restore_only_guard.sh
[[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 && "${GITHUB_ACTOR_ID:?}" == 16270479 ]]
[[ "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" && "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${RUNNER_ENVIRONMENT:?}" == github-hosted && "${GITHUB_JOB:?}" == restore ]]
[[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git show -s --format=%P HEAD)" == "$source_sha" && "$(git rev-parse "$source_sha^{tree}")" == "$source_tree" ]]
[[ "$(git rev-parse "$compile_sha^{tree}")" == "$compile_tree" ]]
git merge-base --is-ancestor "$compile_sha" "$source_sha"
git merge-base --is-ancestor c043f704f42d86ba4993eef914b2c333ad1533ac "$source_sha"
[[ "$(git diff --name-status "$source_sha" HEAD)" == "$(printf 'A\t%s\n' "$helper" "$workflow" | sort)" ]]
[[ -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
[[ -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
python3 -B - "$source_sha" "$compile_sha" "$branch" <<'PY'
import json,os,re,subprocess,sys
from pathlib import Path
source,compile,branch=sys.argv[1:]
e=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes())
assert e["before"]==source and e["after"]==os.environ["GITHUB_SHA"] and e["ref"]==branch
assert not e["created"] and not e["deleted"] and not e["forced"]
assert str(e["repository"]["id"])=="1374324372" and str(e["sender"]["id"])=="16270479"
assert e["repository"]["private"] is False
actual=subprocess.check_output(["git","diff","--name-only","-z","--no-renames",compile,source]).decode().strip("\0").split("\0")
expected=["app/build.gradle.kts","app/src/restoreEdition/AndroidManifest.xml","app/src/main/java/uk/co/traynor/privategallery/core/messaging/NativeMessagingNotification.kt","app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/AndroidPhotoOnnxEngine.java","app/src/rehearsalEdition/java/uk/co/traynor/privategallery/TestEditionLauncherActivity.kt","app/src/rehearsalJourney/java/uk/co/traynor/privategallery/core/backup/TestEditionFirstLaunchTest.kt","docs/novaos107/RESTORE_ONLY_DERIVATIVE.md","scripts/prepare_novaos107_restore_only_probe.sh","scripts/run_novaos107_restore_only_probe.py","scripts/verify_novaos107_restore_only_probe.py","scripts/verify_novaos107_restore_only_probe_test.py"]
assert sorted(actual)==sorted(expected)
manifest=json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text())
assert manifest["status"]=="pending" and manifest["approval"] is None
PY
case "${1:?}" in
guard)
  ;;
stage)
  PYTHONPATH=scripts python3 -B - "$RUNNER_TEMP/nova107-restore-only" "$RUNNER_TEMP/nova107-owner-restore-only" "$source_sha" "$source_tree" <<'PY'
import json,os,shutil,sys
from pathlib import Path
from run_novaos107_test_edition import CASES,verify_result,certificate,digest,run_tool,require
from verify_novaos107_restore_only_probe import check,check_apk,PACKAGE
from run_novaos107_restore_only_probe import test_manifest
root,out,source,tree=Path(sys.argv[1]),Path(sys.argv[2]),sys.argv[3],sys.argv[4]
installer="NovaOS-2.6.0-Build107-Restore-Only.apk"
apk=root/installer; tests=root/"instrumentation.apk"
def regular(p): require(p.is_file() and not p.is_symlink(),"Missing/symlinked journey input");return p
receipt=json.loads(regular(root/"receipt.json").read_text())
sha=check_apk(regular(apk)); test_sha=check_apk(regular(tests))
require(receipt.get("decision")=="PASS" and receipt.get("scope")=="RESTORE_ONLY_SYNTHETIC_NO_MODELS_NOT_RELEASE" and receipt.get("source")==os.environ["GITHUB_SHA"] and receipt.get("package")==PACKAGE and receipt.get("cases")==list(CASES) and receipt.get("apk_sha256")==sha and receipt.get("instrumentation_sha256")==test_sha,"Exact journey receipt mismatch")
lint=receipt.get("lint")
require(lint==json.loads(regular(root/"lint-receipt.json").read_text()) and lint.get("decision")=="PASS","Lint receipt refused")
for i,case in enumerate(CASES,1):verify_result(regular(root/f"case-{i}.txt").read_text(),case)
require(not any(l.strip() and not l.lstrip().startswith("---------") for l in regular(root/"crashes.txt").read_text().splitlines()),"Crash buffer is not empty")
tool=Path(os.environ["ANDROID_HOME"])/"build-tools/36.0.0"
for p in (apk,tests):
    run_tool(tool/"zipalign","-c","-P","16","4",p)
    require(certificate(run_tool(tool/"apksigner","verify","--verbose","--print-certs",p))==receipt.get("test_signer_sha256"),"Signer mismatch")
analyzer=Path(os.environ["ANDROID_HOME"])/"cmdline-tools/latest/bin/apkanalyzer"
for p,label,verifier in ((apk,"installer",check),(tests,"instrumentation",test_manifest)):
    manifest=regular(root/(label+"-manifest.xml"))
    require(manifest.read_text()==run_tool(analyzer,"manifest","print",p),"Actual manifest changed")
    verifier(manifest)
require(out.parent==Path(os.environ["RUNNER_TEMP"]) and not out.exists() and not out.is_symlink(),"Invalid retention directory")
out.mkdir(mode=0o700)
try:
    shutil.copyfile(apk,out/installer)
    require(digest(out/installer)==sha and digest(apk)==sha and digest(tests)==test_sha,"APK changed during staging")
    (out/"SHA256SUMS").write_text(f"{sha}  {installer}\n")
    (out/"delivery-receipt.json").write_text(json.dumps({"scope":"PUBLIC_RESTORE_ONLY_DIAGNOSTIC_NOT_RELEASE","derivative":source,"derivative_tree":tree,"journey":receipt},sort_keys=True,indent=2)+"\n")
except BaseException:
    shutil.rmtree(out);raise
PY
  ;;
*) exit 2;;
esac
