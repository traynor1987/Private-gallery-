#!/usr/bin/env bash
# Model-free synthetic backup regression only. Never builds a release or owner installer.
set -euo pipefail
unset PYTHONOPTIMIZE
umask 077
source_sha=cee9bf2c9ea384ef61a3e6094017469afb80b605
source_tree=e9fad35b2041709606d17c45e0fa1bc1ac77a55e
branch=refs/heads/diagnostic/novaos107-restore-debug-once
workflow=.github/workflows/novaos107-restore-debug-diagnostic.yml
helper=.github/scripts/novaos107_restore_debug_diagnostic.sh
evidence="$RUNNER_TEMP/nova107-restore-debug-evidence"
app=app/build/outputs/apk/debug/app-debug.apk
tests=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
pkg=uk.co.traynor.privategallery.hiddenprototype
cls=uk.co.traynor.privategallery.core.backup.BackupRuntimeTest
cases=(
 readerFiveRestoresDesktopOnlyToAuthenticatedPrimary
 readerFourRestoresFoldLayoutsAndWorkspaceModeWithoutTransferringWidgetBindings
 scopedRestoreRetainsEligibleClipboardAndExcludesSensitiveSnippets
 bothSpacesReencryptMediaCollectionsNotesAndPreferencesOnReplacementDevice
 bothSpacesRestoreDatesPinsAndConfirmedFavouriteThenAllowLocalOverrides
 foreignAndRetiredPlansCannotCrossAuthorities
 interruptedAndOutOfStorageBatchKeepsExistingIndexInBothSpaces
 exportReportsStagesInOrderAndDoesNotPublishSuccessUntilVerified
 exportStageVerificationFailureNeverReachesRecording
 exportRetiredAccessStopsBeforeDestinationWrite
 providerTamperingNeverRecordsVerifiedDestination
 largeMultiChunkMediaRoundtripUsesBoundedStreamsInBothSpaces
 savedAppDefinitionsStripCredentialQueriesPreserveExistingIdsAndMapHomeShortcuts
)
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == restore && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git show -s --format=%P HEAD)" == "$source_sha" ]]
  [[ "$(git rev-parse "$source_sha^{tree}")" == "$source_tree" ]]
  [[ "$(git diff --name-status "$source_sha" HEAD)" == "$(printf 'A\t%s\n' "$helper" "$workflow" | sort)" ]]
  [[ -z "$(git status --porcelain=v1 --untracked-files=all)" ]]
  [[ -z "${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_STORE_FILE:-}" && -z "${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_STORE_PASSWORD:-}" && -z "${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_KEY_ALIAS:-}" && -z "${ORG_GRADLE_PROJECT_PRIVATE_GALLERY_KEY_PASSWORD:-}" ]]
  [[ -z "${PRIVATE_GALLERY_STORE_FILE:-}" && -z "${PRIVATE_GALLERY_STORE_PASSWORD:-}" && -z "${PRIVATE_GALLERY_KEY_ALIAS:-}" && -z "${PRIVATE_GALLERY_KEY_PASSWORD:-}" ]]
  python3 -B - "$source_sha" "$branch" "${cases[@]}" <<'PY'
import json,os,re,sys
from pathlib import Path
event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
assert event["before"]==sys.argv[1] and event["ref"]==sys.argv[2] and event["after"]==os.environ["GITHUB_SHA"]
assert not any(event[k] for k in ("created","deleted","forced"))
assert str(event["repository"]["id"])=="1374324372" and str(event["sender"]["id"])=="16270479"
record=json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text())
assert record["status"]=="pending" and record["approval"] is None
base=Path("app/src")
path="java/uk/co/traynor/privategallery/core/backup/"
debug=(base/"androidTest"/path/"BackupRuntimeTest.kt").read_text()
rehearsal=(base/"rehearsalJourney"/path/"TestEditionIsolation107Test.kt").read_text()
assert re.findall(r"@Test fun (\w+)\(",debug)==sys.argv[3:]
pattern=r"@Test fun bothSpacesReencryptMediaCollectionsNotesAndPreferencesOnReplacementDevice\(\).*?(?=\n\s*@Test fun)"
assert re.search(pattern,debug,re.S)[0].strip()==re.search(pattern,rehearsal,re.S)[0].strip()
PY
}
case "${1:?}" in
 guard)
  guard
  mkdir -m 700 "$evidence"
  printf 'scope=SYNTHETIC_DEBUG_RESTORE_ONLY\nrelease_admitted=false\nowner_installer=false\nrun=%s\nwrapper=%s\nsource=%s\ntree=%s\n' "$GITHUB_RUN_ID" "$GITHUB_SHA" "$source_sha" "$source_tree" > "$evidence/provenance.txt"
  sha256sum "$helper" "$workflow" > "$evidence/wrapper-sha256.txt"
  ;;
 prepare)
  guard
  bash scripts/prime_gradle95_ci.sh
  bash .github/scripts/prepare_build100_api37_sdk.sh
  PYTHONPATH=scripts python3 -B -c 'from novaos_security_shard_runtime import prepare_compose; prepare_compose()'
  bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle"
  sudo chmod 666 /dev/kvm
  "$ANDROID_HOME/emulator/emulator" -accel-check
  bash .github/scripts/prepare_api37_emulator_image.sh --bounded
  python3 scripts/verify_android17_sdk.py "$ANDROID_HOME" "$evidence/android17-sdk.json"
  ;;
 build)
  guard
  ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" -Pkotlin.incremental=false --no-daemon --console=plain -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 --stacktrace
  sha256sum "$app" "$tests" > "$evidence/debug-apks.sha256"
  [[ "$(python3 scripts/debug_apk_identity1762.py "$app")" == "$pkg" ]]
  # Inspect exact debug bytes only; no actual gated Test Edition or production packaging.
  python3 -B - "$app" "$tests" <<'PY'
import sys,zipfile
for file in sys.argv[1:]:
    with zipfile.ZipFile(file) as archive:
        assert not any(x.startswith("assets/photointelligence/") for x in archive.namelist())
PY
  "$ANDROID_HOME/cmdline-tools/latest/bin/apkanalyzer" manifest print "$tests" > "$evidence/debug-instrumentation-manifest.xml"
  python3 -B - "$evidence/debug-instrumentation-manifest.xml" "$pkg" <<'PY'
import sys
from xml.etree import ElementTree as ET
root=ET.parse(sys.argv[1]).getroot()
assert root.get("package")==sys.argv[2]+".test"
nodes=root.findall("instrumentation")
assert len(nodes)==1 and nodes[0].get("{http://schemas.android.com/apk/res/android}targetPackage")==sys.argv[2]
PY
  ;;
 host)
  # Existing admission and isolated-manifest verifier coverage, not an APK build.
  (cd scripts && python3 -B -m unittest -v run_novaos107_test_edition_test verify_novaos107_test_edition_test) 2>&1 | tee "$evidence/host-isolation.txt"
  (cd scripts/photointelligence && python3 -B -m unittest -v stage_packaged_models_test verify_packaged_models_test) 2>&1 | tee "$evidence/host-admission.txt"
  if PYTHONPATH=scripts/photointelligence python3 -B -c 'from pathlib import Path; import json; from stage_packaged_models import admission_pins; admission_pins(json.loads(Path("docs/novaos107/photo-model-release-admission.json").read_text()))' > "$evidence/pending-refusal.txt" 2>&1; then exit 1; fi
  grep -F 'Photo model distribution admission is not approved' "$evidence/pending-refusal.txt"
  ;;
 android)
  bash scripts/verify_android17_device.sh "$evidence"
  [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
  [[ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" == 37 ]]
  [[ -z "$(adb shell pm path uk.co.traynor.privategallery || true)" && -z "$(adb shell pm path uk.co.traynor.privategallery.testedition || true)" ]]
  sha256sum --check "$evidence/debug-apks.sha256"
  adb install -t "$app"
  adb install -t "$tests"
  trap 'adb uninstall "$pkg.test" >/dev/null 2>&1 || true; adb uninstall "$pkg" >/dev/null 2>&1 || true' EXIT
  fail=0
  for method in "${cases[@]}"; do
    [[ "$(adb shell pm clear "$pkg" | tr -d '\r')" == Success ]]
    adb logcat -b crash -c
    caseid="$cls#$method"
    log="$evidence/$method.txt"
    code=0
    timeout 600 adb shell am instrument -w -r -e class "$caseid" "$pkg.test/androidx.test.runner.AndroidJUnitRunner" > "$log" 2>&1 || code=$?
    if [[ "$code" == 0 ]] && PYTHONPATH=scripts python3 -B - "$caseid" "$log" <<'PY'
import sys
from pathlib import Path
from run_novaos107_test_edition import verify_result
verify_result(Path(sys.argv[2]).read_text(),sys.argv[1])
PY
    then
      printf 'PASS %s\n' "$caseid" >> "$evidence/result-inventory.txt"
    else
      printf 'FAIL %s\n' "$caseid" >> "$evidence/result-inventory.txt"
      fail=1
    fi
    adb logcat -b crash -d > "$evidence/$method-crash.txt"
    sha256sum --check "$evidence/debug-apks.sha256"
  done
  cat "$evidence/result-inventory.txt"
  [[ "$fail" == 0 && "$(grep -c '^PASS ' "$evidence/result-inventory.txt")" == "${#cases[@]}" ]]
  ;;
 *) exit 2 ;;
esac
