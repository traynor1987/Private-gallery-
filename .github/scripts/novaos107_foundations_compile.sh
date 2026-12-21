#!/usr/bin/env bash
# Review recipe only. No APK assembly, signing, model runtime or paid provider.
set -euo pipefail
unset PYTHONOPTIMIZE
source=385c637026c10726d0f95a52067e694e00ea49e8
tree=ad1a57ea2c2da97c44e9dbae98acb51faad6fee9
parent=56f6631dabb3e15b032d89dc00cb15e27c8e12c3
parent_tree=476d837ad08cce973487f070e31a72a4e754f349
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
branch=refs/heads/diagnostic/novaos107-v13-feature-journey-compile-once
workflow=.github/workflows/novaos107-foundations-compile.yml
helper=.github/scripts/novaos107_foundations_compile.sh
inventory=.github/scripts/novaos107_foundations_compile_inventory.json
evidence=foundations-compile-evidence
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git show -s --format=%P HEAD)" == "$source" ]]
  [[ "$(git rev-parse "$source^{tree}")" == "$tree" && "$(git show -s --format=%P "$source")" == "$parent" && "$(git rev-parse "$parent^{tree}")" == "$parent_tree" ]]
  git merge-base --is-ancestor "$baseline" "$source"
  [[ -z "$(git status --porcelain --untracked-files=no)" ]]
  python3 - "$source" "$tree" "$parent" "$parent_tree" "$branch" "$helper" "$workflow" "$inventory" <<'PYGUARD'
import json, os, subprocess, sys
from pathlib import Path
source, tree, parent, parent_tree, branch, helper, workflow, inventory = sys.argv[1:]
e = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes())
assert e["before"] == source and e["ref"] == branch and e["after"] == os.environ["GITHUB_SHA"]
assert e["created"] is False and e["deleted"] is False and e["forced"] is False
assert str(e["repository"]["id"]) == "1374324372" and str(e["sender"]["id"]) == "16270479"
def git(*args):
    return subprocess.check_output(["git",*args])
raw = git("diff","--name-only","--no-renames","-z",source,"HEAD")
assert raw.endswith(b"\0") and sorted(raw[:-1].decode().split("\0")) == sorted([helper,workflow,inventory])
inv = json.loads(Path(inventory).read_bytes())
assert (inv["schema"], inv["scope"],inv["source"],inv["tree"],inv["parent"],inv["parent_tree"]) == (1,"wave-e-three-track-compile-only",source,tree,parent,parent_tree)
def exact_delta(base,head):
    fields = git("diff","--raw","--no-abbrev","--no-renames","-z",base,head).split(b"\0")
    assert fields.pop() == b"" and len(fields) % 2 == 0
    entries = []
    for head,path in zip(fields[::2],fields[1::2],strict=True):
        oldmode,newmode,oldsha,newsha,status = head.decode().split()
        assert oldmode.startswith(":") and status in ("A","M")
        def blob(mode,sha):
            if mode == "000000":
                assert sha == "0"*40
                return None
            assert mode in ("100644","100755")
            return {"sha":sha,"mode":mode,"type":"blob"}
        entries.append({"path":path.decode(),"old":blob(oldmode[1:],oldsha),"new":blob(newmode,newsha)})
    return sorted(entries,key=lambda x:x["path"])
entries = exact_delta(parent,source)
assert entries == inv["delta"] and len(entries) == 33
v12_previous = "31d53a66942d0d8f12d5ee8947cfe0ea92b42a3e"
v12_previous_tree = "1da0a93f7d91451a07a258a81dbd1bd5d67e173d"
assert (inv["v12_previous"], inv["v12_previous_tree"]) == (v12_previous, v12_previous_tree)
assert git("show","-s","--format=%P",parent).decode().strip() == v12_previous
assert git("rev-parse",v12_previous+"^{tree}").decode().strip() == v12_previous_tree
assert exact_delta(v12_previous,parent) == inv["v12_delta"] and len(inv["v12_delta"]) == 41
parent = v12_previous
v11_previous = "e8c08924b8eff2ed9e096093d38fd1b24ae13719"
v11_previous_tree = "0eb6e721ba2a2c121922f61352191d8e67b4aed8"
assert (inv["v11_previous"], inv["v11_previous_tree"]) == (v11_previous, v11_previous_tree)
assert git("show","-s","--format=%P",parent).decode().strip() == v11_previous
assert git("rev-parse",v11_previous+"^{tree}").decode().strip() == v11_previous_tree
assert exact_delta(v11_previous,parent) == inv["v11_delta"] and len(inv["v11_delta"]) == 23
parent = v11_previous
predecessor = "a7af9afadd63e3de2a7ac8e5b1152199722e8b0f"
predecessor_tree = "739f6e151fe7c023c37fcb9e38aaac10bb820aef"
assert (inv["predecessor"], inv["predecessor_tree"]) == (predecessor, predecessor_tree)
assert git("show","-s","--format=%P",parent).decode().strip() == predecessor
assert git("rev-parse",predecessor+"^{tree}").decode().strip() == predecessor_tree
previous = exact_delta(predecessor,parent)
assert previous == inv["predecessor_delta"] and len(previous) == 92
earliest = "afee67b02b931e20f25c2037612ac1bfc2dc384f"
earliest_tree = "d97ed3557958ddcd717762fac1aeed7eac757f57"
assert (inv["earliest"], inv["earliest_tree"]) == (earliest, earliest_tree)
assert git("show","-s","--format=%P",predecessor).decode().strip() == earliest
assert git("rev-parse",earliest+"^{tree}").decode().strip() == earliest_tree
initial = exact_delta(earliest,predecessor)
assert initial == inv["earliest_delta"] and len(initial) == 79
retained = "3693d0b94a002b00ea74d37ad9fcff9451b72470"
retained_tree = "7e806808f208126cee0835c4b6ba39b9d7234338"
assert (inv["retained_ancestor"], inv["retained_ancestor_tree"]) == (retained, retained_tree)
assert git("show","-s","--format=%P",earliest).decode().strip() == retained
assert git("rev-parse",retained+"^{tree}").decode().strip() == retained_tree
assert exact_delta(retained,earliest) == inv["retained_ancestor_delta"] and len(inv["retained_ancestor_delta"]) == 49
approval = json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_bytes())
assert approval["status"] == "pending" and approval["approval"] is None
assert not Path("docs/novaos107/owned-runtime-production-pins.json").exists()
# Diagnostic and admitted model inputs and production signing cannot be injected.
for key in ("novaPhotoModelApprovedAssets","novaPhotoOwnedRuntimeAar","novaPhotoModelDiagnostic","novaPhotoModelDiagnosticAssets","PRIVATE_GALLERY_STORE_FILE","PRIVATE_GALLERY_STORE_PASSWORD","PRIVATE_GALLERY_KEY_ALIAS","PRIVATE_GALLERY_KEY_PASSWORD"):
    assert key not in os.environ and ("ORG_GRADLE_PROJECT_"+key) not in os.environ
PYGUARD
}
guard
mkdir -p "$evidence"
gradle_args=(--init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --console=plain -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace)
case "${1:?}" in
  guard)
    printf 'run=%s\nattempt=%s\nwrapper=%s\nsource=%s\nsource_tree=%s\nscope=DEVELOPMENT FEATURE JOURNEYS COMPILE AND HOST ONLY\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$tree" > "$evidence/provenance.txt"
    sha256sum "$helper" "$workflow" "$inventory" >> "$evidence/provenance.txt"
    ;;
  prepare)
    bash scripts/prime_gradle95_ci.sh
    bash .github/scripts/prepare_build100_api37_sdk.sh
    PYTHONPATH=scripts python3 -B -c 'from novaos_security_shard_runtime import prepare_compose; prepare_compose()'
    bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle"
    python3 scripts/verify_android17_sdk.py "$ANDROID_HOME" "$evidence/android17-sdk.json"
    ;;
  compile)
    # Compile ordinary debug + instrumentation sources; no emulator or APK assembly.
    ./gradlew :app:compileDebugKotlin :app:compileDebugJavaWithJavac :app:compileDebugAndroidTestKotlin :app:compileDebugAndroidTestJavaWithJavac "${gradle_args[@]}"
    printf 'Debug and Android instrumentation source compilation passed; Android tests NOT executed.\n' > "$evidence/android-compile.txt"
    ;;
  host)
    work=$(mktemp -d "$RUNNER_TEMP/novaos107-foundations-host.XXXXXX")
    trap 'rm -rf "$work"' EXIT
    javac --release 17 -d "$work" \
      app/src/main/java/uk/co/traynor/privategallery/core/camera/CaptureInputGate.java \
      app/src/main/java/uk/co/traynor/privategallery/core/camera/CameraRevocationCleanup.java \
      app/src/test/java/uk/co/traynor/privategallery/core/camera/CameraRevocationCleanupChecks.java \
      app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexRecordCipher.java \
      scripts/tests/PhotoIndexRecordCipherChecks.java \
      app/src/main/java/uk/co/traynor/privategallery/core/hidden/HiddenRecordStore.java \
      app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexDurableWitness.java \
      app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexStore.java \
      scripts/tests/PhotoIndexStoreTest.java \
      app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoIndexConsent.java \
      scripts/tests/PhotoIndexConsentChecks.java \
      app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoReviewPermissionScope.java \
      app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoReviewLifecyclePolicy.java \
      app/src/main/java/uk/co/traynor/privategallery/core/photointelligence/PhotoReviewPolicy.java \
      scripts/tests/PhotoReviewPermissionScopeChecks.java \
      app/src/test/java/uk/co/traynor/privategallery/core/photointelligence/PhotoReviewLifecyclePolicyTest.java
    java -cp "$work" uk.co.traynor.privategallery.core.camera.CameraRevocationCleanupChecks | tee "$evidence/camera-host.txt"
    grep -Fx '10 camera revocation cleanup checks passed' "$evidence/camera-host.txt"
    java -cp "$work" PhotoIndexRecordCipherChecks | tee "$evidence/index-host.txt"
    grep -Fx 'PASS 36 encrypted index foundation assertions' "$evidence/index-host.txt"
    java -cp "$work" uk.co.traynor.privategallery.core.photointelligence.PhotoIndexStoreTest | tee "$evidence/catalogue-host.txt"
    grep -Fx 'PhotoIndexStoreTest: 69 assertions passed' "$evidence/catalogue-host.txt"
    java -cp "$work" uk.co.traynor.privategallery.core.photointelligence.PhotoIndexConsentChecks | tee "$evidence/index-consent-host.txt"
    grep -Fx 'PhotoIndexConsentChecks: 37 assertions passed' "$evidence/index-consent-host.txt"
    java -cp "$work" uk.co.traynor.privategallery.core.photointelligence.PhotoReviewPermissionScopeChecks | tee "$evidence/review-permission-host.txt"
    grep -Fx 'PhotoReviewPermissionScopeChecks: 28 assertions passed' "$evidence/review-permission-host.txt"
    java -cp "$work" uk.co.traynor.privategallery.core.photointelligence.PhotoReviewLifecyclePolicyTest | tee "$evidence/review-lifecycle-host.txt"
    grep -Fx '36 assertions passed' "$evidence/review-lifecycle-host.txt"
    bash scripts/no_secret_scan.sh 2>&1 | tee "$evidence/no-secret-scan.txt"
    if python3 scripts/photointelligence/verify_packaged_models.py "$RUNNER_TEMP/no-such.apk" "$RUNNER_TEMP/no-such.aar" > "$evidence/pending-refusal.txt" 2>&1; then
        exit 1
    fi
    grep -F 'Photo model distribution admission is not approved' "$evidence/pending-refusal.txt"
    ;;
  jvm)
    mapfile -t classes < <(python3 - "$inventory" <<'PY'
import json,sys
print("\n".join(sorted(json.load(open(sys.argv[1]))["jvm"])))
PY
)
    filters=()
    for class in "${classes[@]}"; do filters+=(--tests "$class"); done
    [[ "${#classes[@]}" == 55 ]]
    ./gradlew :app:testDebugUnitTest "${filters[@]}" "${gradle_args[@]}"
    # Retain exact test case identity/result text only; no XML stdout payload or app data.
    PYTHONPATH=scripts python3 -B - "$inventory" <<'PYJVM'
import json,sys
from pathlib import Path
from verify_novaos99_full_evidence import xml_cases
wanted = json.load(open(sys.argv[1]))["jvm"]
expected = {f"{cls}#{name}" for cls,methods in wanted.items() for name in methods}
actual = xml_cases(Path("app/build/test-results/testDebugUnitTest"))
assert len(expected) == 216 and set(actual) == expected, (sorted(expected-set(actual)),sorted(set(actual)-expected))
Path("foundations-compile-evidence/jvm-inventory.txt").write_text("\n".join(sorted(actual))+"\n")
print("Exact passing development JVM identities:", len(actual))
PYJVM
    ;;
  *) exit 2 ;;
esac
