#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
tag=$(git rev-parse HEAD)
[[ -z "$(git status --porcelain -- Dockerfile compose.yaml compose.legacy-local.yaml server.py budget.py protocol.py deploy.sh host-policy.sh legacy_config_check.py)" ]]
export NOVA_IMAGE_TAG="$tag"
. ./host-policy.sh
compose=(docker compose --file compose.yaml)
case "${1:-}" in
    "")
        host_preflight production
        ;;
    --legacy-local|--legacy-local-paid-test)
        host_preflight legacy
        export NOVA_LEGACY_PAID_TEST=false
        [[ "$1" != --legacy-local-paid-test ]] || export NOVA_LEGACY_PAID_TEST=true
        compose=(docker compose --file compose.legacy-local.yaml)
        legacy_paid_preflight
        ;;
    *) echo 'Usage: deploy.sh [--legacy-local|--legacy-local-paid-test]' >&2; exit 2 ;;
esac
"${compose[@]}" config --quiet
"${compose[@]}" build --pull teacher
"${compose[@]}" up -d --no-build --wait --wait-timeout 90 teacher
printf 'Cloud Teacher image: %s\n' "$tag"
