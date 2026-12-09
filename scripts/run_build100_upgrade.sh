#!/usr/bin/env bash
# Exercise only the APKs and fixture bound to the protected invocation.
set -euo pipefail
umask 077
root="${RUNNER_TEMP:?}/novaos100-intake"
sha256sum --check --status "$root/compiled-instrumentation.sha256" "$root/signed.sha256"
read -r candidate_hash _ < "$root/signed.sha256"
read -r instrumentation_hash _ < <(sed -n '2p' "$root/signed.sha256")
read -r compiled_hash _ < <(sed -n '2p' "$root/compiled-instrumentation.sha256")
python3 -B scripts/run_novaos_build100_rehearsal.py \
    --source "$root/source" --tools "${ANDROID_HOME:?}/build-tools/36.0.0" \
    --baseline "$root/baseline" --candidate-apk "$root/candidate.apk" \
    --compiled-fixture "$root/compiled-instrumentation.apk" --instrumentation-apk "$root/instrumentation.apk" \
    --expected-candidate "$candidate_hash" --expected-instrumentation "$instrumentation_hash" \
    --expected-compiled "$compiled_hash" --intake "$root/intake.json" --scratch "$root/runtime" \
    --receipt "$root/receipt.json" "$@"
