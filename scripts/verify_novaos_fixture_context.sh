#!/usr/bin/env bash
# Route fixture entry points without changing any legacy workflow's allowlist.
set -euo pipefail
[[ $# == 1 ]]
surface=$1
# Explicitly scoped disposable diagnostic; never an authorization for certification or release.
diag_ref=refs/heads/diagnostic/novaos108-two-fixture-isolation-v3
diag_workflow=traynor1987/Private-gallery-/.github/workflows/novaos108-two-fixture-isolation-v3.yml
if [[ "${GITHUB_REF:-}" == "$diag_ref" || "${GITHUB_WORKFLOW_REF:-}" == "$diag_workflow@"* ]]; then
    [[ "$surface" == vpn && "${LANE:-}" == vpn-presentation &&
       "${GITHUB_REF:-}" == "$diag_ref" && "${GITHUB_WORKFLOW_REF:-}" == "$diag_workflow@$diag_ref" &&
       "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted &&
       "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- &&
       "${GITHUB_REPOSITORY_ID:-}" == 1374324372 && "${GITHUB_ACTOR_ID:-}" == 16270479 &&
       "${GITHUB_EVENT_NAME:-}" == push && "${GITHUB_RUN_ATTEMPT:-}" == 1 &&
       "${GITHUB_JOB:-}" == diagnose ]]
    [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:-}" &&
       "$(git rev-parse HEAD^)" == aed34ee7e3f69e29cf5372e7761b76591979e696 &&
       "$(git diff --name-only HEAD^ HEAD)" == "$(printf '%s\n' .github/workflows/novaos108-two-fixture-isolation-v3.yml scripts/verify_novaos_fixture_context.sh)" ]]
    python3 -B - <<'EVENT'
import json,os
event=json.load(open(os.environ["GITHUB_EVENT_PATH"]))
assert event["repository"]["id"]==1374324372 and event["sender"]["id"]==16270479
assert event["ref"]==os.environ["GITHUB_REF"] and event["after"]==os.environ["GITHUB_SHA"]
assert event["before"]=="aed34ee7e3f69e29cf5372e7761b76591979e696"
assert not any(event[key] for key in ("created","deleted","forced"))
EVENT
    exit 0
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

