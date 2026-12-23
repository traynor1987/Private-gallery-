#!/usr/bin/env bash
# Admission-first temporary focused qualification, not full security certification.
set -euo pipefail
umask 077
unset PYTHONOPTIMIZE
source=d1833589e5601be50ca503d6ca79424d26bfd96c
tree=79eff505cc205ab8d2f2ea688327dd6e2a60c364
branch=refs/heads/diagnostic/novaos107-protected-rehearsal-inputs-once
workflow=.github/workflows/novaos107-v23-reviewed-unsigned-isolated-resolution.yml
helper=.github/scripts/novaos107_v23_reviewed_unsigned_isolated_resolution.sh
consumer=scripts/qualification_producer_receipt.py
transport=scripts/qualification_input_bundle.py
pin=scripts/qualification-producer-pin.json
manifest_export=docs/novaos107/protected-lane-draft/manifest-evidence.py
review=docs/novaos107/protected-lane-draft/expected-decoded-manifest.xml
review_record=docs/novaos107/protected-lane-draft/v23-package-review-pin.json
resource_init=docs/novaos107/protected-lane-draft/authenticate-v23-package-review.py
resource_extract=docs/novaos107/protected-lane-draft/resource-link-mapping.json
producer_source=cc1560b8ff46787f8f60632f7d9f688c79d1099b
root=$(realpath -e "${RUNNER_TEMP:?}")
[[ "$root" == "$RUNNER_TEMP" && "$root" != / && "$root" == /* ]]
evidence="$root/nova107-unsigned-package-evidence"
bundle="$root/nova107-unsigned-package-inputs"
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == manifest && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" && "${GITHUB_WORKFLOW_SHA:?}" == "${GITHUB_SHA:?}" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git show -s --format=%P HEAD)" == "$source" ]]
  [[ "$(git rev-parse "$source^{tree}")" == "$tree" ]]
  [[ -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
  [[ -z "$(git ls-files --others --ignored --exclude-standard -- app/src scripts)" ]]
  python3 -B - "$source" "$branch" "docs/novaos107/protected-lane-draft/manifest-evidence.py" "docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/manifest-input-receipt.json" "docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/candidate-merge-receipt.json" "docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/candidate-merged-manifest.xml" "scripts/qualification_producer_receipt.py" "scripts/qualification_input_bundle.py" "scripts/qualification-producer-pin.json" "docs/novaos107/protected-lane-draft/expected-decoded-manifest.xml" "docs/novaos107/protected-lane-draft/v23-package-review-pin.json" "docs/novaos107/protected-lane-draft/authenticate-v23-package-review.py" "docs/novaos107/protected-lane-draft/resource-link-mapping.json" ".github/scripts/novaos107_qualified_focused_preview.sh" ".github/workflows/novaos107-qualified-focused-preview.yml" ".github/scripts/novaos107_v23_reviewed_unsigned_isolated_resolution.sh" ".github/workflows/novaos107-v23-reviewed-unsigned-isolated-resolution.yml" "docs/novaos107/post-v14-corrective-focus-v4-evidence.json" <<'PYGUARD'
import hashlib,json,os,subprocess,sys
from pathlib import Path
source,branch,*paths=sys.argv[1:]
event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes())
def need(v,m):
    if not v: raise ValueError(m)
need(event["ref"]==branch and event["after"]==os.environ["GITHUB_SHA"],"Wrong event identity")
need(event["created"] is True and event["before"]=="0"*40,"Wrong initial owner push")
need(all(event[k] is False for k in ("deleted","forced")),"Not a normal one-shot push")
need(str(event["repository"]["id"])=="1374324372" and str(event["sender"]["id"])=="16270479","Wrong repository or owner")
raw=subprocess.check_output(["git","diff","--name-only","--no-renames","-z",source,"HEAD"])
need(raw.endswith(b"\0") and sorted(raw[:-1].decode().split("\0"))==sorted(paths),"Unexpected wrapper delta")
p=Path("scripts/qualification-producer-pin.json")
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
case "${1:?}" in
 guard)
   [[ ! -e "$evidence" && ! -L "$evidence" && ! -e "$bundle" && ! -L "$bundle" ]]
   mkdir -m 700 "$evidence"
   printf 'scope=EXACT_CORRECTED_UNSIGNED_CANDIDATE_NO_SIGNING_OR_PUBLICATION\nrun=%s\nattempt=%s\nwrapper=%s\nsource=%s\nsource_tree=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$tree" >"$evidence/provenance.txt"
   sha256sum "$workflow" "$helper" "$consumer" "$transport" "$manifest_export" "$review" "$review_record" "$resource_init" "$resource_extract" "$pin" >> "$evidence/provenance.txt"
   ;;
 toolchain)
   bash scripts/prime_gradle95_ci.sh
   bash .github/scripts/prepare_build100_api37_sdk.sh
   PYTHONPATH=scripts python3 -B -c 'from novaos_security_shard_runtime import prepare_compose; prepare_compose()'
   bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$root/novaos100-compose-seed.gradle"
   python3 scripts/verify_android17_sdk.py "$ANDROID_HOME" "$evidence/android17-sdk.json"
   ;;
 inputs)
   PYTHONPATH=scripts python3 -B "$resource_init" > "$evidence/unsigned-preflight-auth.json"
   PYTHONPATH=scripts python3 -B "$consumer" "$bundle" "$evidence" "$pin"
   ;;
 package)
   unset GH_TOKEN GITHUB_TOKEN
   require_exact_java17
   printf '%s  %s\n' a34ce929e497b6ae9702aec83aea829d6682b9b0d5f2e0038fbeb63536faec86 "$review" | sha256sum -c --status
   git fetch --no-tags origin refs/heads/review/novaos107-corrected-unsigned-sdk-badging
   [[ $(git rev-parse FETCH_HEAD) == 5be9e8bda9940ecf5cdbfbdae2ba3b84f37406c3 && $(git rev-parse 'FETCH_HEAD^{tree}') == fcd16061b126acc5a9ade9a240557bd1febf739f && $(git show -s --format=%P FETCH_HEAD) == "$source" ]]
   [[ $(git rev-parse 'FETCH_HEAD:app/build.gradle.kts') == d6d2821c633aa8106e8351d92d3c6ade4b65e139 && $(git rev-parse 'FETCH_HEAD:scripts/run_novaos107_unsigned_candidate.sh') == af88f8cd6459b833214143fe40486fbaf30a9ed9 ]]
   checkout=$(git rev-parse --show-toplevel)
   work=$(mktemp -d "$root/nova107-package-work.XXXXXXXX"); rmdir "$work"
   trap 'git -C "$checkout" worktree remove --force "$work"' EXIT
   git worktree add --detach "$work" 5be9e8bda9940ecf5cdbfbdae2ba3b84f37406c3
   cd "$work"
   [[ -z $(git status --porcelain --untracked-files=all) ]]
   export NOVAOS_UNSIGNED_CANDIDATE_APPROVED=5be9e8bda9940ecf5cdbfbdae2ba3b84f37406c3
   # Copy the reviewed runner script without changing its product derivative.
   # The only changed behavior is to retain the already-verified unsigned bytes
   # for the receipt-only protected rehearsal; no key or installation here.
   python3 -B - "$root/novaos107-rehearsal-package.sh" <<'PYRETAIN'
from pathlib import Path
import sys
script=Path("scripts/run_novaos107_unsigned_candidate.sh").read_text()
old='# EXIT trap removes the sole local generated candidate and all scratch.'
new='''# Retain only the exact unsigned APK after all checks.
[[ -d "$RUNNER_TEMP/nova107-rehearsal-app" && ! -e "$RUNNER_TEMP/nova107-rehearsal-app/app-unsigned.apk" ]]
install -m 0400 "$apk" "$RUNNER_TEMP/nova107-rehearsal-app/app-unsigned.apk"
'''
assert script.count(old)==1
script=script.replace(old,new)
assert script.count('"unsigned-candidate-verified-not-retained"')==1
assert script.count('"apk_retained": False')==1
script=script.replace('"unsigned-candidate-verified-not-retained"','"unsigned-candidate-verified-for-rehearsal"').replace('"apk_retained": False','"apk_retained": True')
Path(sys.argv[1]).write_text(script)
PYRETAIN
   mkdir -m 700 "$root/nova107-rehearsal-app"
   bash "$root/novaos107-rehearsal-package.sh" "$source" 5be9e8bda9940ecf5cdbfbdae2ba3b84f37406c3 "$bundle/assets" "$bundle/onnxruntime.aar" "$checkout/$review" a34ce929e497b6ae9702aec83aea829d6682b9b0d5f2e0038fbeb63536faec86 > "$root/nova107-package.stdout"
   python3 -B - "$root/nova107-package.stdout" "$evidence/unsigned-package-receipt.json" <<'PY'
import json,sys
from pathlib import Path
r=json.loads(Path(sys.argv[1]).read_text().splitlines()[-1])
assert r["status"]=="unsigned-candidate-verified-for-rehearsal" and r["product_commit"]=="d1833589e5601be50ca503d6ca79424d26bfd96c" and r["derivative_commit"]=="5be9e8bda9940ecf5cdbfbdae2ba3b84f37406c3" and r["apk_retained"] is True
assert r["identity"]["signed"] is False and r["identity"]["expected_manifest_sha256"]=="a34ce929e497b6ae9702aec83aea829d6682b9b0d5f2e0038fbeb63536faec86" and r["identity"]["merged_manifest_contract_sha256"]=="123e84ee9efbce3e4f154e16e299f65df34a6ceb15d0d817b261238553dcada5" and r["identity"]["source_manifest_declarations_checked"]==74
assert r["checks"]==["compile","lint","classpath-and-assets","merged-manifest","unsigned-zip","no-signer","backup-exclusions","pinned-model-and-runtime","Tor-native","OCR-two-64-bit-ABI","16KiB-alignment"]
import hashlib,os
p=Path(os.environ['RUNNER_TEMP'])/'nova107-rehearsal-app/app-unsigned.apk'
with p.open('rb') as stream: assert hashlib.file_digest(stream,'sha256').hexdigest()==r['identity']['sha256']
with Path(sys.argv[2]).open("x") as f: f.write(json.dumps(r,sort_keys=True)+"\n")
PY
   ;;
 *) exit 2 ;;
esac
