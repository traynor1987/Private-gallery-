#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

[[ -z "$(git status --porcelain -- Dockerfile compose.staging.yaml server.py budget.py protocol.py deploy-staging.sh compose.staging-legacy.yaml host-policy.sh)" ]]
export NOVA_STAGING_IMAGE_TAG="$(git rev-parse HEAD)"
compose=(docker compose --project-name nova-cloud-teacher-staging --file compose.staging.yaml)

. ./host-policy.sh
mode=staging
case "${2:-}" in
    "") ;;
    --legacy-local)
        mode=legacy
        compose=(docker compose --project-name nova-cloud-teacher-staging --file compose.staging-legacy.yaml)
        ;;
    *) exit 2 ;;
esac

case "${1:-up}" in
    up)
        host_preflight "$mode"
        "${compose[@]}" config --quiet
        "${compose[@]}" build --pull teacher
        "${compose[@]}" up -d --no-build --wait --wait-timeout 90 teacher
        ;;
    down)
        "${compose[@]}" down
        ;;
    *)
        echo 'Usage: deploy-staging.sh [up|down] [--legacy-local]' >&2
        exit 2
        ;;
esac
