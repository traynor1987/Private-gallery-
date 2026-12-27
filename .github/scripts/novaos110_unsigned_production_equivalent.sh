#!/usr/bin/env bash
# Admission-first temporary focused qualification, not full security certification.
set -euo pipefail
umask 077
unset PYTHONOPTIMIZE
source=04385702c9220b6ef333ff341003dd70897acc33
tree=6d7f199c670d16bf646902ec879ff286cb58e1c3
branch=refs/heads/diagnostic/novaos110-protected-rehearsal-app-v4
workflow=.github/workflows/novaos110-unsigned-production-equivalent.yml
helper=.github/scripts/novaos110_unsigned_production_equivalent.sh
consumer=scripts/qualification_producer_receipt.py
transport=scripts/qualification_input_bundle.py
pin=scripts/qualification-producer-pin.json
manifest_export=docs/novaos107/protected-lane-draft/manifest-evidence.py
review=docs/novaos107/protected-lane-draft/expected-decoded-manifest.xml
review108=docs/novaos108/protected-admission-draft/expected-decoded-manifest-108.xml
review109=docs/novaos109/qualification/expected-decoded-manifest-109.xml
review110=docs/novaos110/qualification/expected-decoded-manifest-110.xml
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
  python3 -B - "$source" "$branch" "docs/novaos107/protected-lane-draft/manifest-evidence.py" "docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/manifest-input-receipt.json" "docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/candidate-merge-receipt.json" "docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/candidate-merged-manifest.xml" "scripts/qualification_producer_receipt.py" "scripts/qualification_input_bundle.py" "scripts/qualification-producer-pin.json" "docs/novaos107/protected-lane-draft/expected-decoded-manifest.xml" "docs/novaos107/protected-lane-draft/v23-package-review-pin.json" "docs/novaos107/protected-lane-draft/authenticate-v23-package-review.py" "docs/novaos107/protected-lane-draft/resource-link-mapping.json" "docs/novaos108/protected-admission-draft/expected-decoded-manifest-108.xml" "docs/novaos109/qualification/expected-decoded-manifest-109.xml" "docs/novaos110/qualification/expected-decoded-manifest-110.xml" ".github/scripts/novaos110_unsigned_production_equivalent.sh" ".github/workflows/novaos110-unsigned-production-equivalent.yml" <<'PYGUARD'
import hashlib,json,os,subprocess,sys
from pathlib import Path
source,branch,*paths=sys.argv[1:]
event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes())
def need(v,m):
    if not v: raise ValueError(m)
need(event["ref"]==branch and event["after"]==os.environ["GITHUB_SHA"],"Wrong event identity")
need((event["created"] is True and event["before"]=="0"*40) or (event["created"] is False and event["before"]==source),"Wrong initial owner push")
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
   printf 'scope=EXACT_BUILD110_UNSIGNED_PRODUCTION_EQUIVALENT_CANDIDATE_NO_SIGNING_OR_PUBLICATION\nrun=%s\nattempt=%s\nwrapper=%s\nsource=%s\nsource_tree=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$tree" >"$evidence/provenance.txt"
   sha256sum "$workflow" "$helper" "$consumer" "$transport" "$manifest_export" "$review" "$review_record" "$resource_init" "$resource_extract" "$review108" "$review109" "$review110" "$pin" >> "$evidence/provenance.txt"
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
   # Re-authenticate prior independent witness; check exact 108, 109 and 110 version-only transforms.
   python3 -B - "$review" "$review108" "$review109" "$review110" "$source" "$evidence/version-only-manifest-receipt.json" <<'PYTRANS'
import hashlib,json,subprocess,sys
from pathlib import Path
old,witness,expected109,expected110,source,receipt=sys.argv[1:]
priorproduct="e2033c381704b33d1c08d35113c12cc265153087"
baseline="aed34ee7e3f69e29cf5372e7761b76591979e696"
def need(ok,why):
    if not ok: raise ValueError(why)
def git(*args): return subprocess.check_output(["git",*args])
def sha(raw): return hashlib.sha256(raw).hexdigest()
need(git("rev-parse",baseline+"^{tree}").decode().strip()=="96ca2e0f25061e0c64db6eb1883190ae0e6073be","Prior exact source tree mismatch")
changed=git("diff","--name-only","--no-renames","-z",baseline,priorproduct,"--","**/AndroidManifest.xml","**/res/**","**/*.gradle*","gradle/**","gradle.properties").rstrip(b"\0").split(b"\0")
roadmap="app/src/main/res/raw/discover_roadmap.json"
need(changed==[b"app/build.gradle.kts",roadmap.encode()],"Unexpected manifest, resource or build configuration delta")
old_roadmap=git("show",baseline+":"+roadmap)
new_roadmap=git("show",priorproduct+":"+roadmap)
need(git("rev-parse",baseline+":"+roadmap).decode().strip()=="17546535cd469da4c8f9576b1bd3e8cc268a76f7" and git("rev-parse",priorproduct+":"+roadmap).decode().strip()=="cdc81f38d956ccf0e0d88fe38820f2a54c5c11bc","Unexpected roadmap blobs")
need(old_roadmap.count(b'"sourceBuild": 108')==1 and old_roadmap.count(b'"targetBuild": 109')==1,"Ambiguous roadmap metadata")
need(old_roadmap.replace(b'"sourceBuild": 108',b'"sourceBuild": 109').replace(b'"targetBuild": 109',b'"targetBuild": 110')==new_roadmap,"Non-version roadmap delta")
probe=subprocess.run(["git","grep","-n","-F","discover_roadmap",source,"--","**/AndroidManifest.xml","**/res/**/*.xml"],capture_output=True)
need(probe.returncode==1 and probe.stdout==b"" and probe.stderr==b"","Roadmap manifest/XML reference or ambiguous scan")
g=git("show",baseline+":app/build.gradle.kts")
g109=git("show",priorproduct+":app/build.gradle.kts")
need(g.count(b"val novaosVersionCode = 108")==1 and g.count(b'val novaosVersionName = "2.6.5"')==1,"Ambiguous baseline Gradle version")
need(g.replace(b"val novaosVersionCode = 108",b"val novaosVersionCode = 109").replace(b'val novaosVersionName = "2.6.5"',b'val novaosVersionName = "2.6.6"')==g109,"Non-version Gradle delta")
raw=Path(old).read_bytes()
prior=Path(witness).read_bytes()
need(sha(raw)=="a34ce929e497b6ae9702aec83aea829d6682b9b0d5f2e0038fbeb63536faec86","Wrong authenticated baseline manifest")
need(raw.count(b'android:versionCode="107"')==1 and raw.count(b'android:versionName="2.6.0"')==1,"Ambiguous original metadata")
need(raw.replace(b'android:versionCode="107"',b'android:versionCode="108"').replace(b'android:versionName="2.6.0"',b'android:versionName="2.6.5"')==prior and sha(prior)=="4e1f81b186006985ef355835877ca970957289d9d4530c8cf7009bfeaf5d3c57","Wrong 108 witness")
need(prior.count(b'android:versionCode="108"')==1 and prior.count(b'android:versionName="2.6.5"')==1,"Ambiguous 108 metadata")
new=prior.replace(b'android:versionCode="108"',b'android:versionCode="109"').replace(b'android:versionName="2.6.5"',b'android:versionName="2.6.6"')
need(new==Path(expected109).read_bytes() and sha(new)=="6f9d3c9158d3d7b6ecdecba177aa49bd5571834fadacdac9931dfc3f54003a07","Wrong 109 expected manifest")
need(git("rev-parse",priorproduct+"^{tree}").decode().strip()=="b92c9226be118fd1a5c0f87f43b4820934f7d712","Prior certified 109 tree mismatch")
delta110=git("diff","--name-only","--no-renames","-z",priorproduct,source,"--","**/AndroidManifest.xml","**/res/**","**/*.gradle*","gradle/**","gradle.properties")
need(delta110==b"app/build.gradle.kts\0"+roadmap.encode()+b"\0","Unexpected 109-to-110 manifest/resource/Gradle delta")
roadmap110=git("show",source+":"+roadmap)
need(git("rev-parse",source+":"+roadmap).decode().strip()=="eeb633e1ec45fa93bdeaf7d9c0940dc6fa596910","Wrong 110 roadmap blob")
need(new_roadmap.count(b'"sourceBuild": 109')==1 and new_roadmap.count(b'"targetBuild": 110')==1,"Ambiguous 109 roadmap metadata")
need(new_roadmap.replace(b'"sourceBuild": 109',b'"sourceBuild": 110').replace(b'"targetBuild": 110',b'"targetBuild": 111')==roadmap110,"Non-version 110 roadmap delta")
g110=git("show",source+":app/build.gradle.kts")
need(g109.count(b"val novaosVersionCode = 109")==1 and g109.count(b'val novaosVersionName = "2.6.6"')==1,"Ambiguous prior version")
need(g109.replace(b"val novaosVersionCode = 109",b"val novaosVersionCode = 110").replace(b'val novaosVersionName = "2.6.6"',b'val novaosVersionName = "2.6.7"')==g110,"Non-version 110 Gradle delta")
need(new.count(b'android:versionCode="109"')==1 and new.count(b'android:versionName="2.6.6"')==1,"Ambiguous 109 metadata")
new110=new.replace(b'android:versionCode="109"',b'android:versionCode="110"').replace(b'android:versionName="2.6.6"',b'android:versionName="2.6.7"')
need(new110==Path(expected110).read_bytes() and sha(new110)=="2e38578f07e94a365a9dcb97ddb4f828bf31b41c73bca16ed3d45a546997e7cc","Wrong 110 expected manifest")
with Path(receipt).open("x") as f: json.dump({"status":"authenticated-prior-independent-witness-version-only-transform","prior_source":priorproduct,"source":source,"prior_manifest_sha256":sha(new),"expected_manifest_sha256":sha(new110),"independent_exact_110_review_claimed":False,"modified_attributes":["android:versionCode","android:versionName"],"roadmap_prior_blob":"cdc81f38d956ccf0e0d88fe38820f2a54c5c11bc","roadmap_source_blob":"eeb633e1ec45fa93bdeaf7d9c0940dc6fa596910","roadmap_prior_sha256":sha(new_roadmap),"roadmap_source_sha256":sha(roadmap110),"roadmap_modified_keys":["sourceBuild","targetBuild"]},f,sort_keys=True)
PYTRANS
   PYTHONPATH=scripts python3 -B "$consumer" "$bundle" "$evidence" "$pin"
   ;;
 package)
   unset GH_TOKEN GITHUB_TOKEN
   require_exact_java17
   [[ -s "$evidence/version-only-manifest-receipt.json" ]]
   printf '%s  %s\n' a34ce929e497b6ae9702aec83aea829d6682b9b0d5f2e0038fbeb63536faec86 "$review" | sha256sum -c --status
   git fetch --no-tags origin refs/heads/review/novaos110-consent-unsigned-candidate
   [[ $(git rev-parse FETCH_HEAD) == 0c6bcfd7d018c3ec4454e184520f24ee61638ee4 && $(git rev-parse 'FETCH_HEAD^{tree}') == 7e84cec8af58ebb55e9c6ec55a879da0bfbf7084 && $(git show -s --format=%P FETCH_HEAD) == "$source" ]]
   [[ $(git rev-parse 'FETCH_HEAD:app/build.gradle.kts') == 6abb7d0590dacf5e973f48bd52ebbbece598ae0e && $(git rev-parse 'FETCH_HEAD:scripts/run_novaos107_unsigned_candidate.sh') == af88f8cd6459b833214143fe40486fbaf30a9ed9 && $(git rev-parse 'FETCH_HEAD:scripts/verify_novaos107_unsigned_candidate.py') == e553a94450c005e85fc441c448142d5a65c71e79 && $(git rev-parse 'FETCH_HEAD:scripts/tests/test_novaos107_unsigned_candidate.py') == e44dc487946573d35ea7f6a1ff6afac98653be14 ]]
   checkout=$(git rev-parse --show-toplevel)
   work=$(mktemp -d "$root/nova107-package-work.XXXXXXXX"); rmdir "$work"
   trap 'git -C "$checkout" worktree remove --force "$work"' EXIT
   git worktree add --detach "$work" 0c6bcfd7d018c3ec4454e184520f24ee61638ee4
   cd "$work"
   [[ -z $(git status --porcelain --untracked-files=all) ]]
   export NOVAOS_UNSIGNED_CANDIDATE_APPROVED=0c6bcfd7d018c3ec4454e184520f24ee61638ee4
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
   bash "$root/novaos107-rehearsal-package.sh" "$source" 0c6bcfd7d018c3ec4454e184520f24ee61638ee4 "$bundle/assets" "$bundle/onnxruntime.aar" "$checkout/$review110" 2e38578f07e94a365a9dcb97ddb4f828bf31b41c73bca16ed3d45a546997e7cc > "$root/nova107-package.stdout"
   python3 -B - "$root/nova107-package.stdout" "$evidence/unsigned-package-receipt.json" <<'PY'
import json,sys
from pathlib import Path
r=json.loads(Path(sys.argv[1]).read_text().splitlines()[-1])
assert r["status"]=="unsigned-candidate-verified-for-rehearsal" and r["product_commit"]=="04385702c9220b6ef333ff341003dd70897acc33" and r["derivative_commit"]=="0c6bcfd7d018c3ec4454e184520f24ee61638ee4" and r["apk_retained"] is True
assert r["identity"]["signed"] is False and r["identity"]["expected_manifest_sha256"]=="2e38578f07e94a365a9dcb97ddb4f828bf31b41c73bca16ed3d45a546997e7cc" and r["identity"]["merged_manifest_contract_sha256"]=="f8491b09023773a0641e7efee42e5847b47ff48deeec1069526be6c925ed3e02" and r["identity"]["source_manifest_declarations_checked"]==74
assert r["checks"]==["compile","lint","classpath-and-assets","merged-manifest","unsigned-zip","no-signer","backup-exclusions","pinned-model-and-runtime","Tor-native","OCR-two-64-bit-ABI","16KiB-alignment"]
import hashlib,os
p=Path(os.environ["RUNNER_TEMP"])/"nova107-rehearsal-app/app-unsigned.apk"
with p.open("rb") as stream: assert hashlib.file_digest(stream,"sha256").hexdigest()==r["identity"]["sha256"]
with Path(sys.argv[2]).open("x") as f: f.write(json.dumps(r,sort_keys=True)+"\n")
PY
   ;;
 *) exit 2 ;;
esac
