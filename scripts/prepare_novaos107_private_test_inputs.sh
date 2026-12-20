#!/usr/bin/env bash
# Prepare only genuinely admitted immutable inputs in private runner temp.
# This route is bound to the existing publisher AAR and community model pins.
# If admission selects a different candidate, review and update ALL matching
# retrieval and validation pins before use. This script never signs APKs.
set -euo pipefail
umask 077
[[ $# == 1 ]] || { echo "Usage: $0 new-private-input-dir"; exit 2; }
[[ "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
cd "$(git rev-parse --show-toplevel)"
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" ]]
[[ -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
[[ -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
unset PYTHONOPTIMIZE
# Fail closed before input-path inspection, directories, or external retrieval.
PYTHONPATH=scripts/photointelligence python3 -B - <<'PY'
import json
from pathlib import Path
from stage_packaged_models import admission_pins
from verify_packaged_models import AAR_SHA256
record=json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text())
admission_pins(record)
if record.get("runtime",{}).get("coordinate")!="com.microsoft.onnxruntime:onnxruntime-android:1.22.0" or record["runtime"].get("aar_sha256")!=AAR_SHA256:
    raise ValueError("Reviewed runtime does not match current publisher acquisition route")
PY
private_root=$(realpath -e "${RUNNER_TEMP:?}")
[[ "$private_root" == /* && "$private_root" != / ]]
[[ ! -e "$1" && ! -L "$1" ]]
out=$(realpath -m "$1")
[[ "$out" == "$private_root/"* && -d "$(dirname "$out")" ]]
mkdir -m 700 "$out"
success=false
trap 'if [[ "$success" != true ]]; then rm -rf -- "$out"; fi' EXIT
bash scripts/photointelligence/prepare_candidate_assets.sh "$out/raw-assets"
mkdir -m 700 "$out/raw-assets/photointelligence/licenses"
# Only the exactly approved tracked notice texts can enter the staging input.
# Validate the complete mapping and all ancestor paths; never read unknown
# manifest paths before admission has succeeded.
PYTHONPATH=scripts/photointelligence python3 -B - "$out/raw-assets/photointelligence/licenses" <<'PY'
import json
from pathlib import Path
import subprocess
import sys
from stage_packaged_models import NOTICE_NAMES, admission_pins, copy_verified
root=Path.cwd()
record=json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text())
pins=admission_pins(record)
mapping=record.get("notice_candidate_paths")
if not isinstance(mapping,dict) or set(mapping)!=NOTICE_NAMES:
    raise ValueError("Incomplete approved notice source mapping")
base=Path("docs/novaos107/photo-model-attribution-review")
destination=Path(sys.argv[1])
for name, raw in sorted(mapping.items()):
    if not isinstance(raw,str):
        raise ValueError("Invalid approved notice path")
    path=Path(raw)
    if path.is_absolute() or ".." in path.parts or path.name!=name or not path.is_relative_to(base):
        raise ValueError("Refusing unexpected approved notice path")
    if any((root/Path(*path.parts[:i])).is_symlink() for i in range(1,len(path.parts)+1)):
        raise ValueError("Refusing symlinked approved notice source")
    subprocess.run(["git","ls-files","--error-unmatch","--",str(path)],check=True,stdout=subprocess.DEVNULL)
    copy_verified(root/path,destination/name,pins["licenses/"+name])
PY
# Existing release-stage verifier independently validates all exact input bytes,
# including proposed model bytes and all mandatory notice digests.
python3 -B scripts/photointelligence/stage_packaged_models.py "$out/raw-assets" "$out/assets"
rm -rf -- "$out/raw-assets"
curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
    --max-time 180 --max-filesize 28515295 \
    https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.22.0/onnxruntime-android-1.22.0.aar \
    -o "$out/onnxruntime.aar"
[[ "$(wc -c < "$out/onnxruntime.aar")" == 28515295 ]]
PYTHONPATH=scripts/photointelligence python3 -B - "$out/onnxruntime.aar" <<'PY'
from pathlib import Path
import sys
from verify_packaged_models import AAR_SHA256, file_digest
if file_digest(Path(sys.argv[1]))!=AAR_SHA256:
    raise ValueError("Exact publisher AAR hash mismatch")
PY
success=true
echo "Verified admitted private model, notice and publisher AAR inputs only; no signing, build or publication."
