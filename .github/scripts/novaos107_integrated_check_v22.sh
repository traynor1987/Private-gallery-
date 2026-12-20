#!/usr/bin/env bash
set -euo pipefail
unset PYTHONOPTIMIZE
red=0e3a299719fae6c86b78179d0b9cd94018cf4024
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
source=cee9bf2c9ea384ef61a3e6094017469afb80b605
launcher=9d88856ca0c39dc565e002f32c23447b137ab204
branch=refs/heads/diagnostic/novaos107-integrated-check-v22-once
workflow=.github/workflows/novaos107-integrated-check-v22.yml
helper=.github/scripts/novaos107_integrated_check_v22.sh
inventory=.github/scripts/novaos107_integrated_paths_v22.txt
evidence=focused-evidence
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD^)" == "$source" && "$(git rev-parse "$source^{tree}")" == "e9fad35b2041709606d17c45e0fa1bc1ac77a55e" ]]
  [[ "$(git show -s --format=%P HEAD)" == "$source" ]]
  [[ "$(git diff --name-only "$source" HEAD)" == "$(printf '%s\n' "$helper" "$workflow" "$inventory" | sort)" ]]
  git cat-file -e "$baseline^{commit}"
  git merge-base --is-ancestor "$baseline" "$source"
  local changed
  changed=$(git diff --name-only "$baseline" "$source")
  [[ "$changed" == "$(cat "$inventory")" ]]
  if printf '%s\n' "$changed" | grep -Eq '^\.github/|^scripts/novaos_security|^scripts/verify_android'; then
    return 1
  fi
  [[ -z "$(git status --porcelain --untracked-files=no)" ]]
  python3 - "$source" "$branch" <<'PY'
import json,os,sys
with open(os.environ["GITHUB_EVENT_PATH"]) as f:
    e=json.load(f)
assert e["before"]==sys.argv[1] and e["ref"]==sys.argv[2] and e["after"]==os.environ["GITHUB_SHA"]
assert e["created"] is False and e["deleted"] is False and e["forced"] is False
assert str(e["repository"]["id"])=="1374324372" and str(e["sender"]["id"])=="16270479"
PY
}
guard
mkdir -p "$evidence"
gradle_args=(--init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --console=plain)
jvm_class=uk.co.traynor.privategallery.intelligence.IntelligenceCloudTest
android_a=uk.co.traynor.privategallery.intelligence.IntelligenceIncomingUiTest
android_b=uk.co.traynor.privategallery.launcher.LauncherFolderPreview107UiTest
# Diagnostic-only bounded stock HOME health boundary; do not call while fixture runs.
stock_home_diagnostic_preflight() {
    local receipt=$1 launcher=com.google.android.apps.nexuslauncher
    local recovered=false focus power resolved
    mkdir -p "$(dirname "$receipt")"
    [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || return 1
    resolved=$(adb shell cmd package resolve-activity --brief --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME | tr -d '\r')
    [[ "$resolved" == *"$launcher/"* ]] || { printf 'Unexpected HOME resolver\n' > "$receipt"; return 1; }
    adb shell input keyevent KEYCODE_WAKEUP || return 1
    for attempt in {1..30}; do
        focus=$(adb shell dumpsys window displays | tr -d '\r' | awk '/mCurrentFocus=/ { print }') || return 1
        power=$(adb shell dumpsys power | tr -d '\r' | awk '/^[[:space:]]*mWakefulness=/ { print }') || return 1
        printf '%s focus=%s power=%s\n' "$attempt" "$focus" "$power" >> "$receipt"
        if [[ "$focus" == *"Application Not Responding: $launcher}"* && "$recovered" == false ]]; then
            recovered=true
            printf 'bounded stock HOME ANR recovery\n' >> "$receipt"
            adb shell am force-stop --user 0 "$launcher" || return 1
            adb shell am start --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME -p "$launcher" >> "$receipt" || return 1
        elif [[ "$focus" == *'Application Not Responding'* ]]; then
            printf 'unexpected or persistent ANR; no app recovery attempted\n' >> "$receipt"
            return 1
        elif [[ "$focus" == *" u0 $launcher/"* && "$power" == *'mWakefulness=Awake'* ]]; then
            printf 'healthy stock HOME\n' >> "$receipt"
            return 0
        elif ((attempt == 1)); then
            adb shell input keyevent KEYCODE_HOME || return 1
        fi
        sleep 1
    done
    printf 'stock HOME did not become healthy; no keyguard dismissal or data clearance\n' >> "$receipt"
    return 1
}

case "${1:?}" in
  guard)
    printf 'run=%s\nattempt=%s\nsource=%s\ncorrected=%s\nred=%s\nproduction=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$red" "$baseline" > "$evidence/provenance.txt"
    git rev-parse HEAD^{tree} "$source^{tree}" "$baseline^{tree}" >> "$evidence/provenance.txt"
    sha256sum "$helper" "$workflow" "$inventory" >> "$evidence/provenance.txt"
    ;;
  prepare)
    bash scripts/prime_gradle95_ci.sh
    bash .github/scripts/prepare_build100_api37_sdk.sh
    PYTHONPATH=scripts python3 -B -c 'from novaos_security_shard_runtime import prepare_compose; prepare_compose()'
    bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle"
    sudo chmod 666 /dev/kvm
    "$ANDROID_HOME/emulator/emulator" -accel-check
    bash .github/scripts/prepare_api37_emulator_image.sh --bounded
    python3 scripts/verify_android17_sdk.py "$ANDROID_HOME" "$evidence/android17-sdk.json"
    PYTHONPATH=scripts python3 -B -c 'import json; from novaos_security_shard_runtime import toolchain; print(json.dumps(toolchain(),sort_keys=True))' > "$evidence/toolchain.json"
    ;;
  build)
    # Compile before starting the emulator; avoid parallel compiler JVMs and retain backend stacktrace.
    free -m | tee "$evidence/runner-memory.txt"
    bounded_compile=(-Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace)
    ./gradlew assembleDebug assembleDebugAndroidTest "${gradle_args[@]}" "${bounded_compile[@]}"
    sha256sum "$app" "$testapk" > "$evidence/debug-apks.sha256"
    # Ordinary/debug candidate stays model-free; the two model-dependent methods use a separate build.
    python3 - "$app" <<'PYABSENT'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    assert not any(n.startswith("assets/photointelligence/") for n in z.namelist())
PYABSENT
    ;;
  restricted)
    # Only manifest and compilation tasks, not assembly or model redistribution.
    ./gradlew :app:processRehearsalEditionManifestForPackage :app:compileRehearsalEditionKotlin "${gradle_args[@]}" -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace
    manifest=$(find app/build/intermediates/packaged_manifests/rehearsalEdition -name AndroidManifest.xml -type f)
    [[ -f "$manifest" ]]
    cp "$manifest" "$evidence/test-edition-effective-manifest.xml"
    python3 scripts/verify_novaos107_test_edition.py "$manifest" | tee "$evidence/test-edition-effective-manifest.txt"
    ;;
  jvm)
    (cd scripts && python3 -B -m unittest -v verify_novaos107_test_edition_test) 2>&1 | tee "$evidence/test-edition-host.txt"
    (cd scripts/photointelligence && python3 -B -m unittest -v stage_packaged_models_test verify_packaged_models_test) 2>&1 | tee "$evidence/model-admission-host.txt"
    (cd scripts && python3 -B -m unittest -v verify_novaos107_security_continuity_test) 2>&1 | tee "$evidence/continuity-host.txt"
    python3 -B -m unittest -v scripts.tests.test_hidden_vpn_fixture1762 2>&1 | tee "$evidence/hidden-vpn-fixture-host.txt"
    bash scripts/no_secret_scan.sh 2>&1 | tee "$evidence/no-secret-scan.txt"
    # Pending admission must fail before any file access; do not substitute a fake approved receipt.
    python3 scripts/photointelligence/verify_packaged_models.py "$RUNNER_TEMP/no-such.apk" "$RUNNER_TEMP/no-such.aar" > "$evidence/pending-refusal.txt" 2>&1 && exit 1
    grep -F 'Photo model distribution admission is not approved' "$evidence/pending-refusal.txt"
    status=0
    ./gradlew testDebugUnitTest lintDebug "${gradle_args[@]}" -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace || status=$?
    printf '%s\n' "$status" > "$evidence/jvm-exit.txt"
    mkdir -p "$evidence/jvm-results"
    if [[ -d app/build/test-results/testDebugUnitTest ]]; then
      cp app/build/test-results/testDebugUnitTest/TEST-*.xml "$evidence/jvm-results/"
    fi
    PYTHONPATH=scripts python3 -B - <<'PYJVM'
from pathlib import Path
from verify_novaos99_full_evidence import xml_cases
cases=xml_cases(Path("focused-evidence/jvm-results"))
print("Exact passing JVM cases:",len(cases))
Path("focused-evidence/jvm-inventory.txt").write_text("\n".join(sorted(cases))+"\n")
PYJVM
    exit "$status"
    ;;
  android)
    bash scripts/verify_android17_device.sh "$evidence"
    sha256sum --check "$evidence/debug-apks.sha256"
    [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
    app_id=$(python3 scripts/debug_apk_identity1762.py "$app")
    [[ "$app_id" == uk.co.traynor.privategallery.hiddenprototype ]]
    adb install -t "$app"
    adb install -t "$testapk"
    stock_home_diagnostic_preflight "$evidence/discovery-home-health.txt"
    adb shell am instrument -w -r -e log true "$app_id.test/androidx.test.runner.AndroidJUnitRunner" > "$evidence/discovery.txt"
    sha256sum --check "$evidence/debug-apks.sha256"
    # Discovery ONLY; no Android test execution or certification is claimed here.
    PYTHONPATH=scripts python3 -B - <<'PYDISCOVERY'
from pathlib import Path
from verify_novaos99_full_evidence import discovered_cases
cases=discovered_cases(Path("focused-evidence/discovery.txt").read_text())
Path("focused-evidence/android-discovery-inventory.txt").write_text("\n".join(sorted(cases))+"\n")
print("Discovered Android cases (not executed):",len(cases))
PYDISCOVERY
    ;;
  plan)
    # The previous certified plan is exact pinned evidence; never assume baseline counts alone preserve cases.
    prior="$RUNNER_TEMP/build106-certified-inputs.zip"
    gh api "repos/$GITHUB_REPOSITORY/actions/artifacts/17254678429/zip" > "$prior"
    echo "d8f3b91f649b7061b30bc01b8b37c9a8e67efe84cfc543e8025ba6766da7d92b  $prior" | sha256sum -c -
    PYTHONPATH=scripts python3 -B - "$prior" "$source" "$GITHUB_RUN_ID" <<'PYPLAN'
import hashlib,json,sys,zipfile
from pathlib import Path
from novaos_security_shards import build_plan
root=Path("focused-evidence")
with zipfile.ZipFile(sys.argv[1]) as archive:
    names=[n for n in archive.namelist() if n.rsplit("/",1)[-1]=="plan.json"]
    assert len(names)==1,names
    raw=archive.read(names[0])
assert hashlib.sha256(raw).hexdigest()=="f06e8f1b9441557d14393cb8823c8e6fc8cdc8ea46a98a8441ba432b4db9f93b"
old=json.loads(raw)
def android_cases(plan):
    return {case for shard in plan["shards"] for work in shard["work"] for case in work["cases"]}
assert len(old["shards"])==8 and len(android_cases(old))==1452 and len(old["jvm_cases"])==928
plan=build_plan(root/"discovery.txt",root/"jvm-results",Path("app/build/outputs/apk/debug/app-debug.apk"),Path("app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"),root/"toolchain.json",sys.argv[2],"e9fad35b2041709606d17c45e0fa1bc1ac77a55e",sys.argv[3])
before={"android":android_cases(old),"jvm":set(old["jvm_cases"])}
after={"android":android_cases(plan),"jvm":set(plan["jvm_cases"])}
delta={k:{"prior":len(before[k]),"current":len(after[k]),"missing":sorted(before[k]-after[k]),"added":sorted(after[k]-before[k])} for k in before}
(root/"coverage-delta.json").write_text(json.dumps(delta,indent=2,sort_keys=True)+"\n")
assert all(not d["missing"] for d in delta.values()),delta
assert len(plan["shards"])==8
(root/"preparation-plan.json").write_text(json.dumps(plan,indent=2,sort_keys=True)+"\n")
print("PREPARATION ONLY: eight-shard partition; preserved all exact Build 106 cases.")
PYPLAN
    # Independently verify exact case and fixture continuity versus both pinned plans.
    v20="$RUNNER_TEMP/build107-v20-preparation.zip"
    gh api "repos/$GITHUB_REPOSITORY/actions/artifacts/17364600681/zip" > "$v20"
    python3 -B scripts/verify_novaos107_security_continuity.py "$prior" "$v20" \
      --candidate-plan "$evidence/preparation-plan.json" --candidate-source "$source" \
      --candidate-tree "e9fad35b2041709606d17c45e0fa1bc1ac77a55e" --candidate-run "$GITHUB_RUN_ID" | tee "$evidence/continuity-check.json"
    rm -- "$prior" "$v20"
    ;;
  *) exit 2 ;;
esac
