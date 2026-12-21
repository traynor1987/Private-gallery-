#!/usr/bin/env bash
# Candidate ONLY: no active workflow invokes this script. Do not activate before exact scope/admission.
# Reuse exact shared approved runtime and model producers. No signed package or publication.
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
# Both independent native producer gate and exact-source boundary are mandatory.
python3 -B scripts/verify_novaos107_owned_runtime.py gate >/dev/null
python3 -B scripts/novaos_build107_scope.py >/dev/null
if [[ "$1" == check ]]; then exit 0; fi
bash scripts/verify_novaos_security_context.sh prepare
[[ "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
private_root=$(realpath -e "${RUNNER_TEMP:?}")
[[ "$private_root" == /* && "$private_root" != / && "$private_root" == "$RUNNER_TEMP" ]]
runtime="$private_root/nova107-reviewed-runtime.aar"
bundle="$private_root/nova107-security-approved-inputs"
[[ ! -e "$runtime" && ! -L "$runtime" && ! -e "$bundle" && ! -L "$bundle" ]]
# Ensure GH_TOKEN only exists for the read-only repository metadata step. The
# existing producer gate authenticates the exact V5/V6 SHA-pinned metadata.
bash scripts/prepare_novaos107_runtime_evidence.sh
unset GH_TOKEN GITHUB_TOKEN
bash scripts/prepare_novaos107_reviewed_runtime.sh "$runtime"
bash scripts/prepare_novaos107_rebuilt_private_test_inputs.sh "$bundle" "$runtime"
# The shared model producer calls the existing strict staging gate and rehashes
# the runtime. Confirm its local output and both AAR copies are the canonical
# reviewed bytes again before exporting the fixed runner-local paths.
PYTHONPATH=scripts/photointelligence python3 -B - "$bundle/onnxruntime.aar" "$runtime" <<'PY'
from pathlib import Path
import sys
from verify_packaged_models import file_digest,AAR_SHA256
for path in map(Path,sys.argv[1:]):
    if path.is_symlink() or not path.is_file() or file_digest(path)!=AAR_SHA256:
        raise ValueError("Exact approved runtime producer output changed")
PY
[[ -d "$bundle/assets" && ! -L "$bundle/assets" && -d "$bundle/rebuild-receipts" ]]
# No AAR, model assets or rebuild inputs uploaded. The later approved CI
# debug APK receipt and shared input artifact receive their own checks.
printf '%s\n' "NOVAOS107_APPROVED_ASSET_ROOT=$bundle/assets" \
  "NOVAOS107_EXACT_ORT_AAR=$bundle/onnxruntime.aar" >> "${GITHUB_ENV:?}"
