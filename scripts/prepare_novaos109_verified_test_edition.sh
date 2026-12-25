#!/usr/bin/env bash
# Private CI preparation only. No artifact upload, release or production tasks.
set -euo pipefail
umask 077
[[ $# == 2 ]] || { echo "Usage: $0 local-approved-model-input exact-ort-aar"; exit 2; }
[[ "${GITHUB_REPOSITORY:-}" == traynor1987/NovaOS-Test-Delivery && "${GITHUB_REPOSITORY_ID:-}" == 1511445943 && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
cd "$(git rev-parse --show-toplevel)"
[[ "$(git rev-parse HEAD)" == "${NOVAOS_TEST_SOURCE:?}" ]]
[[ "$(git rev-parse HEAD^{tree})" == "${NOVAOS_TEST_TREE:?}" ]]
[[ -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
[[ -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
unset PYTHONOPTIMIZE
# Pending admission must fail before creating the private output or touching inputs.
PYTHONPATH=scripts/photointelligence python3 -B - <<'PYADMISSION'
import json
from pathlib import Path
from stage_packaged_models import admission_pins
admission_pins(json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text()))
PYADMISSION
private_root=$(realpath -e "${RUNNER_TEMP:?}")
work=$(mktemp -d "$private_root/nova109-private-journey.XXXXXXXX")
success=false
trap 'if [[ "$success" != true ]]; then rm -rf -- "$work"; fi' EXIT
bash scripts/build_novaos109_test_edition.sh "$1" "$2" "$work/installer"
apk="$work/installer/NovaOS-2.6.6-Build109-Test-Edition.apk"
tests="$work/installer/instrumentation.apk"
python3 -B scripts/run_novaos109_test_edition.py "$apk" "$tests" "$2" "$work/journey"
# A successful process exit alone is insufficient. Bind the private receipt again
# to the same exact builder bytes and complete journey test inventory.
PYTHONPATH=scripts python3 -B - "$work" <<'PYRECEIPT'
import json
import os
from pathlib import Path
import sys
from run_novaos109_test_edition import CASES, INSTALLER_NAME, verify_builder_receipt, require
root=Path(sys.argv[1])
source=os.environ["NOVAOS_TEST_SOURCE"]
apk_sha,test_sha=verify_builder_receipt(root/"installer"/INSTALLER_NAME,
                                      root/"installer"/"instrumentation.apk",
                                      source,source)
receipt_path=root/"journey"/"receipt.json"
require(receipt_path.is_file() and not receipt_path.is_symlink(),"Missing exact journey receipt")
receipt=json.loads(receipt_path.read_text())
require(receipt.get("decision")=="PASS" and receipt.get("source_sha")==source and
        receipt.get("apk_sha256")==apk_sha and receipt.get("instrumentation_sha256")==test_sha and
        receipt.get("cases")==list(CASES),"Journey receipt does not match exact signed pair")
PYRECEIPT
success=true
printf '%s\n' "PRIVATE VERIFIED TEST EDITION: $work" "No automatic upload or publication. Review receipt before owner delivery."
