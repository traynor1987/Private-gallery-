#!/usr/bin/env bash
# Local protected runner: capture/merge-only now, package only with independently reviewed XML.
set -euo pipefail
umask 077
product=b410e0fd04b86d66b89795b00c2eaffa96e42654
candidate=e546f5a29f5915354a247d9c896e07bf553b0aea
tree=0f839dfac51e83be449d7ab2117bf97bad884917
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
java -version 2>&1 | grep -F '17.0.21+2' >/dev/null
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
    ./gradlew --init-script "$compose" --init-script "$here/compare-candidate-manifest.gradle" \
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
