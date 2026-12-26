#!/usr/bin/env bash
set -u
if [[ "${GITHUB_REF:-}" == refs/heads/review/novaos100-whats-up-pr-first-checks-v11 ||
      "${GITHUB_WORKFLOW_REF:-}" == traynor1987/Private-gallery-/.github/workflows/novaos100-whats-up-full.yml@* ||
      "${GITHUB_REF:-}" == refs/heads/review/novaos-build101-security ||
      "${GITHUB_REF:-}" == refs/heads/review/novaos-build102-security ||
      "${GITHUB_WORKFLOW_REF:-}" == traynor1987/Private-gallery-/.github/workflows/novaos-security-shards.yml@* ]]; then
    bash scripts/verify_novaos_fixture_context.sh vpn || exit 1
else
    [[ "${GITHUB_ACTIONS:-}" == true && ( "${GITHUB_REF:-}" == refs/heads/release/1.7.6.2-ui-browser-polish || "${GITHUB_REF:-}" == refs/heads/release/1.7.7-recently-deleted || "${GITHUB_REF:-}" == refs/heads/release/1.7.8-private-apps || "${GITHUB_REF:-}" == refs/heads/release/1.7.9-evidence-locker || "${GITHUB_REF:-}" == refs/heads/release/1.7.10-private-home ||
      ( "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- && "${GITHUB_EVENT_NAME:-}" == push &&
        "${GITHUB_WORKFLOW:-}" == "Hidden Space Android 17" && "${GITHUB_REF:-}" == refs/heads/main ) ||
      ( "${GITHUB_EVENT_NAME:-}" == push && "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- &&\
        "${GITHUB_WORKFLOW_REF:-}" == traynor1987/Private-gallery-/.github/workflows/novaos99-reproduce.yml@refs/heads/feature/novaos2-wave-a && "${GITHUB_REF:-}" == refs/heads/feature/novaos2-wave-a ) ||
      ( "${GITHUB_EVENT_NAME:-}" == pull_request && ( "${GITHUB_HEAD_REF:-}" == feature/novaos-hidden-space-apps || "${GITHUB_HEAD_REF:-}" == feature/novaos-hidden-workspace-ux ) && "${GITHUB_BASE_REF:-}" == main ) ) ]] || bash scripts/verify_novaos_fixture_context.sh vpn || exit 1
fi
fixture_root="$RUNNER_TEMP/private-gallery-vpn1762"
evidence="$GITHUB_WORKSPACE/app/build/hidden-vpn1762"
if [[ "${GITHUB_REF:-}" == refs/heads/review/novaos109-shard2-recovery-v2 ]]; then
    evidence="$(python3 -B "$GITHUB_WORKSPACE/scripts/novaos109_recovery_guard.py" fixture-evidence)" || exit 1
fi
mkdir -p "$evidence"
# Public counters only: `wg show` may include endpoint/peer public keys but never private keys.
sudo wg show pg1762 latest-handshakes > "$evidence/handshakes.txt" 2>/dev/null || true
sudo iptables -L INPUT -nv > "$evidence/input-firewall.txt" 2>/dev/null || true
cleanup_status=0
for kind in server capture; do
  identity="$fixture_root/$kind.identity.json"
  if [[ -f "$identity" ]]; then
    sudo python3 -B scripts/evidence179_processes.py stop --identity "$identity" --signal "$([[ "$kind" == capture ]] && printf INT || printf TERM)" || cleanup_status=1
  elif [[ -f "$fixture_root/$kind.pid" ]]; then
    # A numeric PID without verified start/argv/output identity is never signal authority.
    printf 'Refusing unverified %s PID during fixture cleanup\n' "$kind" >&2
    cleanup_status=1
  fi
done
sudo iptables -D INPUT -d 203.0.113.10/32 ! -i pg1762 -j REJECT 2>/dev/null || true
sudo iptables -D FORWARD -i pg1762 -s 10.91.0.2/32 -j ACCEPT 2>/dev/null || true
sudo iptables -D FORWARD -o pg1762 -d 10.91.0.2/32 -j ACCEPT 2>/dev/null || true
sudo iptables -t nat -D POSTROUTING -s 10.91.0.2/32 ! -o pg1762 -j MASQUERADE 2>/dev/null || true
sudo ip link delete pg1762 2>/dev/null || true
sudo ip address delete 203.0.113.10/32 dev lo 2>/dev/null || true
sudo ip address delete 203.0.113.11/32 dev lo 2>/dev/null || true
# Exactly these generated disposable keys/configuration; never touch production signing material.
python3 - "$fixture_root" <<'PY'
from pathlib import Path
import sys
root=Path(sys.argv[1])
for name in ('server.key','client.key','client.conf','fixture.key','fixture.crt','fixture-ca.crt'):
 p=root/name
 if p.exists():p.unlink()
PY
sudo chmod -R a+rX "$evidence" 2>/dev/null || true

exit "$cleanup_status"
