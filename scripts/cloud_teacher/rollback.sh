#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
[[ "${1:-}" =~ ^[0-9a-f]{40}$ ]] || { echo 'Usage: rollback.sh PREVIOUS_COMMIT_SHA [--legacy-local]' >&2; exit 2; }
export NOVA_IMAGE_TAG="$1"
. ./host-policy.sh
compose=(docker compose --file compose.yaml)
case "${2:-}" in
    "") host_preflight production ;;
    --legacy-local)
        host_preflight legacy
        # Rollback never re-enables paid legacy requests.
        export NOVA_LEGACY_PAID_TEST=false
        compose=(docker compose --file compose.legacy-local.yaml)
        legacy_paid_preflight
        ;;
    *) echo 'Usage: rollback.sh PREVIOUS_COMMIT_SHA [--legacy-local]' >&2; exit 2 ;;
esac
docker image inspect "nova-cloud-teacher:$NOVA_IMAGE_TAG" >/dev/null
"${compose[@]}" up -d --no-build --pull never --wait --wait-timeout 90 teacher
