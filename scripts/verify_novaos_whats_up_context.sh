#!/usr/bin/env bash
# Bind unsigned workflow callers to reviewed source and, for PR-first intake, live GitHub.
set -euo pipefail
[[ $# == 1 ]]
case "$1:${GITHUB_JOB:-}" in
    focused:verify) workflow=novaos100-whats-up-focused.yml ;;
    prerequisite:focused_prerequisite|final-four:reproduce|comparison:compare|full:full_security|debug:debug_upgrade)
        workflow=novaos100-whats-up-full.yml ;;
    *) exit 1 ;;
esac
[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- ]]
[[ "${GITHUB_EVENT_NAME:-}" == push ]]
case "${GITHUB_REF:-}" in
    refs/heads/review/novaos100-whats-up-intake|refs/heads/review/novaos100-whats-up-pr-first-checks) ;;
    *) exit 1 ;;
esac
[[ "${GITHUB_RUN_ATTEMPT:-}" == 1 && "${GITHUB_RUN_ID:-}" =~ ^[1-9][0-9]*$ ]]
[[ "${GITHUB_WORKFLOW_REF:-}" == "traynor1987/Private-gallery-/.github/workflows/$workflow@$GITHUB_REF" ]]
[[ "${GITHUB_WORKFLOW_SHA:-}" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD)" == "$GITHUB_SHA" ]]
control_parent=$(git rev-parse --verify refs/remotes/origin/main^{commit})
if [[ "$GITHUB_REF" == refs/heads/review/novaos100-whats-up-pr-first-checks ]]; then
    tree=$(git rev-parse HEAD^{tree})
    python3 -B scripts/collect_novaos_whats_up_pr_first.py source "${NOVAOS_WHATS_UP_CONTROL_HEAD:?}" \
        "$control_parent" "${NOVAOS_WHATS_UP_CONTROL_TREE:?}" "$GITHUB_SHA" "$tree"
    case "$1" in
        focused|prerequisite)
            python3 -B scripts/collect_novaos_whats_up_pr_first.py preflight \
                ".github/workflows/$workflow" "$control_parent" "$GITHUB_SHA" "$tree"
            ;;
    esac
else
    python3 -B scripts/novaos_build100_whats_up.py verification-source . "${NOVAOS_WHATS_UP_CONTROL_HEAD:?}" \
        "$control_parent" "$GITHUB_SHA" "${NOVAOS_WHATS_UP_CONTROL_TREE:?}"
fi
