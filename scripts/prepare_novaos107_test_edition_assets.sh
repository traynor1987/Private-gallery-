#!/usr/bin/env bash
# Owner-only Test Edition delivery preparation; never production tasks or credentials.
# The caller must bind this script to a reviewed source and run the full signed
# emulator journey + effective manifest verifier before uploading an owner APK.
set -euo pipefail
umask 077
[[ $# == 2 ]] || { echo "Usage: $0 exact-local-model-input new-approved-assets-output"; exit 2; }
[[ "$GITHUB_REPOSITORY" == "traynor1987/Private-gallery-" && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
root=$(git rev-parse --show-toplevel)
cd "$root"
# Fail before touching model files or generating any signing key.
PYTHONPATH=scripts/photointelligence python3 -B - <<'PYADMISSION'
from pathlib import Path
import json
from stage_packaged_models import admission_pins
record=json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text())
admission_pins(record)
assert record.get("status")=="approved"
PYADMISSION
[[ -z "${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_STORE_FILE:-}" && -z "${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_STORE_PASSWORD:-}" && -z "${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_KEY_ALIAS:-}" && -z "${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_KEY_PASSWORD:-}" ]]
python3 scripts/photointelligence/stage_packaged_models.py "$1" "$2"
echo "Approved asset input staged; no signing, build or publication performed."
