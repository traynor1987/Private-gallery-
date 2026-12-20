#!/usr/bin/env bash
# Explicit diagnostic-only staging into a new, caller-owned directory.
# Never invoked by the application or production Gradle task.
set -euo pipefail
umask 077
[[ $# == 2 ]] || { echo "Specify a new diagnostic assets directory and local rebuilt semantic candidate"; exit 1; }
local_semantic="$2"
[[ -f "$local_semantic" && ! -L "$local_semantic" && "$(wc -c < "$local_semantic")" == 24775439 ]]
printf '%s  %s\n' '6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9' "$local_semantic" | sha256sum --check --status
out="$1"
[[ ! -e "$out" && ! -L "$out" ]] || { echo "Refusing existing destination"; exit 1; }
mkdir -m 700 -- "$out"
trap 'rm -f -- "$out/photointelligence/semantic-uint8.onnx" "$out/photointelligence/sensitive.onnx" "$out/photointelligence/tokenizer.json"; rmdir -- "$out/photointelligence" "$out" 2>/dev/null || true' EXIT
mkdir -m 700 -- "$out/photointelligence"
base="https://huggingface.co/onnx-community/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M-ONNX/resolve/9463a9c508a344c837ffefe9d724f3827bf2dc79"
sens="https://huggingface.co/kasimtmc/nsfw-image-detection-384-onnx/resolve/8a2d1b7d93d38688c6f9a38767c16acd7de4280b"
get(){
  local url="$1" name="$2" limit="$3" exact="$4" digest="$5" path="$out/photointelligence/$2"
  curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' --max-time 180 --max-filesize "$limit" "$url" -o "$path"
  local n; n=$(wc -c < "$path")
  if (( n <= 0 || n > limit || (exact >= 0 && n != exact) )); then echo "Invalid model size"; exit 1; fi
  printf '%s  %s\n' "$digest" "$path" | sha256sum --check --status
}
cp -- "$local_semantic" "$out/photointelligence/semantic-uint8.onnx"
[[ "$(wc -c < "$out/photointelligence/semantic-uint8.onnx")" == 24775439 ]]
printf '%s  %s\n' '6a95ce9f2dbbe621b68820d56625a811624d075f4553ef0b115abc9ecb8a11d9' "$out/photointelligence/semantic-uint8.onnx" | sha256sum --check --status
get "$sens/nsfw_vit_tiny_384_int8.onnx" sensitive.onnx 6661897 6661897 20cc99a8986320972273253325975203f2a647ca0010a1ac9c869a0dbb9eb77d
get "$base/tokenizer.json" tokenizer.json 3642073 3642073 6d9109cc838977f3ca94a379eec36aecc7c807e1785cd729660ca2fc0171fb35
trap - EXIT
echo "Diagnostic assets verified; not approved for release redistribution."
