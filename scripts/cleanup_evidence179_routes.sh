#!/usr/bin/env bash
set -u
if [[ "${GITHUB_REF:-}" != refs/heads/release/1.7.9-evidence-locker || "${GITHUB_ACTIONS:-}" != true ||
      "${GITHUB_WORKFLOW_REF:-}" == traynor1987/Private-gallery-/.github/workflows/novaos100-whats-up-full.yml@* ||
      "${GITHUB_REF:-}" == refs/heads/review/novaos-build101-security ||
      "${GITHUB_REF:-}" == refs/heads/review/novaos-build102-security ||
      "${GITHUB_WORKFLOW_REF:-}" == traynor1987/Private-gallery-/.github/workflows/novaos-security-shards.yml@* ]]; then
    bash scripts/verify_novaos_fixture_context.sh evidence || exit 1
fi
status=0
python3 scripts/archive_evidence179_routes.py || status=$?
python3 scripts/ci_onion_probe.py --stop || status=$?
bash scripts/cleanup_hidden_vpn_fixture1762.sh || status=$?
adb shell rm -f /data/local/tmp/hidden-vpn1762.conf >/dev/null 2>&1 || true
exit "$status"
