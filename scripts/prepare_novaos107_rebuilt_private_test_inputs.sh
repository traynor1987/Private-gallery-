#!/usr/bin/env bash
# Inactive candidate route: regenerate exact independently verified model bytes.
# Real distribution admission must select and supply the exact owned runtime AAR.
# Nothing here creates a key, packages an APK, or uploads any bytes.
set -euo pipefail
umask 077
[[ $# == 2 ]] || { echo "Usage: $0 new-private-input-dir exact-local-reviewed-runtime.aar"; exit 2; }
[[ "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
cd "$(git rev-parse --show-toplevel)"
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" ]]
[[ -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
[[ -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
unset PYTHONOPTIMIZE
# The normal admission gate is the first source of authority, never candidate evidence.
PYTHONPATH=scripts/photointelligence python3 -B - <<'PY'
import json
from pathlib import Path
from stage_packaged_models import admission_pins
from verify_packaged_models import AAR_SHA256
record=json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text())
pins=admission_pins(record)
expected={
    "semantic-uint8.onnx":(24775439,24775439,"6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9"),
    "sensitive.onnx":(6637319,6637319,"8b0c0b894c7ca9bc895f7e20f519099abd129740b562222d2575ca6f9ef2b507"),
    "tokenizer.json":(3642073,3642073,"6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35"),
}
if {k:v for k,v in pins.items() if not k.startswith("licenses/")}!=expected:
    raise ValueError("Canonical admission has not selected these exact rebuilt model pins")
if record.get("runtime",{}).get("aar_sha256")!=AAR_SHA256:
    raise ValueError("Canonical admitted runtime does not match exact post-package runtime verifier")
PY
# Independently require the exact reviewed V6 runtime before local input access or retrieval.
python3 -B scripts/verify_novaos107_owned_runtime.py gate >/dev/null
private_root=$(realpath -e "${RUNNER_TEMP:?}")
[[ "$private_root" == /* && "$private_root" != / ]]
[[ ! -e "$1" && ! -L "$1" && -f "$2" && ! -L "$2" ]]
out=$(realpath -m "$1")
aar=$(realpath -e "$2")
[[ "$out" == "$private_root/"* && -d "$(dirname "$out")" && "$aar" == "$private_root/"* ]]
mkdir -m 700 "$out"
success=false
trap 'if [[ "$success" != true ]]; then rm -rf -- "$out"; fi' EXIT
# Require the actual local runtime first; this is never a way to choose a new runtime.
PYTHONPATH=scripts/photointelligence python3 -B - "$aar" "$out/onnxruntime.aar" <<'PY'
from pathlib import Path
import sys
from stage_packaged_models import copy_verified
from verify_packaged_models import AAR_SHA256, AAR_SIZE
src,dest=map(Path,sys.argv[1:])
copy_verified(src,dest,(AAR_SIZE,AAR_SIZE,AAR_SHA256))
PY
recipes="$PWD/scripts/photointelligence/rebuilt-test-model-recipes"
(cd "$recipes" && sha256sum --check - <<'HASH'
6e521ef3144905bd6c5c4b32cd710ca70c873a8427975994a11cc6f271a9e9cd  semantic.py
ea31f95560a255b7bf50ff2ae8c026f5a241c3964e91bad935e5c11e4f49bb03  semantic.requirements.txt
70af1a2f3d82dacb4b3b9790357d73c66a90b11219d39933d92cb0b76b4890aa  sensitive.py
392a479ffdf9c88ef894a294594ce58d224e2b9ecebace10646138adc96f35ec  sensitive.requirements.txt
HASH
)
mkdir -m 700 -p "$out/raw-assets/photointelligence/licenses" "$out/rebuild-receipts"
# Every retrieval is immutable and verified BEFORE loading any checkpoint/graph.
get() {
    local url="$1" file="$2" maximum="$3" exact="$4" digest="$5" n
    curl --fail --location --silent --show-error --proto '=https' --proto-redir '=https' \
        --max-time 180 --max-filesize "$maximum" "$url" -o "$file"
    n=$(wc -c < "$file")
    ((n>0 && n<=maximum && (exact<0 || n==exact)))
    printf '%s  %s\n' "$digest" "$file" | sha256sum --check --status
}
tools() {
    local mode="$1" venv="$2" pip
    python3 -m venv "$venv"
    pip="$venv/bin/pip"
    local cpu=('torch==2.7.1+cpu')
    if [[ "$mode" == sensitive ]]; then cpu+=('torchvision==0.22.1+cpu'); fi
    "$pip" --isolated install --only-binary=:all: --index-url https://download.pytorch.org/whl/cpu \
        --constraint "$recipes/$mode.requirements.txt" "${cpu[@]}"
    "$pip" --isolated install --only-binary=:all: --index-url https://pypi.org/simple \
        --requirement "$recipes/$mode.requirements.txt"
    "$pip" --isolated freeze | LC_ALL=C sort >"$out/rebuild-receipts/$mode.python-versions.txt"
    diff -u <(LC_ALL=C sort "$recipes/$mode.requirements.txt") "$out/rebuild-receipts/$mode.python-versions.txt"
}
semantic="$out/semantic-source"; mkdir -m 700 -p "$semantic/source"
source_base=https://huggingface.co/wkcn/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M/resolve/a2a8c6eaa2549ad66eb7c31b85022bf58273a26c
reference_base=https://huggingface.co/onnx-community/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M-ONNX/resolve/9463a9c508a344c837ffefe9d724f3827bf2dc79
get "$source_base/model.safetensors" "$semantic/source/model.safetensors" 93812468 93812468 9339ee3d736344d0ddcaa6c03edc9f89688f08caaea5401220885233da726fcc
get "$source_base/config.json" "$semantic/source/config.json" 200000 -1 c586d856dbd5589b67525db9e791ee0917402405672c7773aead373efb7d7bca
get "$reference_base/onnx/model.onnx" "$semantic/reference-fp.onnx" 94071688 94071688 31d28cb07209533d10fc4fef73ac324ce17de6741a2372e7e1531a4ac8fdaeb2
get "$reference_base/onnx/model_uint8.onnx" "$semantic/reference-uint.onnx" 24281512 24281512 10921310ddef06557ec1598d1260470a0a4db53f70ffe0deb60b946dcad6d27a
tools semantic "$out/semantic-venv"
HF_HUB_OFFLINE=1 TRANSFORMERS_OFFLINE=1 HF_HUB_DISABLE_TELEMETRY=1 "$out/semantic-venv/bin/python" "$recipes/semantic.py" "$semantic" >"$out/rebuild-receipts/semantic.json"
sensitive="$out/sensitive-source"; mkdir -m 700 "$sensitive"
source_base=https://huggingface.co/Marqo/nsfw-image-detection-384/resolve/0c26ec22111b83f106d72a55f611ec35962bcb65
get "$source_base/model.safetensors" "$sensitive/source.safetensors" 22404720 22404720 6bf2e0f64a1d20169736c2836e3a787b12379fdc08ba87f7d94a7a3d58eeefce
get "$source_base/config.json" "$sensitive/config.json" 629 629 ae848d1dca0aeccd38f2ebb4b1bb47219cdc7f34e3ddc50c8d6430abe74d79b4
get "https://huggingface.co/kasimtmc/nsfw-image-detection-384-onnx/resolve/8a2d1b7d93d38688c6f9a38767c16acd7de4280b/nsfw_vit_tiny_384_int8.onnx" "$sensitive/reference.onnx" 6661897 6661897 20cc99a8986320972273253325975203f2a647ca0010a1ac9c869a0dbb9eb77d
tools sensitive "$out/sensitive-venv"
HF_HUB_OFFLINE=1 TRANSFORMERS_OFFLINE=1 HF_HUB_DISABLE_TELEMETRY=1 OMP_NUM_THREADS=1 MKL_NUM_THREADS=1 "$out/sensitive-venv/bin/python" "$recipes/sensitive.py" "$sensitive" >"$out/rebuild-receipts/sensitive.json"
# Only copy matching independently rebuilt outputs; check both repeats and full graph pins.
PYTHONPATH=scripts/photointelligence python3 -B - "$out" <<'PY'
import json
from pathlib import Path
import sys
from stage_packaged_models import admission_pins, copy_verified
root=Path(sys.argv[1])
record=json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text())
pins=admission_pins(record)
for mode, quant, asset, fp_digest, fp_bytes in [
    ("semantic","uint8","semantic-uint8.onnx","41dd51c1d0f7e2fdd829ce0ca4ec5782d8b0c135801c9cb9adea55f8b4184623",94140445),
    ("sensitive","int8","sensitive.onnx","9d22d35b12239410b320425179ce3c1fd2a2ff0455254cc0e47ff00404fb6367",22472582),
]:
    evidence=json.loads((root/"rebuild-receipts"/(mode+".json")).read_text())
    if evidence.get("release_admitted") is not False or evidence.get("same_run_repeat_fp32") is not True or evidence.get("same_run_repeat_"+quant) is not True:
        raise ValueError("Missing exact reproducibility evidence")
    exports=evidence.get("exports")
    expected=pins[asset]
    if not isinstance(exports,list) or len(exports)!=2 or any(e["fp32"]["sha256"]!=fp_digest or e["fp32"]["bytes"]!=fp_bytes or e[quant]["sha256"]!=expected[2] or e[quant]["bytes"]!=expected[1] for e in exports):
        raise ValueError("Exact candidate rebuild differs from independently verified receipts")
    source=root/(mode+"-source")
    for i in (1,2):
        # Rehash actual bytes, not just recipe output metadata.
        scratch=root/(mode+"-check")
        copy_verified(source/f"candidate-{i}.onnx",scratch,(fp_bytes,fp_bytes,fp_digest)); scratch.unlink()
        copy_verified(source/f"candidate-{i}-{quant}.onnx",scratch,expected); scratch.unlink()
    copy_verified(source/f"candidate-1-{quant}.onnx",root/"raw-assets/photointelligence"/asset,expected)
PY
get "$reference_base/tokenizer.json" "$out/raw-assets/photointelligence/tokenizer.json" 3642073 3642073 6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35
# Stage only exact tracked notices from canonical approved paths.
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
for name,raw in sorted(mapping.items()):
    if not isinstance(raw,str): raise ValueError("Invalid approved notice path")
    path=Path(raw)
    if path.is_absolute() or ".." in path.parts or path.name!=name or not path.is_relative_to(base):
        raise ValueError("Refusing unexpected approved notice path")
    if any((root/Path(*path.parts[:i])).is_symlink() for i in range(1,len(path.parts)+1)):
        raise ValueError("Refusing symlinked approved notice source")
    subprocess.run(["git","ls-files","--error-unmatch","--",str(path)],check=True,stdout=subprocess.DEVNULL)
    copy_verified(root/path,destination/name,pins["licenses/"+name])
PY
python3 -B scripts/photointelligence/stage_packaged_models.py "$out/raw-assets" "$out/assets"
rm -rf -- "$out/raw-assets" "$out/semantic-source" "$out/sensitive-source" "$out/semantic-venv" "$out/sensitive-venv"
success=true
echo "Exact admitted rebuilt model/notice and selected runtime staged; no APK, signing, upload or publication."
