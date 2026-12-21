#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
tag=$(git rev-parse HEAD)
[[ -z "$(git status --porcelain -- Dockerfile compose.yaml server.py budget.py protocol.py memory_sync.py nginx-brain.conf deploy.sh)" ]]
export NOVA_IMAGE_TAG="$tag"
config=${NOVA_CONFIG_DIR:-/etc/nova-cloud-teacher}
# Unsupported hosts remain loopback-only. Neither funding nor memory approval
# can bypass the supported-host gate; conservative assignment detection (even
# false/quoted values) avoids interpreting settings.env as executable shell.
if grep -Eq '^[[:space:]]*(export[[:space:]]+)?NOVA_CLOUD_(CREDIT_CYCLE|MEMORY_SYNC_APPROVED)[[:space:]]*=' "$config/settings.env"; then
    . /etc/os-release
    [[ "${ID:-}:${VERSION_ID:-}" == ubuntu:24.04 || "${ID:-}:${VERSION_ID:-}" == ubuntu:26.04 ]] || {
        echo 'Migrate to supported Ubuntu LTS before cloud analysis or memory deployment.' >&2
        exit 1
    }
fi
docker compose config --quiet
docker compose build --pull teacher
docker compose up -d --no-build --wait --wait-timeout 90 teacher
printf 'Cloud Teacher image: %s\n' "$tag"
