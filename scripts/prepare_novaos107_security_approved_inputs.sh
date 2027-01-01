#!/usr/bin/env bash
# Candidate ONLY: no active workflow invokes this script. Do not activate before exact scope/admission.
# Reuse exact independently reviewed approved runtime and model producer output. No signed package or publication.
set -euo pipefail
umask 077
[[ $# == 1 && ( "$1" == check || "$1" == prepare ) ]]
cd "$(git rev-parse --show-toplevel)"
unset PYTHONOPTIMIZE
# Read canonical approval first; reject pending before reading scratch/input paths,
# checking a credential, invoking producer, or creating any file.
PYTHONPATH=scripts/photointelligence python3 -B - <<'PY'
import json
from pathlib import Path
from stage_packaged_models import admission_pins
admission_pins(json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_bytes()))
PY
# Both independent native producer gate and local consistency with the
# preceding collector-authenticated full prerequisite are mandatory. The local
# scope CLI never grants external origin or approval.
python3 -B scripts/verify_novaos107_owned_runtime.py gate >/dev/null
if [[ "${GITHUB_REF:-}" == refs/heads/review/novaos-build114-certified-security-v1 ]]; then
    python3 -B scripts/novaos_build114_scope.py >/dev/null
elif [[ "${GITHUB_REF:-}" == refs/heads/review/novaos-build113-certified-security-v1 ]]; then
    python3 -B scripts/novaos_build113_scope.py >/dev/null
elif [[ "${GITHUB_REF:-}" == refs/heads/review/novaos-build112-certified-security-v1 ]]; then
    python3 -B scripts/novaos_build112_scope.py >/dev/null
elif [[ "${GITHUB_REF:-}" == refs/heads/review/novaos-build111-certified-security-v4 ]]; then
    python3 -B scripts/novaos_build111_scope.py >/dev/null
else
    python3 -B scripts/novaos_build109_scope.py >/dev/null
fi
if [[ "$1" == check ]]; then exit 0; fi
bash scripts/verify_novaos_security_context.sh prepare
[[ "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
private_root=$(realpath -e "${RUNNER_TEMP:?}")
[[ "$private_root" == /* && "$private_root" != / && "$private_root" == "$RUNNER_TEMP" ]]
runtime="$private_root/nova107-reviewed-runtime.aar"
bundle="$private_root/nova107-security-approved-inputs"
[[ ! -e "$runtime" && ! -L "$runtime" && ! -e "$bundle" && ! -L "$bundle" ]]
# The original complete protected scope/preview gates remain mandatory.
# Reuse only the independently reviewed original V17 producer; no rebuild,
# diagnostic fallback, incomplete producer, or arbitrary artifact is allowed.
evidence="$private_root/nova107-security-producer-evidence"
[[ ! -e "$evidence" && ! -L "$evidence" ]]
mkdir -m 700 "$evidence"
PYTHONPATH=scripts python3 -B scripts/qualification_producer_receipt.py "$bundle" "$evidence" scripts/qualification-producer-pin.json
unset GH_TOKEN GITHUB_TOKEN
# Consumer rehashes all 33 assets and the exact AAR, with original owner/job
# provenance and complete canonical notice inventory. Independently rehash AAR.
PYTHONPATH=scripts/photointelligence python3 -B - "$bundle/onnxruntime.aar" <<'PYREUSE'
from pathlib import Path
import sys
from verify_packaged_models import file_digest,AAR_SHA256,AAR_SIZE
path=Path(sys.argv[1])
if path.is_symlink() or not path.is_file() or path.stat().st_size!=AAR_SIZE or file_digest(path)!=AAR_SHA256:
    raise ValueError("Exact approved runtime transport output changed")
PYREUSE
[[ -d "$bundle/assets" && ! -L "$bundle/assets" ]]
printf '%s\n' "NOVAOS107_APPROVED_ASSET_ROOT=$bundle/assets" \
  "NOVAOS107_EXACT_ORT_AAR=$bundle/onnxruntime.aar" >> "${GITHUB_ENV:?}"

