#!/usr/bin/env bash
# Local protected runner: capture/merge-only now, package only with independently reviewed XML.
set -euo pipefail
umask 077
product=0d6eb3a5825597feaa9ac4e3fb565efa79494144
candidate=64d876fe2ba1383b654b17f737861d1cb87af150
tree=424e0d6bf1967beb33f5795b84c033189f6aea66
[[ ${NOVAOS_MANIFEST_EVIDENCE_APPROVED:-} == "$product" ]]
: "${RUNNER_TEMP:?Protected scratch required}"
repo=$(git rev-parse --show-toplevel); here="$repo/docs/novaos107/protected-lane-draft"
[[ $(git show -s --format=%P HEAD) == "$product" && -z $(git status --porcelain --untracked-files=all) ]]
[[ $(git rev-parse "$candidate^{tree}") == "$tree" && $(git show -s --format=%P "$candidate") == "$product" ]]
for key in PRIVATE_GALLERY_STORE_FILE PRIVATE_GALLERY_STORE_PASSWORD PRIVATE_GALLERY_KEY_ALIAS PRIVATE_GALLERY_KEY_PASSWORD; do
    [[ ! -v "$key" && ! -v "ORG_GRADLE_PROJECT_$key" ]] || { echo 'Signing material present' >&2; exit 1; }
done
phase=${1:?}; shift
[[ $# == 4 || ( "$phase" == package && $# == 5 ) ]]
assets=$(realpath -e "$1"); aar=$(realpath -e "$2"); compose=$(realpath -e "$3")
[[ ! -L "$3" && $(sha256sum "$compose" | cut -d' ' -f1) == 1d59be3424830fb9e2488326fade09f0adedc9985309ffee24293b1b79df030e ]]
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
scratch=$(realpath -e "$RUNNER_TEMP")
if [[ "$phase" == preflight ]]; then
    out=$(realpath -e "$4")
    [[ "$out" == "$scratch/"* && "$out" != "$scratch" && -d "$out" && ! -L "$4" && -z $(ls -A "$out") ]]
    mkdir -m 700 "$out/release-inputs" "$out/candidate-manifest"
    bash "$here/run-manifest-input-capture.sh" "$assets" "$aar" "$compose" "$out/release-inputs"
elif [[ "$phase" != package ]]; then
    echo 'Expected preflight or package' >&2; exit 2
fi
work=$(mktemp -d "$scratch/novaos107-candidate-worktree.XXXXXXXX")
rmdir "$work"
git worktree add --detach "$work" "$candidate"
trap 'git -C "$repo" worktree remove --force "$work"' EXIT
cd "$work"
[[ $(git rev-parse HEAD) == "$candidate" && $(git rev-parse 'HEAD^{tree}') == "$tree" ]]
export NOVAOS_UNSIGNED_CANDIDATE_APPROVED="$candidate"
unset GH_TOKEN GITHUB_TOKEN
if [[ "$phase" == preflight ]]; then
    export NOVAOS_MANIFEST_RECEIPT="$out/release-inputs/manifest-input-receipt.json"
    export NOVAOS_MANIFEST_CANDIDATE_DIR="$out/candidate-manifest"
    status=0
    git grep -nI -E 'BUILD_TYPE|getBuildType|unsignedProductionCandidate|BuildConfig[[:space:]]*::class|Class\.forName\([^)]*BuildConfig' -- app/src/main app/src/release app/src/nativeMessaging >/dev/null || status=$?
    [[ $status == 1 ]] || { echo 'Variant-dependent source requires review' >&2; exit 1; }
    ./gradlew --init-script "$compose" -Dorg.gradle.java.home="$JAVA_HOME" --init-script "$here/compare-candidate-manifest.gradle" \
      --no-daemon --no-build-cache --no-configuration-cache --console=plain -Pkotlin.incremental=false \
      -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 \
      -PnovaosUnsignedProductionCandidate=true -PnovaPhotoModelApprovedAssets="$assets" -PnovaPhotoOwnedRuntimeAar="$aar" \
      :app:processUnsignedProductionCandidateMainManifest
    [[ ! -d app/build/outputs/apk ]]
    python3 - "$out" <<'PY'
import importlib.util,json,pathlib,sys
out=pathlib.Path(sys.argv[1]); candidate=out/'candidate-manifest/candidate-merged-manifest.xml'
spec=importlib.util.spec_from_file_location('verifier', 'scripts/verify_novaos107_unsigned_candidate.py')
mod=importlib.util.module_from_spec(spec);spec.loader.exec_module(mod)
checks=mod.verify_source_declarations(candidate.read_bytes(),[(pathlib.Path('app/src')/v/'AndroidManifest.xml').read_bytes() for v in ('main','release')])
receipt=json.loads((out/'candidate-manifest/candidate-merge-receipt.json').read_text())
assert receipt['merged_manifest_sha256']==mod.digest(candidate)
print(json.dumps({'status':'manifest-only-review-required','source_declarations':checks,
 'manifest_sha256':receipt['merged_manifest_sha256'],'apk_generated':False},sort_keys=True))
PY
else
    [[ ${NOVAOS_MANIFEST_REVIEW_APPROVED:-} == "$5" && "$5" =~ ^[0-9a-f]{64}$ ]] ||
        { echo 'Separate reviewed full expected manifest digest required' >&2; exit 1; }
    # No candidate APK is ever uploaded or retained by the candidate runner.
    bash scripts/run_novaos107_unsigned_candidate.sh "$product" "$candidate" "$assets" "$aar" "$4" "$5"
fi
