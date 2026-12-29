#!/usr/bin/env bash
# Route fixture entry points without changing any legacy workflow's allowlist.
set -euo pipefail
[[ $# == 1 ]]
surface=$1
# Reserve the separate Build 112 diagnostic branch and workflow before any
# legacy fallback: only the original shard 8 broad VPN/onion fixtures.
if [[ "${GITHUB_REF:-}" == refs/heads/diagnostic/novaos112-shard8-recovery-v1 ||
      "${GITHUB_WORKFLOW_REF:-}" == traynor1987/Private-gallery-/.github/workflows/novaos112-shard8-recovery.yml@* ]]; then
    case "$surface:${GITHUB_JOB:-}" in
        vpn:shard|onion:shard) exec bash scripts/verify_novaos_security_context.sh shard ;;
        *) exit 1 ;;
    esac
fi
# Corrective diagnostic identities are not authorized by the normal lane.
if [[ "${GITHUB_REF:-}" == refs/heads/diagnostic/novaos107-post-v14-corrective-focus-* ||
      "${GITHUB_WORKFLOW_REF:-}" == traynor1987/Private-gallery-/.github/workflows/novaos107-corrective-focus.yml@* ]]; then
    exit 1
fi
# Reserve the Build 107 diagnostic job identity before legacy dispatch so
# a wrong workflow cannot fall through to the legacy onion runner guard.
if [[ "${GITHUB_JOB:-}" == recipient_probe ]]; then
    case "$surface" in
        vpn|onion) exec bash scripts/verify_novaos_security_context.sh recipient_probe ;;
        *) exit 1 ;;
    esac
fi
pr_first=refs/heads/review/novaos100-whats-up-pr-first-checks-v11
whats_up=traynor1987/Private-gallery-/.github/workflows/novaos100-whats-up-full.yml
if [[ "${GITHUB_REF:-}" == "$pr_first" || "${GITHUB_WORKFLOW_REF:-}" == "$whats_up@"* ]]; then
    [[ "${GITHUB_REF:-}" == "$pr_first" ]]
    case "$surface:${GITHUB_JOB:-}" in
        vpn:reproduce) exec bash scripts/verify_novaos_whats_up_context.sh final-four ;;
        vpn:full_security|hidden:full_security|evidence:full_security|onion:full_security)
            exec bash scripts/verify_novaos_whats_up_context.sh full ;;
        *) exit 1 ;;
    esac
fi
if [[ "${GITHUB_REF:-}" == refs/heads/review/novaos-build101-security ||
      "${GITHUB_REF:-}" == refs/heads/review/novaos-build102-security ||
      "${GITHUB_WORKFLOW_REF:-}" == traynor1987/Private-gallery-/.github/workflows/novaos-security-shards.yml@* ]]; then
    case "$surface:${GITHUB_JOB:-}" in
        vpn:final_four) exec bash scripts/verify_novaos_security_context.sh final_four ;;
        vpn:shard|hidden:shard|evidence:shard|onion:shard)
            exec bash scripts/verify_novaos_security_context.sh shard ;;
        *) exit 1 ;;
    esac
fi
case "$surface" in
    vpn|evidence) exec bash scripts/verify_novaos99_full_context.sh ;;
    onion) exit 0 ;; # Existing runner-only guard is applied by ci_onion_probe.py.
    *) exit 1 ;;
esac
