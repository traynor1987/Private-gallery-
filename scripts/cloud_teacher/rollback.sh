#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
[[ "${1:-}" =~ ^[0-9a-f]{40}$ ]] || { echo 'Usage: rollback.sh PREVIOUS_COMMIT_SHA' >&2; exit 2; }
export NOVA_IMAGE_TAG="$1"
config=${NOVA_CONFIG_DIR:-/etc/nova-cloud-teacher}
# An older image is not qualified against the live memory store. Disable
# memory explicitly by removing the opt-in setting before rolling back; never
# delete or restore the independently retained memory volume.
if grep -Eq '^[[:space:]]*(export[[:space:]]+)?NOVA_CLOUD_MEMORY_SYNC_APPROVED[[:space:]]*=' "$config/settings.env"; then
    echo 'Remove the memory opt-in setting and verify it disabled before image rollback; retain the memory volume.' >&2
    exit 1
fi
# Staging on the current host is loopback-only and must not enable API spending.
if grep -Eq '^[[:space:]]*(export[[:space:]]+)?NOVA_CLOUD_CREDIT_CYCLE[[:space:]]*=' "$config/settings.env"; then
    . /etc/os-release
    [[ "${ID:-}:${VERSION_ID:-}" == ubuntu:24.04 || "${ID:-}:${VERSION_ID:-}" == ubuntu:26.04 ]] || {
        echo 'Migrate to supported Ubuntu LTS before enabling cloud analysis.' >&2
        exit 1
    }
fi
# Refuse an active memory-enabled service even if settings.env was just edited.
# Reading the one non-secret flag with no output avoids disclosing container environment.
running=$(docker compose ps --status running -q teacher)
if [[ -n "$running" ]] && ! docker exec "$running" python -c 'import os, sys; sys.exit(os.environ.get("NOVA_CLOUD_MEMORY_SYNC_APPROVED") == "true")' >/dev/null 2>&1; then
    echo 'Running service memory-off state could not be verified; stop or disable it before rollback.' >&2
    exit 1
fi
docker image inspect "nova-cloud-teacher:$NOVA_IMAGE_TAG" >/dev/null
docker compose up -d --no-build --pull never --wait --wait-timeout 90 teacher
