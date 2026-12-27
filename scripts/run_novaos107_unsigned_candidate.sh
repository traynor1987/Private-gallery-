#!/usr/bin/env bash
# Inactive runner-only entry. No workflow dispatch, upload, signing or installation.
set -euo pipefail
[[ $# == 6 ]] || { echo "Usage: $0 PRODUCT_SHA DERIVATIVE_SHA APPROVED_ASSETS OWNED_AAR REVIEWED_MERGED_MANIFEST MANIFEST_SHA256" >&2; exit 2; }
product=$1 derivative=$2 assets=$(realpath -e "$3") aar=$(realpath -e "$4") manifest=$(realpath -e "$5") manifest_sha=$6
[[ ${NOVAOS_UNSIGNED_CANDIDATE_APPROVED:-} == "$derivative" ]] || { echo 'Exact independently approved derivative required' >&2; exit 1; }
[[ $product =~ ^[0-9a-f]{40}$ && $derivative =~ ^[0-9a-f]{40}$ && $manifest_sha =~ ^[0-9a-f]{64}$ ]]
for key in PRIVATE_GALLERY_STORE_FILE PRIVATE_GALLERY_STORE_PASSWORD PRIVATE_GALLERY_KEY_ALIAS PRIVATE_GALLERY_KEY_PASSWORD; do
    [[ ! -v "$key" && ! -v "ORG_GRADLE_PROJECT_$key" ]] || { echo 'Signing material present; refusing candidate' >&2; exit 1; }
done
for key in GRADLE_OPTS JAVA_OPTS JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS _JAVA_OPTIONS; do
    [[ ! -v "$key" ]] || { echo 'Ambient Gradle/JVM options must be absent' >&2; exit 1; }
done
[[ $(git rev-parse HEAD) == "$derivative" && $(git show -s --format=%P "$derivative") == "$product" ]]
[[ -z $(git status --porcelain --untracked-files=all) ]]
expected=$(printf '%s\n' app/build.gradle.kts scripts/run_novaos107_unsigned_candidate.sh scripts/verify_novaos107_unsigned_candidate.py scripts/tests/test_novaos107_unsigned_candidate.py | sort)
[[ $(git diff --name-only "$product" "$derivative" | sort) == "$expected" ]]
[[ $(sha256sum "$manifest" | cut -d' ' -f1) == "$manifest_sha" ]]
# Require a fresh, protected runner's scratch and a complete local checkout.
: "${RUNNER_TEMP:?Protected runner scratch is required}"
tmp=$(mktemp -d "$RUNNER_TEMP/novaos107-unsigned.XXXXXXXX")
chmod 700 "$tmp"
stage=initial-scratch
cleanup() {
    local rc=$?
    if (( rc != 0 )); then
        printf 'Unsigned candidate failed: stage=%s exit=%s\n' "$stage" "$rc" >&2 || true
        case "$stage" in
            output-inventory|build-config-inventory)
                if [[ -d app/build ]]; then
                    find app/build/outputs app/build/generated -type f \( -name '*.apk' -o -name BuildConfig.java \) -print 2>/dev/null | head -n 40 >&2 || true
                fi ;;
            badging)
                if [[ -f "$tmp/badging" ]]; then
                    grep -E '^(package:|sdkVersion:|minSdkVersion:|targetSdkVersion:|application-label:|application-debuggable)' "$tmp/badging" | head -n 12 >&2 || true
                fi ;;
            alignment)
                if [[ -f "$tmp/alignment.log" ]]; then tail -n 24 "$tmp/alignment.log" >&2 || true; fi ;;
        esac
    fi
    rm -rf -- "$tmp"
    return "$rc"
}
trap cleanup EXIT
checkpoint() { stage=$1; printf 'Unsigned candidate checkpoint: %s\n' "$stage" >&2; }
trap 'exit 130' INT TERM
checkpoint isolated-clone
git clone --no-local --quiet --no-checkout "$(git rev-parse --show-toplevel)" "$tmp/source"
cd "$tmp/source"
git checkout --detach --quiet "$derivative"
[[ $(git rev-parse HEAD) == "$derivative" && -z $(git status --porcelain --untracked-files=all) ]]
export GRADLE_USER_HOME="$tmp/gradle"
mkdir -m 700 "$GRADLE_USER_HOME"
# Different BuildConfig.BUILD_TYPE is unavoidable. Fail closed if the exact product reads
# it or uses the variant identifier or reflective name-based semantics in product sources.
checkpoint variant-scan
status=0
git grep -nI -E 'BUILD_TYPE|getBuildType|unsignedProductionCandidate|BuildConfig[[:space:]]*::class|Class\.forName\([^)]*BuildConfig' -- app/src/main app/src/release app/src/nativeMessaging > "$tmp/variant-semantics" || status=$?
[[ $status == 1 ]] || { echo 'Variant-dependent product source or ambiguous source scan; review required' >&2; exit 1; }
[[ $(find app/src/release -type f | sort) == app/src/release/AndroidManifest.xml ]]
[[ ! -e app/src/unsignedProductionCandidate ]]
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
[[ -n $sdk && -x "$sdk/build-tools/36.0.0/apksigner" && -x "$sdk/build-tools/36.0.0/aapt2" && -x "$sdk/build-tools/36.0.0/zipalign" &&
   -x "$sdk/cmdline-tools/latest/bin/apkanalyzer" ]]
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

checkpoint pinned-java-and-compose
require_exact_java17
compose="$RUNNER_TEMP/novaos100-compose-seed.gradle"
[[ -f "$compose" && ! -L "$compose" && $(sha256sum "$compose" | cut -d' ' -f1) == 1d59be3424830fb9e2488326fade09f0adedc9985309ffee24293b1b79df030e ]]
PYTHONPATH=scripts python3 -B -c 'import os; from pathlib import Path; from novaos_security_shard_runtime import verify_compose_seed; verify_compose_seed(Path(os.environ["RUNNER_TEMP"]) / "novaos100-compose-seed")'
checkpoint isolated-plugin-resolution
bash scripts/prime_gradle95_ci.sh
# The outer workflow primes its own Gradle home, not this deliberately fresh one.
# Resolve only pinned build plugins inside this isolated home before the package task.
# Existing helper retries only the exact Maven Central 429 response.
bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$compose" -Dorg.gradle.java.home="$JAVA_HOME" --no-build-cache --no-configuration-cache -PnovaosUnsignedProductionCandidate=true -PnovaPhotoModelApprovedAssets="$assets" -PnovaPhotoOwnedRuntimeAar="$aar" >&2
checkpoint source-model-gate
python3 scripts/verify_local_ai_distribution.py > "$tmp/source-model-gate"
checkpoint compile-lint-assemble
set +e
./gradlew --init-script "$compose" -Dorg.gradle.java.home="$JAVA_HOME" --no-daemon --no-build-cache --no-configuration-cache --console=plain -Pkotlin.incremental=false -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 \
  -PnovaosUnsignedProductionCandidate=true -PnovaPhotoModelApprovedAssets="$assets" -PnovaPhotoOwnedRuntimeAar="$aar" \
  :app:verifyUnsignedProductionCandidateAdmission :app:lintUnsignedProductionCandidate :app:assembleUnsignedProductionCandidate \
  > "$tmp/compiler.log" 2>&1
status=$?
set -e
if [[ $status != 0 ]]; then
    echo 'Isolated candidate compile/lint failed; bounded compiler diagnostic follows; no APK retained' >&2
    tail -n 180 "$tmp/compiler.log" >&2
    exit "$status"
fi
checkpoint output-inventory
mapfile -t apks < <(find app/build/outputs -type f -name '*.apk' | sort)
[[ ${#apks[@]} == 1 && ${apks[0]} == app/build/outputs/apk/unsignedProductionCandidate/app-unsignedProductionCandidate-unsigned.apk ]]
apk=${apks[0]}
checkpoint build-config-inventory
mapfile -t configs < <(find app/build/generated -type f -name BuildConfig.java | sort)
[[ ${#configs[@]} == 1 && ${configs[0]} == *unsignedProductionCandidate* ]]
checkpoint badging
"$sdk/build-tools/36.0.0/aapt2" dump badging "$apk" > "$tmp/badging"
grep -Fx "application-label:'NovaOS'" "$tmp/badging" >/dev/null
# AAPT2 renamed sdkVersion to minSdkVersion (AOSP d228691c8c4e).
# API 37 remains required both here and in the exact decoded manifest contract.
grep -Fx "minSdkVersion:'37'" "$tmp/badging" >/dev/null
grep -Fx "targetSdkVersion:'37'" "$tmp/badging" >/dev/null
if grep -q "^application-debuggable" "$tmp/badging"; then echo "Debuggable candidate" >&2; exit 1; fi
checkpoint unsigned-identity
python3 scripts/verify_novaos107_unsigned_candidate.py "$apk" "$sdk/cmdline-tools/latest/bin/apkanalyzer" \
  "$sdk/build-tools/36.0.0/apksigner" "$manifest" "$manifest_sha" "${configs[0]}" > "$tmp/identity.json"
checkpoint backup-exclusions
python3 scripts/verify_backup_exclusions.py --apk "$apk" --aapt2 "$sdk/build-tools/36.0.0/aapt2" > "$tmp/backup.log"
checkpoint pinned-model-and-runtime
python3 scripts/photointelligence/verify_packaged_models.py "$apk" "$aar" > "$tmp/models.json"
checkpoint tor-native
python3 scripts/verify_hidden_tor_distribution.py "$apk" "$tmp/tor.json" > "$tmp/tor.log"
checkpoint ocr-native
python3 scripts/verify_evidence179_distribution.py "$apk" arm64-v8a,x86_64 "$tmp/ocr.json" > "$tmp/ocr.log"
checkpoint alignment
"$sdk/build-tools/36.0.0/zipalign" -c -P 16 -v 4 "$apk" > "$tmp/alignment.log"
checkpoint final-receipt
python3 - "$product" "$derivative" "$tmp" "$apk" <<'PY'
import hashlib, json, pathlib, sys
product, derivative, scratch, apk = sys.argv[1:]
scratch = pathlib.Path(scratch)
identity = json.loads((scratch / "identity.json").read_text())
with pathlib.Path(apk).open("rb") as stream:
    assert hashlib.file_digest(stream, "sha256").hexdigest() == identity["sha256"]
model = json.loads((scratch / "models.json").read_text())
assert model["apk_sha256"] == identity["sha256"]
print(json.dumps({"status": "unsigned-candidate-verified-not-retained", "product_commit": product,
    "derivative_commit": derivative, "identity": identity, "runtime_aar_sha256": model["aar_sha256"],
    "checks": ["compile", "lint", "classpath-and-assets", "merged-manifest", "unsigned-zip",
               "no-signer", "backup-exclusions", "pinned-model-and-runtime", "Tor-native",
               "OCR-two-64-bit-ABI", "16KiB-alignment"], "apk_retained": False}, sort_keys=True))
PY
# EXIT trap removes the sole local generated candidate and all scratch.

