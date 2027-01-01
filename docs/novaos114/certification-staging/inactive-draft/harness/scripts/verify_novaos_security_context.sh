#!/usr/bin/env bash
# Unsigned exact-source security lane. The approved source pin is set after the focused preview.
set -euo pipefail
case "${GITHUB_REF:-}" in
    refs/heads/review/novaos-build101-security) build=101 ;;
    refs/heads/review/novaos-build102-security) build=102 ;;
    refs/heads/review/novaos-build103-security) build=103 ;;
    refs/heads/review/novaos-build104-security) build=104 ;;
    refs/heads/review/novaos-build106-final-recovery-security) build=106 ;;
    refs/heads/review/novaos-build109-certified-security-v3) build=109 ;;
    refs/heads/review/novaos-build111-certified-security-v4) build=111 ;;
    refs/heads/review/novaos-build112-certified-security-v1) build=112 ;;
    refs/heads/review/novaos-build113-certified-security-v1) build=113 ;;
    refs/heads/review/novaos-build114-certified-security-v1) build=114 ;;
    *) exit 1 ;;
esac
branch="refs/heads/review/novaos-build${build}-security"
if [[ "$build" == 106 ]]; then
    branch="refs/heads/review/novaos-build106-final-recovery-security"
elif [[ "$build" == 109 ]]; then
    branch="refs/heads/review/novaos-build109-certified-security-v3"
elif [[ "$build" == 114 ]]; then
    branch="refs/heads/review/novaos-build114-certified-security-v1"
elif [[ "$build" == 113 ]]; then
    branch="refs/heads/review/novaos-build113-certified-security-v1"
elif [[ "$build" == 112 ]]; then
    branch="refs/heads/review/novaos-build112-certified-security-v1"
elif [[ "$build" == 111 ]]; then
    branch="refs/heads/review/novaos-build111-certified-security-v4"
fi
repo=traynor1987/Private-gallery-
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
[[ "${GITHUB_REPOSITORY:-}" == "$repo" && "${GITHUB_REPOSITORY_ID:-}" == 1374324372 ]]
[[ "${GITHUB_EVENT_NAME:-}" == push && "${GITHUB_REF:-}" == "$branch" ]]
[[ "${GITHUB_WORKFLOW_REF:-}" == "$repo/.github/workflows/novaos-security-shards.yml@$branch" ]]
[[ "${GITHUB_RUN_ID:-}" =~ ^[1-9][0-9]*$ && "${GITHUB_RUN_ATTEMPT:-}" =~ ^[1-9][0-9]*$ ]]
[[ "${GITHUB_SHA:-}" =~ ^[a-f0-9]{40}$ ]]
[[ "$GITHUB_SHA" == "${GITHUB_WORKFLOW_SHA:-}" && "$GITHUB_SHA" == "$(git rev-parse HEAD)" ]]
if [[ "$build" == 102 || "$build" == 103 || "$build" == 104 || "$build" == 106 || "$build" == 109 || "$build" == 111 || "$build" == 112 || "$build" == 113 || "$build" == 114 ]]; then
    [[ "${GITHUB_ACTOR_ID:-}" == 16270479 ]]
else
    [[ "$GITHUB_SHA" == "${NOVAOS_BUILD101_SOURCE:-}" && "${NOVAOS_BUILD101_TREE:-}" == "$(git rev-parse HEAD^{tree})" ]]
fi
if [[ "$build" == 109 ]]; then
    [[ "$GITHUB_SHA" == "${NOVAOS_BUILD109_SOURCE:-}" && "${NOVAOS_BUILD109_TREE:-}" == "$(git rev-parse HEAD^{tree})" ]]
    if [[ "${2:-}" == collector-bootstrap ]]; then
        [[ "$#" == 2 ]]
        python3 -B scripts/novaos_build109_scope.py --collector-bootstrap
    else
        [[ "$#" == 1 ]]
        python3 -B scripts/novaos_build109_scope.py
    fi
elif [[ "$build" == 114 ]]; then
    [[ "$GITHUB_SHA" == "${NOVAOS_BUILD114_SOURCE:-}" && "${NOVAOS_BUILD114_TREE:-}" == "$(git rev-parse HEAD^{tree})" ]]
    if [[ "${2:-}" == collector-bootstrap ]]; then
        [[ "$#" == 2 ]]
        python3 -B scripts/novaos_build114_scope.py --collector-bootstrap
    else
        [[ "$#" == 1 ]]
        python3 -B scripts/novaos_build114_scope.py
    fi
elif [[ "$build" == 113 ]]; then
    [[ "$GITHUB_SHA" == "${NOVAOS_BUILD113_SOURCE:-}" && "${NOVAOS_BUILD113_TREE:-}" == "$(git rev-parse HEAD^{tree})" ]]
    if [[ "${2:-}" == collector-bootstrap ]]; then
        [[ "$#" == 2 ]]
        python3 -B scripts/novaos_build113_scope.py --collector-bootstrap
    else
        [[ "$#" == 1 ]]
        python3 -B scripts/novaos_build113_scope.py
    fi
elif [[ "$build" == 112 ]]; then
    [[ "$GITHUB_SHA" == "${NOVAOS_BUILD112_SOURCE:-}" && "${NOVAOS_BUILD112_TREE:-}" == "$(git rev-parse HEAD^{tree})" ]]
    if [[ "${2:-}" == collector-bootstrap ]]; then
        [[ "$#" == 2 ]]
        python3 -B scripts/novaos_build112_scope.py --collector-bootstrap
    else
        [[ "$#" == 1 ]]
        python3 -B scripts/novaos_build112_scope.py
    fi
elif [[ "$build" == 111 ]]; then
    [[ "$GITHUB_SHA" == "${NOVAOS_BUILD111_SOURCE:-}" && "${NOVAOS_BUILD111_TREE:-}" == "$(git rev-parse HEAD^{tree})" ]]
    if [[ "${2:-}" == collector-bootstrap ]]; then
        [[ "$#" == 2 ]]
        python3 -B scripts/novaos_build111_scope.py --collector-bootstrap
    else
        [[ "$#" == 1 ]]
        python3 -B scripts/novaos_build111_scope.py
    fi
fi
case "${1:-}:${GITHUB_JOB:-}" in
    prepare:prepare) [[ "$GITHUB_RUN_ATTEMPT" == 1 ]] ;;
    shard:recipient_probe|recipient_probe:recipient_probe) [[ ( "$build" == 109 || "$build" == 111 || "$build" == 112 || "$build" == 113 || "$build" == 114 ) && "$GITHUB_RUN_ATTEMPT" == 1 && "${NOVAOS_SECURITY_SHARD:-}" == 1 ]] ;;
    shard:shard) [[ "${NOVAOS_SECURITY_SHARD:-}" =~ ^[1-8]$ ]] ;;
    final_four:final_four|focused_api37:focused_api37|focused_comparison:focused_comparison) ;;
    aggregate:aggregate) ;;
    *) exit 1 ;;
esac

