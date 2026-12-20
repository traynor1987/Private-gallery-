#!/usr/bin/env bash
# Review recipe only. No APK assembly, signing, model runtime or paid provider.
set -euo pipefail
unset PYTHONOPTIMIZE
source=5969120d851281e03c522ec1a456251678440cae
tree=7ee05ec714ea88599466faaf2dd525062a640e49
parent=619f84369095a6abce5e1f0526d03fa974363d0e
parent_tree=0daad809db87eed863bc4b81831c24e62bcc2bc2
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
branch=refs/heads/diagnostic/novaos107-successor-compile-once
workflow=.github/workflows/novaos107-successor-compile.yml
helper=.github/scripts/novaos107_successor_compile.sh
inventory=.github/scripts/novaos107_successor_compile_inventory.json
evidence=successor-compile-evidence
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
assert (inv["schema"], inv["scope"],inv["source"],inv["tree"],inv["parent"],inv["parent_tree"]) == (1,"important-tasks-host-syntax-only",source,tree,parent,parent_tree)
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
assert len(entries) == 11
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
    printf 'run=%s\nattempt=%s\nwrapper=%s\nsource=%s\nsource_tree=%s\nscope=DEVELOPMENT IMPORTANT TASKS JVM AND HOST SYNTAX ONLY\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$tree" > "$evidence/provenance.txt"
    sha256sum "$helper" "$workflow" "$inventory" >> "$evidence/provenance.txt"
    ;;
  prepare)
    bash scripts/prime_gradle95_ci.sh
    bash .github/scripts/prepare_build100_api37_sdk.sh
    PYTHONPATH=scripts python3 -B -c 'from novaos_security_shard_runtime import prepare_compose; prepare_compose()'
    bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle"
    python3 scripts/verify_android17_sdk.py "$ANDROID_HOME" "$evidence/android17-sdk.json"
    ;;
  host)
    retry_dir=diagnostics/novaos107/owned-aar-review/retry-429-review
    (cd "$retry_dir" && python3 -B -m unittest -v test_retry_ort_gradle_429) 2>&1 | tee "$evidence/retry-host.txt"
    grep -E '^Ran 13 tests in [0-9.]+s$' "$evidence/retry-host.txt"
    grep -Fx 'OK' "$evidence/retry-host.txt"
    python3 -B - <<'PYHOST' | tee "$evidence/host-syntax.txt"
import json, re
from pathlib import Path
base = Path("scripts/photointelligence/rebuilt-test-model-recipes")
for model in ("semantic", "sensitive"):
    path = base / (model + ".py")
    compile(path.read_bytes(), str(path), "exec")
    manifest = base / (model + ".requirements.txt")
    names = []
    for line in manifest.read_text().splitlines():
        m = re.fullmatch(r"([A-Za-z0-9][A-Za-z0-9_.-]*)==([0-9][A-Za-z0-9.+!_-]*)", line)
        assert m, line
        names.append(re.sub(r"[-_.]+", "-", m.group(1)).casefold())
    assert names and len(names) == len(set(names))
    print(f"{path}: syntax only; {len(names)} uniquely pinned requirement strings")
receipt = Path("docs/novaos107/photo-model-attribution-review/v8-owned-admission-review/v8-independent-receipt.json")
assert isinstance(json.loads(receipt.read_bytes()), dict)
print(f"{receipt}: JSON syntax only")
PYHOST
    bash -n docs/novaos107/photo-model-attribution-review/v8-owned-admission-review/owned-runtime-v8-preflight-proposed.txt
    printf 'Proposed shell: syntax only, not executed. Rebuild scripts not imported or executed; packages not installed.\n' | tee -a "$evidence/host-syntax.txt"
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
    [[ "${#classes[@]}" == 1 ]]
    ./gradlew :app:testDebugUnitTest "${filters[@]}" "${gradle_args[@]}"
    # Retain exact test case identity/result text only; no XML stdout payload or app data.
    PYTHONPATH=scripts python3 -B - "$inventory" <<'PYJVM'
import json,sys
from pathlib import Path
from verify_novaos99_full_evidence import xml_cases
wanted = json.load(open(sys.argv[1]))["jvm"]
expected = {f"{cls}#{name}" for cls,methods in wanted.items() for name in methods}
actual = xml_cases(Path("app/build/test-results/testDebugUnitTest"))
assert len(expected) == 3 and set(actual) == expected, (sorted(expected-set(actual)),sorted(set(actual)-expected))
Path("successor-compile-evidence/jvm-inventory.txt").write_text("\n".join(sorted(actual))+"\n")
print("Exact passing development JVM identities:", len(actual))
PYJVM
    ;;
  *) exit 2 ;;
esac
