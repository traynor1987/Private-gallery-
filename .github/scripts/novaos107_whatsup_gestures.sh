#!/usr/bin/env bash
set -euo pipefail
parent=0b36c8914aa7b6acec7f8c254f117a29d516d0ad
baseline=c043f704f42d86ba4993eef914b2c333ad1533ac
source=fe6cc851a711bbe24224cda321b2ae8d8a2738c0
branch=refs/heads/diagnostic/novaos107-whatsup-gestures-once
workflow=.github/workflows/novaos107-whatsup-gestures.yml
helper=.github/scripts/novaos107_whatsup_gestures.sh
inventory=.github/scripts/novaos107_whatsup_gestures_paths.txt
evidence=focused-evidence
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
guard() {
  [[ "${GITHUB_REPOSITORY:?}" == traynor1987/Private-gallery- && "${GITHUB_REPOSITORY_ID:?}" == 1374324372 ]]
  [[ "${GITHUB_ACTOR_ID:?}" == 16270479 && "${GITHUB_EVENT_NAME:?}" == push && "${GITHUB_REF:?}" == "$branch" ]]
  [[ "${GITHUB_RUN_ATTEMPT:?}" == 1 && "${GITHUB_JOB:?}" == focused && "${RUNNER_ENVIRONMENT:?}" == github-hosted ]]
  [[ "${GITHUB_WORKFLOW_REF:?}" == "$GITHUB_REPOSITORY/$workflow@$branch" ]]
  [[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" && "$(git rev-parse HEAD^)" == "$source" && "$(git rev-parse "$source^{tree}")" == "920fa27018065684d482cddaf502ac88ad23c873" ]]
  [[ "$(git show -s --format=%P HEAD)" == "$source" ]]
  [[ "$(git diff --name-only "$source" HEAD)" == "$(printf '%s\n' "$helper" "$workflow" "$inventory" | sort)" ]]
  git cat-file -e "$baseline^{commit}"
  git merge-base --is-ancestor "$baseline" "$source"
  local changed
  git merge-base --is-ancestor "$parent" "$source"
  [[ "$(git show -s --format=%P "$source")" == "$parent" ]]
  changed=$(git diff --name-only "$parent" "$source")
  [[ "$changed" == "$(cat "$inventory")" ]]
  if git diff --name-only "$baseline" "$source" | grep -Eq '^\.github/|^scripts/novaos_security|^scripts/verify_android'; then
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
case "${1:?}" in
  guard)
    printf 'run=%s\nattempt=%s\nsource=%s\ncandidate=%s\nintegration_parent=%s\nproduction=%s\n' "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$GITHUB_SHA" "$source" "$parent" "$baseline" > "$evidence/provenance.txt"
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
    ./gradlew assembleDebug assembleDebugAndroidTest compileDebugUnitTestKotlin "${gradle_args[@]}"
    sha256sum "$app" "$testapk" > "$evidence/debug-apks.sha256"
    ;;
  jvm)
    status=0
    ./gradlew testDebugUnitTest "${gradle_args[@]}" \
      --tests 'uk.co.traynor.privategallery.launcher.WhatsUpConversationsTest.localInsightsUseOnlyReviewedExcerptsAndKeepThreatWordingSeparate' \
      --tests 'uk.co.traynor.privategallery.launcher.WhatsUpConversationsTest.explicitLocalReassessmentAdmitsExactLegacyPersonButNeverInheritsTrust' \
      --tests 'uk.co.traynor.privategallery.launcher.WhatsUpLinkPolicyTest.onlyBoundedExplicitHttpsLinks' \
      --tests 'uk.co.traynor.privategallery.launcher.WhatsUpLinkPolicyTest.noChangedOrUnapprovedSource' \
      --tests 'uk.co.traynor.privategallery.launcher.WhatsUpLinkPolicyTest.dnsMustNotReachPrivateOrSpecialAddresses' \
      --tests 'uk.co.traynor.privategallery.launcher.WhatsUpLinkReaderTest.parsersMustAgreeOnHttpsOrigin' \
      --tests 'uk.co.traynor.privategallery.launcher.WhatsUpLinkReaderTest.deniedOrInvalidRequestNeverTouchesTransport' \
      --tests 'uk.co.traynor.privategallery.launcher.WhatsUpLinkReaderTest.sourceRevocationDiscardsResultAndAuthorizedRequestReturnsIt' \
      --tests 'uk.co.traynor.privategallery.launcher.WhatsUpLinkReaderTest.readerDisposalCancelsInFlightTransport' || status=$?
    printf '%s\n' "$status" > "$evidence/jvm-exit.txt"
    if [[ "$status" == 0 ]]; then
      python3 - <<'PYJVM'
import pathlib,xml.etree.ElementTree as ET
expected=set(['uk.co.traynor.privategallery.launcher.WhatsUpConversationsTest#localInsightsUseOnlyReviewedExcerptsAndKeepThreatWordingSeparate', 'uk.co.traynor.privategallery.launcher.WhatsUpConversationsTest#explicitLocalReassessmentAdmitsExactLegacyPersonButNeverInheritsTrust', 'uk.co.traynor.privategallery.launcher.WhatsUpLinkPolicyTest#onlyBoundedExplicitHttpsLinks', 'uk.co.traynor.privategallery.launcher.WhatsUpLinkPolicyTest#noChangedOrUnapprovedSource', 'uk.co.traynor.privategallery.launcher.WhatsUpLinkPolicyTest#dnsMustNotReachPrivateOrSpecialAddresses', 'uk.co.traynor.privategallery.launcher.WhatsUpLinkReaderTest#parsersMustAgreeOnHttpsOrigin', 'uk.co.traynor.privategallery.launcher.WhatsUpLinkReaderTest#deniedOrInvalidRequestNeverTouchesTransport', 'uk.co.traynor.privategallery.launcher.WhatsUpLinkReaderTest#sourceRevocationDiscardsResultAndAuthorizedRequestReturnsIt', 'uk.co.traynor.privategallery.launcher.WhatsUpLinkReaderTest#readerDisposalCancelsInFlightTransport'])
found=[]
for path in pathlib.Path("app/build/test-results/testDebugUnitTest").glob("TEST-*.xml"):
    for case in ET.parse(path).getroot().iter("testcase"):
        name=case.attrib["classname"]+"#"+case.attrib["name"]
        assert not any(c.tag in ("failure","error","skipped") for c in case),name
        found.append(name)
assert set(found)==expected and len(found)==len(expected),(sorted(expected-set(found)),sorted(set(found)-expected),len(found))
print("Verified exact JVM test inventory:",len(found))
PYJVM
    fi
    exit "$status"
    ;;
  android)
    bash scripts/verify_android17_device.sh "$evidence"
    sha256sum --check "$evidence/debug-apks.sha256"
    cases="uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#novaTextGesturesSelectOnlyReadableMessages,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#novaModeRequiresExplicitConsentAndRetainsReader,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#launcherOpensSecureLocalConversationsAndWithholdsHeldText,uk.co.traynor.privategallery.launcher.WhatsUpLauncherTest#webLinkConsentNeverOpensHiddenOrCoolingMessage"
    status=0
    ./gradlew connectedDebugAndroidTest "${gradle_args[@]}" "-Pandroid.testInstrumentationRunnerArguments.class=$cases" || status=$?
    printf '%s\n' "$status" > "$evidence/android-exit.txt"
    sha256sum --check "$evidence/debug-apks.sha256"
    if [[ "$status" == 0 ]]; then
      python3 - "$cases" <<'PYVERIFY'
import sys, pathlib, xml.etree.ElementTree as ET
expected=set(sys.argv[1].split(","))
found=[]
for path in pathlib.Path("app/build/outputs/androidTest-results/connected/debug").rglob("TEST-*.xml"):
    for case in ET.parse(path).getroot().iter("testcase"):
        name=case.attrib["classname"]+"#"+case.attrib["name"]
        assert not any(c.tag in ("failure","error","skipped") for c in case),name
        found.append(name)
assert set(found)==expected and len(found)==len(expected), (sorted(expected-set(found)),sorted(set(found)-expected),len(found))
print("Verified exact Android test inventory:",len(found))
PYVERIFY
    fi
    exit "$status"
    ;;
  *) exit 2 ;;
esac
