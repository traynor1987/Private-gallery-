#!/usr/bin/env bash
# Draft only: reproduce final reviewed owned-source AAR in private runner scratch.
# Exact V6 candidate result pins are set; independent owned-runtime admission is not.
set -euo pipefail
umask 077
[[ $# == 1 && "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
cd "$(git rev-parse --show-toplevel)"
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(realpath -e "${GITHUB_WORKSPACE:?}")" == "$PWD" ]]
[[ -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
[[ -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
unset PYTHONOPTIMIZE V5_ARTIFACT_TOKEN GH_TOKEN GITHUB_TOKEN
# Real model admission, final source-owned runtime selection, exact reviewed pins
# and all verified V5/V6 metadata are mandatory before source build or output.
python3 -B scripts/verify_novaos107_owned_runtime.py gate >/dev/null
private_root=$(realpath -e "${RUNNER_TEMP:?}")
[[ "$private_root" == /* && "$private_root" != / && "$private_root" == "$RUNNER_TEMP" ]]
[[ ! -e "$1" && ! -L "$1" ]]
out=$(realpath -m "$1")
[[ "$out" == "$private_root/nova107-reviewed-runtime.aar" ]]
evidence="$private_root/nova107-reviewed-runtime-evidence"
[[ -d "$evidence" && ! -L "$evidence" ]]
python3 -B scripts/verify_novaos107_owned_runtime.py verify --evidence "$evidence"
root="$private_root/nova107-ort"
merge="$private_root/nova107-owned-repeat"
[[ ! -e "$root" && ! -L "$root" && ! -e "$merge" && ! -L "$merge" ]]
mkdir -m 700 "$merge"
trap 'rm -rf -- "$root" "$merge"' EXIT
mkdir -m 700 "$merge/evidence" "$merge/private"
for abi in x86_64 arm64-v8a; do
    cp -- "$evidence/$abi-v5.zip" "$merge/private/$abi-v5.zip"
done
# Exact successful V6 build block, unchanged source/tool pins, no binary caches
# and no metadata download credential in its environment.
export ORT_COMMIT=f217402897f40ebba457e2421bc0a4702771968e
export VCPKG_COMMIT=b02e341c927f16d991edbd915d8ea43eac52096c
export VCPKG_BINARY_SOURCES=clear VCPKG_DISABLE_METRICS=1 NDK_VERSION=28.0.13004108
recipe=scripts/photointelligence/rebuilt-test-runtime-recipes/owned-runtime-v6-build.txt
printf '%s  %s\n' d3d2b77f99e2b966673e2cc1ab921fd4abd295df7c6b3e45f16789bf0d380966 "$recipe" | sha256sum --check --status
bash "$recipe"
# Re-run the actual admission and exact metadata/merged-byte gates immediately
# before emitting the single local AAR. No substitution of the publisher pins.
python3 -B scripts/verify_novaos107_owned_runtime.py emit --evidence "$evidence" --work "$merge/private" --output "$out"
