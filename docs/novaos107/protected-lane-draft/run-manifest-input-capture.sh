#!/usr/bin/env bash
# Only the protected scratch evidence is retained. No APK, signer, or upload operation.
set -euo pipefail
product=aa51b3ae8709ebbb1d8a100d296e1c18a390d39a
[[ $# == 4 ]] || { echo 'Usage: run.sh APPROVED_ASSET_DIR OWNED_RUNTIME_AAR VERIFIED_COMPOSE_INIT EMPTY_PRIVATE_OUTPUT' >&2; exit 2; }
[[ ${NOVAOS_MANIFEST_EVIDENCE_APPROVED:-} == "$product" ]]
: "${RUNNER_TEMP:?Protected runner scratch required}"
for key in PRIVATE_GALLERY_STORE_FILE PRIVATE_GALLERY_STORE_PASSWORD PRIVATE_GALLERY_KEY_ALIAS PRIVATE_GALLERY_KEY_PASSWORD; do
    [[ ! -v "$key" && ! -v "ORG_GRADLE_PROJECT_$key" ]] || { echo 'Signing material forbidden' >&2; exit 1; }
done
for key in GRADLE_OPTS JAVA_OPTS JDK_JAVA_OPTIONS JAVA_TOOL_OPTIONS _JAVA_OPTIONS; do
    [[ ! -v "$key" ]] || { echo 'Ambient build options forbidden' >&2; exit 1; }
done
wrapper=$(git rev-parse HEAD)
[[ "$(git show -s --format=%P "$wrapper")" == "$product" && -z "$(git status --porcelain --untracked-files=all)" ]]
assets=$(realpath -e "$1"); aar=$(realpath -e "$2"); compose=$(realpath -e "$3"); output=$(realpath -e "$4")
[[ ! -L "$3" && $(sha256sum "$compose" | cut -d' ' -f1) == 1d59be3424830fb9e2488326fade09f0adedc9985309ffee24293b1b79df030e ]]
tmp=$(realpath -e "$RUNNER_TEMP")
[[ "$output" == "$tmp/"* && "$output" != "$tmp" && -d "$output" && -z "$(ls -A "$output")" && ! -L "$4" ]]
java -version 2>&1 | grep -F '17.0.21+2' >/dev/null
source_dir=$(mktemp -d "$tmp/novaos107-manifest-source.XXXXXXXX")
rmdir "$source_dir"
repo=$(git rev-parse --show-toplevel)
capture="$repo/docs/novaos107/protected-lane-draft/capture-manifest-inputs.gradle"
git worktree add --detach "$source_dir" "$product"
trap 'git -C "$repo" worktree remove --force "$source_dir"' EXIT
export NOVAOS_MANIFEST_EVIDENCE_DIR="$output"
unset GH_TOKEN GITHUB_TOKEN
cd "$source_dir"
[[ $(git rev-parse 'HEAD^{tree}') == 9ef0e27af040aaec84fa1bfaa14caed56abd32de ]]
PYTHONPATH=scripts python3 -B -c 'import os; from pathlib import Path; from novaos_security_shard_runtime import verify_compose_seed; verify_compose_seed(Path(os.environ["RUNNER_TEMP"]) / "novaos100-compose-seed")'
# Existing prime/Compose seed procedure must have been authenticated by the protected caller.
./gradlew --init-script "$compose" --init-script "$capture" --no-daemon --no-configuration-cache --console=plain \
    -PnovaPhotoModelApprovedAssets="$assets" -PnovaPhotoOwnedRuntimeAar="$aar" \
    :app:captureFrozenManifestEvidence
[[ -s "$output/manifest-input-receipt.json" ]]
[[ ! -d app/build/outputs/apk ]]
git diff --exit-code
python3 - "$output" <<'PY'
import json, pathlib, sys
root=pathlib.Path(sys.argv[1])
data=json.loads((root/'manifest-input-receipt.json').read_text())
print(json.dumps({'status':data['status'],'product_commit':data['product_commit'],
    'ordered_manifests':len(data['ordered_dependency_manifests']),
    'merged_manifest_generated':False,'apk_generated':False},sort_keys=True))
PY
