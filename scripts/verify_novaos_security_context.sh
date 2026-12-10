#!/usr/bin/env bash
# Unsigned Build 101 lane. The approved source pin is set after the focused preview.
set -euo pipefail
branch=refs/heads/review/novaos-build101-security
repo=traynor1987/Private-gallery-
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
[[ "${GITHUB_REPOSITORY:-}" == "$repo" && "${GITHUB_REPOSITORY_ID:-}" == 1374324372 ]]
[[ "${GITHUB_EVENT_NAME:-}" == push && "${GITHUB_REF:-}" == "$branch" ]]
[[ "${GITHUB_WORKFLOW_REF:-}" == "$repo/.github/workflows/novaos-security-shards.yml@$branch" ]]
[[ "${GITHUB_RUN_ID:-}" =~ ^[1-9][0-9]*$ && "${GITHUB_RUN_ATTEMPT:-}" =~ ^[1-9][0-9]*$ ]]
[[ "${GITHUB_SHA:-}" =~ ^[a-f0-9]{40}$ && "$GITHUB_SHA" == "${NOVAOS_BUILD101_SOURCE:-}" ]]
[[ "$GITHUB_SHA" == "${GITHUB_WORKFLOW_SHA:-}" && "$GITHUB_SHA" == "$(git rev-parse HEAD)" ]]
[[ "${NOVAOS_BUILD101_TREE:-}" == "$(git rev-parse HEAD^{tree})" ]]
case "${1:-}:${GITHUB_JOB:-}" in
    prepare:prepare) [[ "$GITHUB_RUN_ATTEMPT" == 1 ]] ;;
    shard:shard) [[ "${NOVAOS_SECURITY_SHARD:-}" =~ ^[1-8]$ ]] ;;
    final_four:final_four|focused_api37:focused_api37|focused_comparison:focused_comparison) ;;
    aggregate:aggregate) ;;
    *) exit 1 ;;
esac
