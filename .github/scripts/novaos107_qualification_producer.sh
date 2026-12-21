#!/usr/bin/env bash
# Temporary admitted input producer ONLY; no app build, APK, signing, release or paid provider.
set -euo pipefail
umask 077
unset PYTHONOPTIMIZE
source=cc1560b8ff46787f8f60632f7d9f688c79d1099b
tree=b1298f9ad8a15ab14b3e8e74686c831300d79153
branch=refs/heads/diagnostic/novaos107-v17-admitted-input-producer-once
workflow=.github/workflows/novaos107-qualification-producer.yml
helper=.github/scripts/novaos107_qualification_producer.sh
producer=scripts/prepare_novaos107_rebuilt_private_test_inputs.sh
transport=scripts/qualification_input_bundle.py
test=scripts/test_qualification_input_bundle.py
root=$(realpath -e "${RUNNER_TEMP:?}")
[[ "$root" == "$RUNNER_TEMP" && "$root" != / && "$root" == /* ]]
bundle="$root/nova107-producer-inputs"
evidence="$root/nova107-producer-evidence"
runtime="$root/nova107-reviewed-runtime.aar"
artifact="$root/nova107-producer-transport"
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == producer && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git show -s --format=%P HEAD)" == "$source" ]]
  [[ "$(git rev-parse "$source^{tree}")" == "$tree" ]]
  [[ -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
  [[ -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
  python3 -B - "$source" "$branch" "$workflow" "$helper" "$transport" "$test" "$producer" <<'PYGUARD'
import json,os,subprocess,sys
from pathlib import Path
source,branch,*paths=sys.argv[1:]
event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes())
def need(v,m):
    if not v: raise ValueError(m)
need(event["before"]==source and event["ref"]==branch and event["after"]==os.environ["GITHUB_SHA"],"Wrong event identity")
need(all(event[k] is False for k in ("created","deleted","forced")),"Not a normal one-shot push")
need(str(event["repository"]["id"])=="1374324372" and str(event["sender"]["id"])=="16270479" and event["repository"]["private"] is False,"Wrong repository or owner")
raw=subprocess.check_output(["git","diff","--name-only","--no-renames","-z",source,"HEAD"])
need(raw.endswith(b"\0") and sorted(raw[:-1].decode().split("\0"))==sorted(paths),"Unexpected wrapper delta")
need(subprocess.check_output(["git","hash-object",paths[-1]]).decode().strip()=="7af77a5b8492662cb29ce98dc5b270ee0a32ccbb","Unexpected exact model producer blob")
for name in ("PRIVATE_GALLERY_STORE_FILE","PRIVATE_GALLERY_STORE_PASSWORD","PRIVATE_GALLERY_KEY_ALIAS","PRIVATE_GALLERY_KEY_PASSWORD","novaPhotoModelApprovedAssets","novaPhotoOwnedRuntimeAar","novaPhotoModelDiagnostic","novaPhotoModelDiagnosticAssets"):
    need(name not in os.environ and "ORG_GRADLE_PROJECT_"+name not in os.environ,"External signing/model configuration prohibited")
PYGUARD
  PYTHONPATH=scripts python3 -B -c 'from pathlib import Path; from qualification_input_bundle import canonical_pins; canonical_pins(Path.cwd())'
}
guard
case "${1:?}" in
 guard)
   for p in "$bundle" "$evidence" "$runtime" "$artifact"; do [[ ! -e "$p" && ! -L "$p" ]]; done
   mkdir -m 700 "$evidence" "$artifact"
   printf 'scope=TEMPORARY_ADMITTED_INPUT_TRANSPORT_ONLY\nrun=%s\nattempt=%s\nwrapper=%s\nsource=%s\nsource_tree=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$tree" >"$evidence/provenance.txt"
   sha256sum "$workflow" "$helper" "$transport" "$test" "$producer" docs/novaos107/photo-model-release-admission.json docs/novaos107/owned-runtime-production-pins.json >>"$evidence/provenance.txt"
   (cd scripts && python3 -B -m unittest -v test_qualification_input_bundle && python3 -B -O -m unittest -v test_qualification_input_bundle) >"$evidence/transport-fixtures.txt" 2>&1
   ;;
 metadata)
   bash scripts/prepare_novaos107_runtime_evidence.sh
   ;;
 models)
   unset GH_TOKEN GITHUB_TOKEN
   bash scripts/prepare_novaos107_reviewed_runtime.sh "$runtime"
   bash "$producer" "$bundle" "$runtime"
   python3 -B scripts/verify_novaos107_owned_runtime.py verify --evidence "$root/nova107-reviewed-runtime-evidence" >"$evidence/runtime-evidence.txt"
   for name in semantic.json sensitive.json semantic.python-versions.txt sensitive.python-versions.txt; do
     [[ -f "$bundle/rebuild-receipts/$name" && ! -L "$bundle/rebuild-receipts/$name" ]]
     cp "$bundle/rebuild-receipts/$name" "$evidence/$name"
   done
   ;;
 pack)
   unset GH_TOKEN GITHUB_TOKEN
   PYTHONPATH=scripts python3 -B - "$bundle" "$artifact/approved-inputs.zip" <<'PYPACK' >"$evidence/input-bundle.json"
from pathlib import Path
import json,sys
from qualification_input_bundle import canonical_pins,pack
bundle,out=map(Path,sys.argv[1:])
pins,natives=canonical_pins(Path.cwd())
print(json.dumps(pack(bundle/"assets",bundle/"onnxruntime.aar",out,pins,natives),sort_keys=True))
PYPACK
   [[ -f "$artifact/approved-inputs.zip" && ! -L "$artifact/approved-inputs.zip" ]]
   [[ "$(find "$artifact" -mindepth 1 -maxdepth 1 | wc -l)" == 1 ]]
   ;;
 cleanup)
   rm -rf -- "$bundle" "$runtime" "$artifact" "$root/nova107-reviewed-runtime-evidence" "$root/nova107-ort" "$root/nova107-owned-repeat"
   for p in "$bundle" "$runtime" "$artifact"; do [[ ! -e "$p" && ! -L "$p" ]]; done
   printf 'runner-local source and transport copies disposed\n' >"$evidence/cleanup.txt"
   ;;
 *) exit 2 ;;
esac
