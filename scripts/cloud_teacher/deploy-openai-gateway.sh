#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

# Fixed names keep this deployment and its ledger separate from Nova Brain.
export NOVA_CONFIG_DIR=/etc/nova-openai-gateway
export NOVA_HOST_PORT=8790
export COMPOSE_PROJECT_NAME=nova-openai-gateway
export COMPOSE_PATH_SEPARATOR=:
export COMPOSE_FILE="$PWD/compose.yaml:$PWD/compose.openai-gateway.yaml"
export COMPOSE_DISABLE_ENV_FILE=1
unset COMPOSE_ENV_FILES

case "${1:-}" in
    up)
        [[ "$#" == 1 ]] || exit 2
        [[ -z "$(git status --porcelain -- compose.openai-gateway.yaml deploy-openai-gateway.sh nginx-openai-gateway.conf)" ]]
        exec bash deploy.sh
        ;;
    rollback)
        [[ "$#" == 2 ]] || exit 2
        exec bash rollback.sh "$2"
        ;;
    *)
        echo 'Usage: deploy-openai-gateway.sh up | rollback COMMIT_SHA' >&2
        exit 2
        ;;
esac
