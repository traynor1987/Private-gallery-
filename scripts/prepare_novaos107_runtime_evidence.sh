#!/usr/bin/env bash
# Private CI metadata acquisition only. Never used as source/admission authority.
set -euo pipefail
umask 077
[[ $# == 0 && "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
cd "$(git rev-parse --show-toplevel)"
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
[[ -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
unset PYTHONOPTIMIZE
# No credential dereference or external input operation until final genuine admission.
pins=$(python3 -B scripts/verify_novaos107_owned_runtime.py gate)
[[ -n "${GH_TOKEN:?}" ]]
private_root=$(realpath -e "${RUNNER_TEMP:?}")
[[ "$private_root" == /* && "$private_root" != / ]]
out="$private_root/nova107-reviewed-runtime-evidence"
[[ ! -e "$out" && ! -L "$out" ]]
mkdir -m 700 "$out"
success=false
trap 'if [[ "$success" != true ]]; then rm -rf -- "$out"; fi' EXIT
while IFS=$'\t' read -r name artifact expected; do
    [[ "$name" == arm64-v8a-v5.zip || "$name" == x86_64-v5.zip || "$name" == v6.zip ]]
    [[ "$artifact" =~ ^[0-9]+$ && "$expected" =~ ^[0-9a-f]{64}$ ]]
    curl --fail --silent --show-error --location --retry 3 --proto '=https' --proto-redir '=https' \
        --max-time 180 --max-filesize 20000000 -H "Authorization: Bearer $GH_TOKEN" -H 'Accept: application/vnd.github+json' \
        "https://api.github.com/repos/traynor1987/Private-gallery-/actions/artifacts/$artifact/zip" -o "$out/$name"
    printf '%s  %s\n' "$expected" "$out/$name" | sha256sum --check --status
done < <(python3 -B -c 'import json,sys;p=json.load(sys.stdin);[(print(n+"-v5.zip",row["id"],row["sha256"],sep="\t")) for n,row in p["v5"].items()]; print("v6.zip",p["v6"]["id"],p["v6"]["sha256"],sep="\t")' <<<"$pins")
unset GH_TOKEN
python3 -B scripts/verify_novaos107_owned_runtime.py verify --evidence "$out"
success=true
