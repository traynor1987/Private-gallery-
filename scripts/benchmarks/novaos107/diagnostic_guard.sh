#!/usr/bin/env bash
# Separate benchmark admission: never accepts production workflow/ref or rerun.
set -euo pipefail
repo=traynor1987/Private-gallery-
ref=refs/heads/diagnostic/novaos107-shard-benchmark-once
source_sha=1f9d67a69c69d468a8b7a75c2c384749bcd08113
tree=e845310dd643eb05b8a1f10762f30ff1b8bb8e4f
base=4698c1e3075af917953f58403c8a95b851b815f8
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
[[ "${GITHUB_REPOSITORY:-}" == "$repo" && "${GITHUB_REPOSITORY_ID:-}" == 1374324372 ]]
[[ "${GITHUB_EVENT_NAME:-}" == push && "${GITHUB_REF:-}" == "$ref" && "${GITHUB_ACTOR_ID:-}" == 16270479 ]]
[[ "${GITHUB_WORKFLOW_REF:-}" == "$repo/.github/workflows/novaos107-shard-benchmark.yml@$ref" ]]
[[ "${GITHUB_RUN_ATTEMPT:-}" == 1 && "${GITHUB_RUN_ID:-}" =~ ^[1-9][0-9]*$ ]]
[[ "${GITHUB_SHA:-}" =~ ^[0-9a-f]{40}$ && "$GITHUB_SHA" == "${GITHUB_WORKFLOW_SHA:-}" ]]
[[ "$GITHUB_SHA" == "$(git -C .diagnostic rev-parse HEAD)" ]]
[[ "$base" == "$(git -C .diagnostic rev-parse HEAD^)" ]]
[[ "$source_sha" == "$(git rev-parse HEAD)" && "$tree" == "$(git rev-parse HEAD^{tree})" ]]
[[ "$source_sha" == "${NOVAOS_BENCHMARK_TESTED_SOURCE:-}" ]]
case "${1:-}:${GITHUB_JOB:-}" in
    bootstrap:preflight|preflight:preflight) [[ -z "${NOVAOS_SECURITY_SHARD:-}" ]] ;;
    bootstrap:shard|shard:shard) [[ "${NOVAOS_SECURITY_SHARD:-}" =~ ^([1-9]|1[0-6])$ ]] ;;
    *) exit 1 ;;
esac
python3 - "$base" "${1:-}" <<'PY'
import hashlib,json,os,subprocess,sys
from pathlib import Path
def req(ok,detail):
    if not ok: raise SystemExit(detail)
event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
req(event["before"]==sys.argv[1] and event["after"]==os.environ["GITHUB_SHA"] and not event["forced"]
    and not event["created"] and not event["deleted"] and event["sender"]["id"]==16270479,"Unapproved push")
req(Path.cwd().resolve()==Path(os.environ["GITHUB_WORKSPACE"]).resolve(),"Wrong historical checkout")
req(not subprocess.check_output(["git","diff","--cached","--name-only"]), "Staged source edits")
manifest=json.loads(Path(".diagnostic/scripts/benchmarks/novaos107/diagnostic_overlay_manifest.json").read_text())
diff=set(subprocess.check_output(["git","diff","--name-only","HEAD"],text=True).splitlines())
bootstrap=sys.argv[2]=="bootstrap"
req(diff==(set() if bootstrap else set(manifest)),"Unexpected historical tracked changes")
for path,pins in manifest.items():
    req(hashlib.file_digest(Path(path).open("rb"),"sha256").hexdigest()==pins["original" if bootstrap else "adapted"],"Historical overlay digest differs")
req(not subprocess.check_output(["git","-C",".diagnostic","diff","--name-only","HEAD"]), "Diagnostic tracked changes")
PY
