#!/usr/bin/env bash
# Admission-first temporary focused qualification, not full security certification.
set -euo pipefail
umask 077
unset PYTHONOPTIMIZE
source=0d6eb3a5825597feaa9ac4e3fb565efa79494144
tree=79d7f38b943274b022ab0f8a3d1a72eff42cd2e4
branch=refs/heads/diagnostic/novaos107-v22-jdk-patched-manifest-once
workflow=.github/workflows/novaos107-v22-manifest-only.yml
helper=.github/scripts/novaos107_v22_manifest_only.sh
consumer=scripts/qualification_producer_receipt.py
transport=scripts/qualification_input_bundle.py
pin=scripts/qualification-producer-pin.json
manifest_export=docs/novaos107/protected-lane-draft/manifest-evidence.py
producer_source=cc1560b8ff46787f8f60632f7d9f688c79d1099b
root=$(realpath -e "${RUNNER_TEMP:?}")
[[ "$root" == "$RUNNER_TEMP" && "$root" != / && "$root" == /* ]]
evidence="$root/nova107-manifest-only-evidence"
bundle="$root/nova107-manifest-only-inputs"
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == manifest && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git show -s --format=%P HEAD)" == "$source" ]]
  [[ "$(git rev-parse "$source^{tree}")" == "$tree" ]]
  [[ -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
  [[ -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
  python3 -B - "$source" "$branch" "$workflow" "$helper" "$consumer" "$transport" "$manifest_export" "$pin" <<'PYGUARD'
import hashlib,json,os,subprocess,sys
from pathlib import Path
source,branch,*paths=sys.argv[1:]
event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes())
def need(v,m):
    if not v: raise ValueError(m)
need(event["before"]==source and event["ref"]==branch and event["after"]==os.environ["GITHUB_SHA"],"Wrong event identity")
need(all(event[k] is False for k in ("created","deleted","forced")),"Not a normal one-shot push")
need(str(event["repository"]["id"])=="1374324372" and str(event["sender"]["id"])=="16270479","Wrong repository or owner")
raw=subprocess.check_output(["git","diff","--name-only","--no-renames","-z",source,"HEAD"])
need(raw.endswith(b"\0") and sorted(raw[:-1].decode().split("\0"))==sorted(paths),"Unexpected wrapper delta")
p=Path(paths[-1])
need(json.loads(p.read_bytes()).get("status")=="INDEPENDENTLY_REVIEWED_EXACT_PRODUCER","Producer receipt remains unbound")
for name in ("PRIVATE_GALLERY_STORE_FILE","PRIVATE_GALLERY_STORE_PASSWORD","PRIVATE_GALLERY_KEY_ALIAS","PRIVATE_GALLERY_KEY_PASSWORD","novaPhotoModelApprovedAssets","novaPhotoOwnedRuntimeAar","novaPhotoModelDiagnostic","novaPhotoModelDiagnosticAssets"):
    need(name not in os.environ and "ORG_GRADLE_PROJECT_"+name not in os.environ,"External signing/model configuration prohibited")
for props in (Path.home()/".gradle/gradle.properties",Path("gradle.properties")):
    if props.is_file():
        need(not any(line.strip().split("=",1)[0].strip() in ("PRIVATE_GALLERY_STORE_FILE","PRIVATE_GALLERY_STORE_PASSWORD","PRIVATE_GALLERY_KEY_ALIAS","PRIVATE_GALLERY_KEY_PASSWORD") for line in props.read_text().splitlines()),"Signing property prohibited")
PYGUARD
  [[ "$(git hash-object "$consumer")" == 60520492b9e5bde1b34ac40a09e61fbd9077c644 ]]
  [[ "$(git hash-object "$transport")" == 072b3e3d3d9207a8be8f3df943dd6fcd9f6425a2 ]]
  [[ "$(git hash-object "$pin")" == 0222b42219ce78e48473048dc7742fef9f6cd947 ]]
  [[ "$(git hash-object docs/novaos107/photo-model-release-admission.json)" == c965943d2a5e46272079469dbc28c6a0a7557946 ]]
  [[ "$(git hash-object docs/novaos107/owned-runtime-production-pins.json)" == 54cb6417971eb46305e040e6945818623c58499a ]]
  python3 -B scripts/verify_novaos107_owned_runtime.py gate >/dev/null
  printf '%s  %s\n' 86b4c7c60d1f0cdbe25285f7f8b225d20fe296f7c52fc3180e125465d8b00d94 docs/novaos107/photo-model-release-admission.json | sha256sum -c --status
}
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

guard
gradle_args=(--init-script "$root/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --console=plain -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace)
model_args=("${gradle_args[@]}" "-PnovaPhotoOwnedRuntimeAar=$bundle/onnxruntime.aar" "-PnovaPhotoModelApprovedAssets=$bundle/assets")
case "${1:?}" in
 guard)
   [[ ! -e "$evidence" && ! -L "$evidence" && ! -e "$bundle" && ! -L "$bundle" ]]
   mkdir -m 700 "$evidence"
   printf 'scope=EXACT_MANIFEST_AND_UNSIGNED_RESTRICTED_LINT_ONLY_NO_ANDROID_JVM_RUNTIME_CLAIM\nrun=%s\nattempt=%s\nwrapper=%s\nsource=%s\nsource_tree=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$tree" >"$evidence/provenance.txt"
   sha256sum "$workflow" "$helper" "$consumer" "$transport" "$manifest_export" "$pin" docs/novaos107/photo-model-release-admission.json docs/novaos107/owned-runtime-production-pins.json >> "$evidence/provenance.txt"
   ;;
 toolchain)
   bash scripts/prime_gradle95_ci.sh
   bash .github/scripts/prepare_build100_api37_sdk.sh
   PYTHONPATH=scripts python3 -B -c 'from novaos_security_shard_runtime import prepare_compose; prepare_compose()'
   bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$root/novaos100-compose-seed.gradle"
   python3 scripts/verify_android17_sdk.py "$ANDROID_HOME" "$evidence/android17-sdk.json"
   ;;
 inputs)
   PYTHONPATH=scripts python3 -B "$consumer" "$bundle" "$evidence" "$pin"
   python3 -B - "$evidence/producer-reuse.json" "$producer_source" <<'PYORIGIN'
import json,sys
from pathlib import Path
r=json.loads(Path(sys.argv[1]).read_bytes())
if r.get("source")!=sys.argv[2] or r.get("scope")!="REUSED_EXACT_ADMITTED_INPUTS_ONLY":
    raise ValueError("Producer origin is not the exact admitted V17 source")
PYORIGIN
   ;;
 preflight)
   unset GH_TOKEN GITHUB_TOKEN
   export PYTHONDONTWRITEBYTECODE=1
   git fetch --no-tags origin refs/heads/review/novaos107-v22-jdk-patched-unsigned-candidate
   [[ "$(git rev-parse FETCH_HEAD)" == 64d876fe2ba1383b654b17f737861d1cb87af150 ]]
   git fetch --no-tags origin refs/heads/review/novaos107-v22-jdk-patched-unsigned-qualification
   [[ "$(git rev-parse FETCH_HEAD)" == 2cd2bbfe8bf3a28540c45bceb79039cd81aed811 ]]
   checkout=$(git rev-parse --show-toplevel)
   work=$(mktemp -d "$root/nova107-manifest-wrapper.XXXXXXXX"); rmdir "$work"
   proof=$(mktemp -d "$root/nova107-manifest-proof.XXXXXXXX"); chmod 700 "$proof"
   trap 'git -C "$checkout" worktree remove --force "$work"; rm -rf -- "$proof"' EXIT
   git worktree add --detach "$work" 2cd2bbfe8bf3a28540c45bceb79039cd81aed811
   cd "$work"
   # Independently mirror all silent outer guards, retaining the original exact scripts.
   fail() { printf 'Manifest preflight guard failed: %s\n' "$1" >&2; exit 1; }
   [[ $(git rev-parse HEAD) == 2cd2bbfe8bf3a28540c45bceb79039cd81aed811 ]] || fail qualification-head
   [[ $(git rev-parse 'HEAD^{tree}') == 92a67e053ba134f490647d4177d4cafa54036043 ]] || fail qualification-tree
   [[ $(git show -s --format=%P HEAD) == "$source" ]] || fail qualification-parent
   [[ -z $(git status --porcelain --untracked-files=all) ]] || fail qualification-clean-checkout
   [[ $(git rev-parse '64d876fe2ba1383b654b17f737861d1cb87af150^{tree}') == 424e0d6bf1967beb33f5795b84c033189f6aea66 ]] || fail candidate-tree
   [[ $(git show -s --format=%P 64d876fe2ba1383b654b17f737861d1cb87af150) == "$source" ]] || fail candidate-parent
   for key in PRIVATE_GALLERY_STORE_FILE PRIVATE_GALLERY_STORE_PASSWORD PRIVATE_GALLERY_KEY_ALIAS PRIVATE_GALLERY_KEY_PASSWORD; do
       [[ ! -v "$key" && ! -v "ORG_GRADLE_PROJECT_$key" ]] || fail signing-option-present
   done
   for key in GRADLE_OPTS JAVA_OPTS JDK_JAVA_OPTIONS JAVA_TOOL_OPTIONS _JAVA_OPTIONS; do
       [[ ! -v "$key" ]] || fail ambient-build-option-present
   done
   [[ -d "$bundle/assets" && -f "$bundle/onnxruntime.aar" && -f "$root/novaos100-compose-seed.gradle" ]] || fail admitted-local-input-paths
   [[ ! -L "$root/novaos100-compose-seed.gradle" && $(sha256sum "$root/novaos100-compose-seed.gradle" | cut -d' ' -f1) == 1d59be3424830fb9e2488326fade09f0adedc9985309ffee24293b1b79df030e ]] || fail compose-init-digest
   require_exact_java17 || fail exact-java-runtime
   [[ "$(realpath -e "$root")" == "$root" && "$(realpath -e "$proof")" == "$root/"* && -d "$proof" && ! -L "$proof" && -z $(ls -A "$proof") ]] || fail empty-private-proof
   printf 'All named outer preflight guards passed.\n'
   # No command text or environment values printed; diagnostics expose only failing file/line.
   diagnostic=$(mktemp "$root/nova107-guard-diagnostic.XXXXXXXX")
   chmod 600 "$diagnostic"
   trap 'git -C "$checkout" worktree remove --force "$work"; rm -rf -- "$proof"; rm -f -- "$diagnostic"' EXIT
   cat >"$diagnostic" <<'DIAG'
set -E
trap 'status=$?; printf "Exact manifest script error: %s:%s status=%s\n" "${BASH_SOURCE[0]##*/}" "$LINENO" "$status" >&2' ERR
DIAG
   BASH_ENV="$diagnostic" NOVAOS_MANIFEST_EVIDENCE_APPROVED=0d6eb3a5825597feaa9ac4e3fb565efa79494144 bash docs/novaos107/protected-lane-draft/run-unsigned-qualification.sh preflight "$bundle/assets" "$bundle/onnxruntime.aar" "$root/novaos100-compose-seed.gradle" "$proof"
   python3 -B "$checkout/$manifest_export" "$proof" "$evidence"
   ;;
 restricted)
   # The exact release task gate requires permanent credentials. Never invoke
   # those tasks, never use a fake release signer, never claim release validation.
   unset GH_TOKEN GITHUB_TOKEN
   require_exact_java17
   model_args+=("-Dorg.gradle.java.home=$JAVA_HOME")
   ./gradlew :app:assembleRehearsalEdition "${model_args[@]}"
   mapfile -t apks < <(find app/build/outputs/apk/rehearsalEdition -type f -name '*.apk' | sort)
   [[ "${#apks[@]}" == 1 && ! -L "${apks[0]}" ]]
   python3 -B scripts/photointelligence/verify_packaged_models.py "${apks[0]}" "$bundle/onnxruntime.aar" >"$evidence/rehearsal-package.json"
   apksigner=$(find "$ANDROID_HOME/build-tools" -name apksigner -type f | sort -V | tail -1)
   if "$apksigner" verify "${apks[0]}" >"$evidence/rehearsal-unsigned.txt" 2>&1; then exit 1; fi
   grep -Ei 'DOES NOT VERIFY|missing.*META-INF|no signatures' "$evidence/rehearsal-unsigned.txt"
   python3 -B - "${apks[0]}" <<'PYUNSIGNED' >>"$evidence/rehearsal-unsigned.txt"
import struct,sys,zipfile
from pathlib import Path
p=Path(sys.argv[1])
with zipfile.ZipFile(p) as z:
    if any(n.upper().startswith("META-INF/") and (n.upper().endswith((".RSA",".DSA",".EC",".SF")) or n.upper().rsplit("/",1)[-1].startswith("SIG-")) for n in z.namelist()): raise ValueError("V1 signature material")
with p.open("rb") as f:
    f.seek(max(0,p.stat().st_size-65557))
    tail=f.read()
    e=tail.rfind(b"PK\x05\x06")
    if e<0 or e+22>len(tail): raise ValueError("Missing EOCD")
    comment_len=struct.unpack_from("<H",tail,e+20)[0]
    if e+22+comment_len!=len(tail): raise ValueError("Invalid EOCD")
    off=struct.unpack_from("<I",tail,e+16)[0]
    if off<16 or off>=p.stat().st_size or off==0xffffffff: raise ValueError("Unsupported central directory")
    f.seek(off-16)
    if f.read(16)==b"APK Sig Block 42": raise ValueError("APK signing block present")
print("No V1 signature material or APK signing block")
PYUNSIGNED
   analyzer=$(find "$ANDROID_HOME/cmdline-tools" -name apkanalyzer -type f | sort -V | tail -1)
   [[ -x "$analyzer" ]]
   "$analyzer" manifest print "${apks[0]}" >"$evidence/rehearsal-effective-manifest.xml"
   python3 -B scripts/verify_novaos107_test_edition.py "$evidence/rehearsal-effective-manifest.xml" >"$evidence/rehearsal-manifest-check.txt"
   python3 -B - "$evidence/rehearsal-effective-manifest.xml" <<'PYMANIFEST'
import sys
from xml.etree import ElementTree as E
a="{http://schemas.android.com/apk/res/android}"
root=E.parse(sys.argv[1]).getroot()
app=root.find("application")
if app is None: raise ValueError("No APK application")
exports={}
names=set()
for c in app:
    if c.tag not in ("activity","activity-alias","receiver","service","provider"): continue
    name=c.get(a+"name")
    if not name or name in names: raise ValueError("Duplicate/unnamed component")
    names.add(name)
    exp=c.get(a+"exported")
    if exp not in ("true","false"): raise ValueError("Implicit component export")
    if exp=="true": exports[name]=c
launcher="uk.co.traynor.privategallery.TestEditionLauncherActivity"
profile="androidx.profileinstaller.ProfileInstallReceiver"
if set(exports)!={launcher,profile}: raise ValueError("Unexpected effective exported component "+repr(set(exports)))
if exports[profile].tag!="receiver" or exports[profile].get(a+"permission")!="android.permission.DUMP": raise ValueError("Profile receiver changed")
if exports[launcher].tag!="activity": raise ValueError("Launcher changed")
def filters(c):
    return sorted(tuple(sorted((x.tag,x.get(a+"name")) for x in f)) for f in c.findall("intent-filter"))
if filters(exports[launcher])!=[(("action","android.intent.action.MAIN"),("category","android.intent.category.LAUNCHER"))]: raise ValueError("Launcher filter mismatch")
if filters(exports[profile])!=sorted((("action","androidx.profileinstaller.action."+x),) for x in ("INSTALL_PROFILE","SKIP_FILE","SAVE_PROFILE","BENCHMARK_OPERATION")): raise ValueError("Profile receiver filter mismatch")
if exports[profile].get(a+"directBootAware")!="false" or exports[profile].get(a+"enabled")!="true": raise ValueError("Profile receiver flags changed")
print("Exact effective component export inventory verified")
PYMANIFEST
   # Both app variants are real local builds; allow only the existing explicitly
   # reviewed restricted lint policy, never expand its allowlist.
   lint_status=0
   ./gradlew :app:assembleRehearsalEdition :app:lintRehearsalEdition "${model_args[@]}" >"$root/nova107-preview-restricted-lint.txt" 2>&1 || lint_status=$?
   python3 -B scripts/verify_novaos107_test_edition.py --lint app/build/reports/lint-results-rehearsalEdition.xml "$root/nova107-preview-restricted-lint.txt" "$lint_status" >"$evidence/rehearsal-lint-check.txt"
   printf 'debug_lint=NOT_RUN_SCOPE_RESTRICTED_ONLY\nrehearsal_lint=PASS_EXISTING_STRICT_POLICY\nactual_release_lint=NOT_RUN_EXISTING_CREDENTIAL_GATE\n' >"$evidence/lint-scope.txt"
   ;;
 *) exit 2 ;;
esac
