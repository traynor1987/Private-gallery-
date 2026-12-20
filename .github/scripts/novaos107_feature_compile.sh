#!/usr/bin/env bash
# Review recipe only. No APK assembly, signing, model runtime or paid provider.
set -euo pipefail
unset PYTHONOPTIMIZE
source=619f84369095a6abce5e1f0526d03fa974363d0e
tree=0daad809db87eed863bc4b81831c24e62bcc2bc2
parent=1aaaa73309bc4c3a074420d845c94bc04c8b136e
parent_tree=b8766f5ab702515f96f482b3022b1b13ac89ca1c
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
branch=refs/heads/diagnostic/novaos107-feature-compile-once
workflow=.github/workflows/novaos107-feature-compile.yml
helper=.github/scripts/novaos107_feature_compile.sh
inventory=.github/scripts/novaos107_feature_compile_inventory.json
evidence=feature-compile-evidence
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
assert (inv["schema"], inv["scope"],inv["source"],inv["tree"],inv["parent"],inv["parent_tree"]) == (1,"integrated-feature-compile-only",source,tree,parent,parent_tree)
fields = git("diff","--raw","--no-abbrev","--no-renames","-z",parent,source).split(b"\0")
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
assert sorted(entries,key=lambda x:x["path"]) == inv["delta"]
assert len(entries) == 24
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
    printf 'run=%s\nattempt=%s\nwrapper=%s\nsource=%s\nsource_tree=%s\nscope=DEVELOPMENT COMPILE ONLY\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$tree" > "$evidence/provenance.txt"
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
  restricted)
    # Exact owned AAR is unavailable while admission is pending. Main Java
    # references ai.onnxruntime, and rehearsal must never use the debug-only
    # publisher dependency. Check the real effective manifest only.
    ./gradlew :app:processRehearsalEditionManifestForPackage "${gradle_args[@]}"
    mapfile -t manifests < <(find app/build/intermediates/packaged_manifests/rehearsalEdition -name AndroidManifest.xml -type f)
    [[ "${#manifests[@]}" == 1 ]]
    python3 scripts/verify_novaos107_test_edition.py "${manifests[0]}" | tee "$evidence/test-edition-effective-manifest.txt"
    ;;
  jvm)
    (cd scripts && python3 -B -m unittest -v verify_novaos107_test_edition_test) 2>&1 | tee "$evidence/test-edition-host.txt"
    (cd scripts/photointelligence && python3 -B -m unittest -v stage_packaged_models_test verify_packaged_models_test) 2>&1 | tee "$evidence/model-admission-host.txt"
    bash scripts/no_secret_scan.sh 2>&1 | tee "$evidence/no-secret-scan.txt"
    python3 scripts/photointelligence/verify_packaged_models.py "$RUNNER_TEMP/no-such.apk" "$RUNNER_TEMP/no-such.aar" > "$evidence/pending-refusal.txt" 2>&1 && exit 1
    grep -F 'Photo model distribution admission is not approved' "$evidence/pending-refusal.txt"
    mapfile -t classes < <(python3 - "$inventory" <<'PY'
import json,sys
print("\n".join(sorted(json.load(open(sys.argv[1]))["jvm"])))
PY
)
    filters=()
    for class in "${classes[@]}"; do filters+=(--tests "$class"); done
    [[ "${#classes[@]}" == 6 ]]
    ./gradlew :app:testDebugUnitTest "${filters[@]}" "${gradle_args[@]}"
    # Retain exact test case identity/result text only; no XML stdout payload or app data.
    PYTHONPATH=scripts python3 -B - "$inventory" <<'PYJVM'
import json,sys
from pathlib import Path
from verify_novaos99_full_evidence import xml_cases
wanted = json.load(open(sys.argv[1]))["jvm"]
expected = {f"{cls}#{name}" for cls,methods in wanted.items() for name in methods}
actual = xml_cases(Path("app/build/test-results/testDebugUnitTest"))
assert len(expected) == 34 and set(actual) == expected, (sorted(expected-set(actual)),sorted(set(actual)-expected))
Path("feature-compile-evidence/jvm-inventory.txt").write_text("\n".join(sorted(actual))+"\n")
print("Exact passing development JVM identities:", len(actual))
PYJVM
    ;;
  *) exit 2 ;;
esac
