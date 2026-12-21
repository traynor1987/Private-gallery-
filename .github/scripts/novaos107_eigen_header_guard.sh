#!/usr/bin/env bash
set -euo pipefail
unset PYTHONOPTIMIZE
source=991474d4c24d9f8fe60475fd21a199db9531e686
source_tree=bff0337882afc96ec093c85be239afcdfcf37255
base=91c04d03490fb61e4737d01f58ba9dd05d8bf8a8
base_tree=0e7c1e3ece8c943f0be7d06fd69abaa2f54df768
branch=refs/heads/diagnostic/novaos107-eigen-header-checked-once
helper=.github/scripts/novaos107_eigen_header_guard.sh
workflow=.github/workflows/novaos107-eigen-header-review.yml
[[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 && "${GITHUB_ACTOR_ID:?}" == 16270479 ]]
[[ "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" && "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${RUNNER_ENVIRONMENT:?}" == github-hosted && "${GITHUB_JOB:?}" == eigen ]]
[[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git show -s --format=%P HEAD)" == "$source" && "$(git show -s --format=%P "$source")" == "$base" && "$(git rev-parse "$source^{tree}")" == "$source_tree" && "$(git rev-parse "$base^{tree}")" == "$base_tree" ]]
[[ "$(git diff --name-status "$source" HEAD)" == "$(printf 'A\t%s\n' "$helper" "$workflow" | sort)" ]]
[[ -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
python3 -B - "$source" "$base" "$branch" <<'PY'
import json,os,sys,subprocess
from pathlib import Path
source,base,branch=sys.argv[1:]
e=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes())
assert e["before"]==source and e["after"]==os.environ["GITHUB_SHA"] and e["ref"]==branch
assert not e["created"] and not e["deleted"] and not e["forced"]
assert str(e["repository"]["id"])=="1374324372" and str(e["sender"]["id"])=="16270479" and e["repository"]["private"] is False
actual=subprocess.check_output(["git","diff","--name-status","--no-renames",base,source]).decode().splitlines()
expected=["A\tdiagnostics/novaos107/eigen-header-review/"+name for name in ("README.md","eigen_headers.py","run_eigen_headers.sh","test_eigen_headers.py")]
assert sorted(actual)==sorted(expected)
a=json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text())
assert a["status"]=="pending" and a["approval"] is None and len(a["required_notices"])==20 and all(x is None for x in a["required_notices"].values())
PY
