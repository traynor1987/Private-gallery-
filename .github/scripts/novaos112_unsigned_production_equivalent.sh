#!/usr/bin/env bash
# Admission-first temporary focused qualification, not full security certification.
set -euo pipefail
umask 077
unset PYTHONOPTIMIZE
source=6035995aec007c5409b880e6d288274bbe933dfc
tree=4f5339266b7a8fd6a5b1f39be138b304d2e827ee
branch=refs/heads/diagnostic/novaos112-unsigned-v3-retained
workflow=.github/workflows/novaos112-unsigned-production-equivalent.yml
helper=.github/scripts/novaos112_unsigned_production_equivalent.sh
consumer=scripts/qualification_producer_receipt.py
transport=scripts/qualification_input_bundle.py
pin=scripts/qualification-producer-pin.json
manifest_export=docs/novaos107/protected-lane-draft/manifest-evidence.py
review=docs/novaos107/protected-lane-draft/expected-decoded-manifest.xml
review108=docs/novaos108/protected-admission-draft/expected-decoded-manifest-108.xml
review109=docs/novaos109/qualification/expected-decoded-manifest-109.xml
review110=docs/novaos110/qualification/expected-decoded-manifest-110.xml
review111=docs/novaos111/qualification/expected-decoded-manifest-111.xml
review112=docs/novaos112/qualification/expected-decoded-manifest-112.xml
review_record=docs/novaos107/protected-lane-draft/v23-package-review-pin.json
resource_init=docs/novaos112/qualification/authenticate-prior-certified-witness.py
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
  python3 -B - "$source" "$branch" "docs/novaos107/protected-lane-draft/manifest-evidence.py" "docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/manifest-input-receipt.json" "docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/candidate-merge-receipt.json" "docs/novaos107/protected-lane-draft/v23-reviewed-manifest-evidence/candidate-merged-manifest.xml" "scripts/qualification_producer_receipt.py" "scripts/qualification_input_bundle.py" "scripts/qualification-producer-pin.json" "docs/novaos107/protected-lane-draft/expected-decoded-manifest.xml" "docs/novaos107/protected-lane-draft/v23-package-review-pin.json" "docs/novaos107/protected-lane-draft/authenticate-v23-package-review.py" "docs/novaos112/qualification/authenticate-prior-certified-witness.py" "docs/novaos107/protected-lane-draft/resource-link-mapping.json" "docs/novaos108/protected-admission-draft/expected-decoded-manifest-108.xml" "docs/novaos109/qualification/expected-decoded-manifest-109.xml" "docs/novaos110/qualification/expected-decoded-manifest-110.xml" "docs/novaos111/qualification/expected-decoded-manifest-111.xml" "docs/novaos112/qualification/expected-decoded-manifest-112.xml" "docs/novaos112/qualification/source-review-6035995e.json" "docs/novaos112/qualification/verify_source_boundary.py" ".github/scripts/novaos112_unsigned_production_equivalent.sh" ".github/workflows/novaos112-unsigned-production-equivalent.yml" ".github/scripts/novaos112_exact_retention_transform.py" <<'PYGUARD'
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
prior="954452c68b91962557e71e39e6cc9e675127f3db"
delta=subprocess.check_output(["git","diff","--name-only","--no-renames","-z",prior,"HEAD"])
need(delta==b".github/scripts/novaos112_exact_retention_transform.py\0.github/scripts/novaos112_unsigned_production_equivalent.sh\0.github/workflows/novaos112-unsigned-production-equivalent.yml\0","Unexpected delta from exact successful prior unsigned wrapper")
p=Path("scripts/qualification-producer-pin.json")
need(json.loads(p.read_bytes()).get("status")=="INDEPENDENTLY_REVIEWED_EXACT_PRODUCER","Producer receipt remains unbound")
for name in ("PRIVATE_GALLERY_STORE_FILE","PRIVATE_GALLERY_STORE_PASSWORD","PRIVATE_GALLERY_KEY_ALIAS","PRIVATE_GALLERY_KEY_PASSWORD","novaPhotoModelApprovedAssets","novaPhotoOwnedRuntimeAar","novaPhotoModelDiagnostic","novaPhotoModelDiagnosticAssets"):
    need(name not in os.environ and "ORG_GRADLE_PROJECT_"+name not in os.environ,"External signing/model configuration prohibited")
for props in (Path.home()/".gradle/gradle.properties",Path("gradle.properties")):
    if props.is_file():
        need(not any(line.strip().split("=",1)[0].strip() in ("PRIVATE_GALLERY_STORE_FILE","PRIVATE_GALLERY_STORE_PASSWORD","PRIVATE_GALLERY_KEY_ALIAS","PRIVATE_GALLERY_KEY_PASSWORD") for line in props.read_text().splitlines()),"Signing property prohibited")
PYGUARD
  [[ "$(git rev-parse '954452c68b91962557e71e39e6cc9e675127f3db^{tree}')" == f5f9bf7c82295658c72db6c67ef4bcb8337bdc07 ]]
  [[ "$(git hash-object .github/scripts/novaos112_exact_retention_transform.py)" == 12e62cfa398ccba91d4abc6e920c411ca8a4fc78 ]]
  [[ "$(git hash-object "$consumer")" == a5e05490fb3d11a5b23fee22f4140bad6081a19e ]]
  [[ "$(git hash-object "$transport")" == 072b3e3d3d9207a8be8f3df943dd6fcd9f6425a2 ]]
  [[ "$(git hash-object "$pin")" == c92a9751e018ff4d7a261a27463d63e3701e2bcc ]]
  [[ "$(git hash-object docs/novaos107/photo-model-release-admission.json)" == c965943d2a5e46272079469dbc28c6a0a7557946 ]]
  [[ "$(git hash-object docs/novaos107/owned-runtime-production-pins.json)" == 54cb6417971eb46305e040e6945818623c58499a ]]
  [[ "$(git hash-object docs/novaos112/qualification/source-review-6035995e.json)" == 8fd3f430ca019820eef5b1114e622c68443085f7 ]]
  [[ "$(git hash-object docs/novaos112/qualification/verify_source_boundary.py)" == 7ac11f2efb1acc6e6a2ed559447dec6ad19aa087 ]]
  python3 -B docs/novaos112/qualification/verify_source_boundary.py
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
   [[ ! -e "$evidence" && ! -L "$evidence" && ! -e "$bundle" && ! -L "$bundle" && ! -e "$root/nova112-retained-unsigned" && ! -L "$root/nova112-retained-unsigned" ]]
   mkdir -m 700 "$evidence"
   printf 'scope=EXACT_BUILD112_UNSIGNED_RETAINED_ACTIONS_ARTIFACT_ONLY_NO_SIGNING_RELEASE_OR_INSTALLATION\nrun=%s\nattempt=%s\nwrapper=%s\nsource=%s\nsource_tree=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$tree" >"$evidence/provenance.txt"
   sha256sum "$workflow" "$helper" .github/scripts/novaos112_exact_retention_transform.py "$consumer" "$transport" "$manifest_export" "$review" "$review_record" "$resource_init" "$resource_extract" "$review108" "$review109" "$review110" "$review111" "$review112" docs/novaos112/qualification/source-review-6035995e.json docs/novaos112/qualification/verify_source_boundary.py "$pin" >> "$evidence/provenance.txt"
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
   python3 -B - "$review" "$review108" "$review109" "$review110" "$review111" "$review112" "4b013c94dd9a36e9f020c875e4bbbed926a2c334" "$source" "$evidence/voice-manifest-receipt.json" <<'PYTRANS'
import hashlib,json,subprocess,sys
from pathlib import Path
old,witness,expected109,expected110,expected111,expected112,product,product112,receipt=sys.argv[1:]
source="04385702c9220b6ef333ff341003dd70897acc33"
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
need(git("rev-parse",source+"^{tree}").decode().strip()=="6d7f199c670d16bf646902ec879ff286cb58e1c3","Wrong prior product tree")
expected_paths={'app/build.gradle.kts': '038dceaa7eab54f7a71b8333bc175dd01375a9c2', 'app/src/main/AndroidManifest.xml': '2be5205fe72983f899ad0324428179bc7c98e58b', 'app/src/main/res/raw/discover_roadmap.json': '1045bc44bf68d330801fffedcd936ae6bc57307c'}
delta=git("diff","--name-only","--no-renames","-z",source,product,"--","**/AndroidManifest.xml","**/res/**","**/*.gradle*","gradle/**","gradle.properties")
need(delta==b"".join(p.encode()+bytes([0]) for p in sorted(expected_paths)),"Unexpected 111 inputs")
for path,pin in expected_paths.items():
    need(git("rev-parse",product+":"+path).decode().strip()==pin,"Unexpected 111 input bytes")
expected=new110.decode()
for old_text,new_text in [('android:versionCode="110"', 'android:versionCode="111"'), ('android:versionName="2.6.7"', 'android:versionName="2.6.8"'), ('android:name="android.permission.RECORD_AUDIO" />', 'android:name="android.permission.RECORD_AUDIO" />\n\n    <uses-permission\n        android:name="android.permission.HIDE_OVERLAY_WINDOWS" />'), ('        <service\n            android:name="uk.co.traynor.privategallery.core.companion.CompanionOutsideService"', '        <activity\n            android:label="Nova voice input"\n            android:name="uk.co.traynor.privategallery.core.companion.CompanionOutsideVoiceActivity"\n            android:exported="false"\n            android:taskAffinity="uk.co.traynor.privategallery.companionvoice"\n            android:excludeFromRecents="true" />\n\n        <service\n            android:name="uk.co.traynor.privategallery.core.companion.CompanionOutsideService"'), ('Explicit temporary floating Nova shortcut in selected media apps', 'Explicit temporary floating Nova Companion in selected supported apps')]:
    need(expected.count(old_text)==1,"Ambiguous 111 manifest delta")
    expected=expected.replace(old_text,new_text)
need(expected.encode()==Path(expected111).read_bytes() and sha(expected.encode())=="a428616cef05a84c6c08b606f58bc252042e20be3dade4cce0b061a9b19d6edb","Unexpected 111 manifest")
# Build 112 adds an optional permission already present in the effective prior release.
need(git("rev-parse",product+"^{tree}").decode().strip()=="98dac4bf01a4f76cd72c18fa08472427fe307af8","Wrong certified 111 source tree")
need(git("rev-parse",product112+"^{tree}").decode().strip()=="4f5339266b7a8fd6a5b1f39be138b304d2e827ee","Wrong exact 112 tree")
inputs112={"app/build.gradle.kts":"ea7542f978a4198533a7be20b0170436b2e0aabf","app/src/main/AndroidManifest.xml":"3686703addaaa4aedb9c29df31614aa6dc3ecf95","app/src/main/res/raw/discover_roadmap.json":"0912c29b10135c43dee6870b9fb6b7f03f150525"}
delta112=git("diff","--name-only","--no-renames","-z",product,product112,"--","**/AndroidManifest.xml","**/res/**","**/*.gradle*","gradle/**","gradle.properties")
need(delta112==b"".join(p.encode()+bytes([0]) for p in sorted(inputs112)),"Unexpected 112 manifest resource or Gradle inputs")
for path,pin in inputs112.items(): need(git("rev-parse",product112+":"+path).decode().strip()==pin,"Unexpected 112 input bytes")
g111=git("show",product+":app/build.gradle.kts")
g112=git("show",product112+":app/build.gradle.kts")
need(g111.count(b"val novaosVersionCode = 111")==1 and g111.count(b'val novaosVersionName = "2.6.8"')==1,"Ambiguous 111 version")
need(g111.replace(b"val novaosVersionCode = 111",b"val novaosVersionCode = 112").replace(b'val novaosVersionName = "2.6.8"',b'val novaosVersionName = "2.6.9"')==g112,"Non-version 112 Gradle delta")
r111=git("show",product+":"+roadmap)
r112=git("show",product112+":"+roadmap)
need(r111.count(b'"sourceBuild": 111')==1 and r111.count(b'"targetBuild": 112')==1 and r111.replace(b'"sourceBuild": 111',b'"sourceBuild": 112').replace(b'"targetBuild": 112',b'"targetBuild": 113')==r112,"Non-version roadmap delta")
m111=git("show",product+":app/src/main/AndroidManifest.xml")
m112=git("show",product112+":app/src/main/AndroidManifest.xml")
added=b'  <!-- Optional owner-granted Home clock SIM slot/signal readings. No phone number is read. -->\n  <uses-permission android:name="android.permission.READ_PHONE_STATE" />\n'
need(m112.count(added)==1 and m112.replace(added,b"",1)==m111,"Unexpected 112 main manifest delta")
release=git("show",product112+":app/src/release/AndroidManifest.xml")
need(release==git("show",product+":app/src/release/AndroidManifest.xml") and b'android.permission.READ_PHONE_STATE' in release and 'android:name="android.permission.READ_PHONE_STATE"' in expected,"Phone state absent from prior release contract")
need(expected.count('android:versionCode="111"')==1 and expected.count('android:versionName="2.6.8"')==1,"Ambiguous 111 expected versions")
e112=expected.replace('android:versionCode="111"','android:versionCode="112"').replace('android:versionName="2.6.8"','android:versionName="2.6.9"').encode()
need(e112==Path(expected112).read_bytes() and sha(e112)=="575ce2b6365d9490811d075cd94865c9504b902e3a948146095889ec455a7eff","Wrong 112 manifest expectation")
with Path(receipt).open("x") as f: json.dump(dict(status="prior-witness-plus-pinned-112-redundant-permission-and-version-delta",prior_source=product,source=product112,prior_manifest_sha256=sha(expected.encode()),expected_manifest_sha256=sha(e112),inputs=inputs112,independent_exact_112_review_claimed=False),f,sort_keys=True)
PYTRANS
   PYTHONPATH=scripts python3 -B "$consumer" "$bundle" "$evidence" "$pin"
   ;;
 package)
   unset GH_TOKEN GITHUB_TOKEN
   require_exact_java17
   [[ -s "$evidence/voice-manifest-receipt.json" ]]
   printf '%s  %s\n' a34ce929e497b6ae9702aec83aea829d6682b9b0d5f2e0038fbeb63536faec86 "$review" | sha256sum -c --status
   git fetch --no-tags origin refs/heads/review/novaos112-unsigned-v1-candidate
   [[ $(git rev-parse FETCH_HEAD) == 83df7588081270eef59d59833479049ccfd939bb && $(git rev-parse 'FETCH_HEAD^{tree}') == 9a7907bde4d5f82ced8b1e81b22c9d37b617493f && $(git show -s --format=%P FETCH_HEAD) == "$source" ]]
   [[ $(git rev-parse 'FETCH_HEAD:app/build.gradle.kts') == 1a9ac384e95e43b1e972aa4bf81b5991c709eb74 && $(git rev-parse 'FETCH_HEAD:scripts/run_novaos107_unsigned_candidate.sh') == af88f8cd6459b833214143fe40486fbaf30a9ed9 && $(git rev-parse 'FETCH_HEAD:scripts/verify_novaos107_unsigned_candidate.py') == c14c73bb315b860cd5263c003dfd1793de8f5099 && $(git rev-parse 'FETCH_HEAD:scripts/tests/test_novaos107_unsigned_candidate.py') == 4018a69a8ff2dc930583222c25800c0e6281b58c ]]
   checkout=$(git rev-parse --show-toplevel)
   work=$(mktemp -d "$root/nova107-package-work.XXXXXXXX"); rmdir "$work"
   trap 'git -C "$checkout" worktree remove --force "$work"' EXIT
   git worktree add --detach "$work" 83df7588081270eef59d59833479049ccfd939bb
   cd "$work"
   [[ -z $(git status --porcelain --untracked-files=all) ]]
   export NOVAOS_UNSIGNED_CANDIDATE_APPROVED=83df7588081270eef59d59833479049ccfd939bb
   retained="$root/nova112-retained-unsigned"
   [[ ! -e "$retained" && ! -L "$retained" ]]
   mkdir -m 700 "$retained"
   export NOVAOS112_UNSIGNED_OUTPUT="$retained/unsigned-112.apk"
   python3 -B "$checkout/.github/scripts/novaos112_exact_retention_transform.py" "$retained/runner.sh"
   bash -n "$retained/runner.sh"
   bash "$retained/runner.sh" "$source" 83df7588081270eef59d59833479049ccfd939bb "$bundle/assets" "$bundle/onnxruntime.aar" "$checkout/$review112" 575ce2b6365d9490811d075cd94865c9504b902e3a948146095889ec455a7eff > "$root/nova107-package.stdout"
   python3 -B - "$root/nova107-package.stdout" "$evidence/unsigned-package-receipt.json" <<'PY'
import json,sys
from pathlib import Path
r=json.loads(Path(sys.argv[1]).read_text().splitlines()[-1])
assert r["status"]=="unsigned-candidate-verified-retained-runner-local-only" and r["product_commit"]=="6035995aec007c5409b880e6d288274bbe933dfc" and r["derivative_commit"]=="83df7588081270eef59d59833479049ccfd939bb" and r["apk_retained"] is True
assert r["identity"]["sha256"]=="85a81e3e0f708f871a43e7d175115ea1785e87bfc1b681faa7a73389e4077cc1" and r["identity"]["bytes"]==224172320 and r["identity"]["signed"] is False and r["identity"]["expected_manifest_sha256"]=="575ce2b6365d9490811d075cd94865c9504b902e3a948146095889ec455a7eff" and r["identity"]["merged_manifest_contract_sha256"]=="46308f11dc63d01c32af26389513946c509e6febdef748538b901cfdf726b156" and r["identity"]["source_manifest_declarations_checked"]==77
assert r["checks"]==["compile","lint","classpath-and-assets","merged-manifest","unsigned-zip","no-signer","backup-exclusions","pinned-model-and-runtime","Tor-native","OCR-two-64-bit-ABI","16KiB-alignment"]
with Path(sys.argv[2]).open("x") as f: f.write(json.dumps(r,sort_keys=True)+"\n")
PY
   [[ -f "$NOVAOS112_UNSIGNED_OUTPUT" && ! -L "$NOVAOS112_UNSIGNED_OUTPUT" && $(wc -c < "$NOVAOS112_UNSIGNED_OUTPUT") == 224172320 ]]
   printf '%s  %s\n' 85a81e3e0f708f871a43e7d175115ea1785e87bfc1b681faa7a73389e4077cc1 "$NOVAOS112_UNSIGNED_OUTPUT" | sha256sum -c --status
   [[ $(stat -c '%a' "$NOVAOS112_UNSIGNED_OUTPUT") == 400 ]]
   rm -- "$retained/runner.sh"
   ;;
 *) exit 2 ;;
esac
