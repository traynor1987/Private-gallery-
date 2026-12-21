#!/usr/bin/env bash
# Only the protected scratch evidence is retained. No APK, signer, or upload operation.
set -euo pipefail
product=45bfd6d3bd332e8a409dfa043df01da1d93296b7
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
# Verify the actual selected runtime, not a substring of its human-readable banner.
# Pin JAVA_HOME and PATH together before running any Gradle operation.
require_exact_java17() {
    local key home executable selected java_info
    for key in GRADLE_OPTS JAVA_OPTS JDK_JAVA_OPTIONS JAVA_TOOL_OPTIONS _JAVA_OPTIONS; do
        [[ ! -v "$key" ]] || { echo 'Pinned Java: ambient JVM/build options forbidden' >&2; return 1; }
    done
    [[ -n "${JAVA_HOME:-}" ]] || { echo 'Pinned Java: JAVA_HOME missing' >&2; return 1; }
    home=$(realpath -e "$JAVA_HOME") || { echo 'Pinned Java: JAVA_HOME unavailable' >&2; return 1; }
    [[ "$home" == /* && "$home" != / && -d "$home" && -x "$home/bin/java" ]] ||
        { echo 'Pinned Java: invalid JDK home' >&2; return 1; }
    executable=$(realpath -e "$home/bin/java") || return 1
    [[ "$executable" == "$home/bin/java" ]] || { echo 'Pinned Java: executable escapes selected JDK' >&2; return 1; }
    export JAVA_HOME="$home"
    export PATH="$home/bin:$PATH"
    hash -r
    selected=$(command -v java) || return 1
    [[ "$(realpath -e "$selected")" == "$executable" ]] || { echo 'Pinned Java: PATH and JAVA_HOME disagree' >&2; return 1; }
    # The resolver cache label is stale; bind the exact observed patched JDK files.
    [[ -f "$home/release" && ! -L "$home/release" && -f "$home/lib/modules" && ! -L "$home/lib/modules" ]] ||
        { echo 'Pinned Java: missing or symlinked JDK identity files' >&2; return 1; }
    printf '%s  %s\n' 3dcf7fa88c1e234112c5427e63525986748ca1b4d5b91bd335eef7b47a40397b "$home/release" c561f8faf179d99738edff775993c5363f9d5166778831fef7d362c7936dd70f "$home/bin/java" 4ac99862eab73c94d3f7fe4d76c84c3f618714cedf36b40e29f05fdedf0cfe2a "$home/lib/modules" |
        /usr/bin/sha256sum -c --status || { echo 'Pinned Java: exact patched JDK file digest mismatch' >&2; return 1; }
    java_info=$("$executable" -XshowSettings:properties -version 2>&1) ||
        { echo 'Pinned Java: runtime inspection failed' >&2; return 1; }
    python3 -B -c '
import os, re, sys
wanted = {"java.home", "java.version", "java.runtime.version", "java.vm.version", "java.vendor", "java.vm.vendor"}
found = {}
for line in sys.stdin:
    m = re.fullmatch(r"\s*([A-Za-z.]+)\s*=\s*(.*?)\s*", line)
    if m and m[1] in wanted:
        if m[1] in found:
            raise SystemExit("Pinned Java: duplicate runtime property " + m[1])
        found[m[1]] = m[2]
if set(found) != wanted:
    raise SystemExit("Pinned Java: missing runtime property " + ",".join(sorted(wanted-set(found))))
def need(ok, key):
    if not ok:
        raise SystemExit("Pinned Java: mismatch " + key + "=" + repr(found[key])[:180])
need(os.path.realpath(found["java.home"]) == os.environ["JAVA_HOME"], "java.home")
need(found["java.version"] == "17.0.21.1", "java.version")
# Exact observed patched runtime from hosted-runner identity probe 50910742136.
for key in ("java.runtime.version", "java.vm.version"):
    need(found[key] == "17.0.21.1+2", key)
for key in ("java.vendor", "java.vm.vendor"):
    need(found[key] == "Eclipse Adoptium", key)
print("Pinned Temurin Java runtime verified: " + found["java.runtime.version"] + "; canonical JAVA_HOME/PATH agree")
' <<<"$java_info"
}

require_exact_java17
source_dir=$(mktemp -d "$tmp/novaos107-manifest-source.XXXXXXXX")
rmdir "$source_dir"
repo=$(git rev-parse --show-toplevel)
capture="$repo/docs/novaos107/protected-lane-draft/capture-manifest-inputs.gradle"
git worktree add --detach "$source_dir" "$product"
trap 'git -C "$repo" worktree remove --force "$source_dir"' EXIT
export NOVAOS_MANIFEST_EVIDENCE_DIR="$output"
export NOVAOS_RETAINED_MANIFEST_RECEIPT="$repo/docs/novaos107/protected-lane-draft/retained-v23-release-input-receipt.json"
[[ -f "$NOVAOS_RETAINED_MANIFEST_RECEIPT" && ! -L "$NOVAOS_RETAINED_MANIFEST_RECEIPT" ]]
printf "%s  %s\n" 370736982f1741536196f37fd9945e1d3c1ad7eb7c377383db34a198dd9104d7 "$NOVAOS_RETAINED_MANIFEST_RECEIPT" | sha256sum -c --status
unset GH_TOKEN GITHUB_TOKEN
cd "$source_dir"
[[ $(git rev-parse 'HEAD^{tree}') == 26d23deb7f6bae282ef942ae458c528e7f7ebfdd ]]
PYTHONPATH=scripts python3 -B -c 'import os; from pathlib import Path; from novaos_security_shard_runtime import verify_compose_seed; verify_compose_seed(Path(os.environ["RUNNER_TEMP"]) / "novaos100-compose-seed")'
# Existing prime/Compose seed procedure must have been authenticated by the protected caller.
./gradlew --init-script "$compose" -Dorg.gradle.java.home="$JAVA_HOME" --init-script "$capture" --no-daemon --no-configuration-cache --console=plain \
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
