#!/usr/bin/env bash
# Runner-side qualification producer only. No signing/publishing/release.
set -euo pipefail
umask 077
unset PYTHONOPTIMIZE
root=$(realpath "$GITHUB_WORKSPACE")
tmp=$(realpath "$RUNNER_TEMP")
[[ "$tmp" == "$RUNNER_TEMP" && "$tmp" != / && "$tmp" != "$root" ]]
prod="$tmp/nova115-exact-product"
out="$tmp/nova115-normal-debug-metadata"
inputs="$tmp/nova115-model-inputs"
review="$root/docs/novaos115/certification-preparation/focused-review.json"
history="$root/docs/novaos115/certification-preparation/historical-normal-debug-continuity.json"
helper="$root/scripts/novaos115_normal_debug_preflight.py"
app=app/build/outputs/apk/debug/app-debug.apk
testapk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
package=uk.co.traynor.privategallery.hiddenprototype
runner="$package.test/androidx.test.runner.AndroidJUnitRunner"
product=${NOVA115_PRODUCT_SOURCE:?}
tree=${NOVA115_PRODUCT_TREE:?}
wrapper=${NOVA115_PREFLIGHT_SOURCE:?}
wr_tree=$(git -C "$root" rev-parse HEAD^{tree})
review_hash=${NOVA115_FOCUSED_REVIEW_SHA256:?}
assert_context() {
    [[ "$GITHUB_ACTIONS" == true && "$RUNNER_ENVIRONMENT" == github-hosted ]]
    [[ "$GITHUB_REPOSITORY" == traynor1987/Private-gallery- && "$GITHUB_REPOSITORY_ID" == 1374324372 ]]
    [[ "$GITHUB_EVENT_NAME" == push && "$GITHUB_ACTOR_ID" == 16270479 && "$GITHUB_TRIGGERING_ACTOR" == traynor1987 && "$GITHUB_RUN_ATTEMPT" == 1 ]]
    [[ "$GITHUB_REF" == refs/heads/diagnostic/novaos115-model-prequalification-v2 ]]
    [[ "$GITHUB_WORKFLOW_REF" == "$GITHUB_REPOSITORY/.github/workflows/novaos115-normal-debug-preflight.yml@$GITHUB_REF" ]]
    [[ "$GITHUB_SHA" == "$wrapper" && "$GITHUB_WORKFLOW_SHA" == "$wrapper" ]]
    [[ "$product" =~ ^[a-f0-9]{40}$ && "$tree" =~ ^[a-f0-9]{40}$ && "$wrapper" =~ ^[a-f0-9]{40}$ && "$wr_tree" =~ ^[a-f0-9]{40}$ && "$review_hash" =~ ^[a-f0-9]{64}$ ]]
    [[ "$(git -C "$root" rev-parse HEAD HEAD^{tree} HEAD^@)" == "$(printf '%s\n' "$wrapper" "$wr_tree" "$product")" ]]
    [[ "$(git -C "$root" rev-parse "$product^{tree}")" == "$tree" ]]
    [[ "$(git -C "$root" diff --no-renames --name-only "$product" "$wrapper" | LC_ALL=C sort)" == "$(printf '%s\n' \
      .github/workflows/novaos115-normal-debug-preflight.yml \
      docs/novaos115/certification-preparation/focused-review.json \
      docs/novaos115/certification-preparation/historical-normal-debug-continuity.json \
      scripts/novaos115_normal_debug_preflight.py \
      scripts/novaos115_normal_debug_preflight.sh \
      scripts/qualification-producer-pin.json | LC_ALL=C sort)" ]]
    [[ -z "$(git -C "$root" status --porcelain)" ]]
    [[ "$product" == 97004f59421a0cebcce6d83a793a75c35d840f2d && "$tree" == f59b38d57ff4868263d3a7832d802857820ee605 ]]
    printf '%s  %s\n' ae1b76645bdf79344a70415a714302b3fa9f262ae06e28f0d46b86d9f4109a5e "$helper" | sha256sum --check --strict
    python3 -B - "$GITHUB_EVENT_PATH" "$wrapper" <<'PY'
import json,sys
e=json.load(open(sys.argv[1]))
assert e["sender"]["id"]==16270479 and e["repository"]["id"]==1374324372
assert e["created"] is True and e["deleted"] is False and e["forced"] is False and e["before"]=="0"*40
assert e["after"]==sys.argv[2] and e["ref"]=="refs/heads/diagnostic/novaos115-model-prequalification-v2"
PY
    printf '%s  %s\n' "$review_hash" "$review" | sha256sum --check --strict
    [[ "$(git hash-object "$root/scripts/qualification-producer-pin.json")" == c92a9751e018ff4d7a261a27463d63e3701e2bcc ]]
}
cases() { python3 -B "$helper" "$1" "$review" "$history" "$2" "$product" "$tree" "${@:3}"; }
setup() {
    assert_context
    [[ ! -e "$prod" && ! -e "$inputs" && ! -e "$out" ]]
    mkdir -m 700 "$out"
    cases review "$out/unused" > "$tmp/nova115-focused-cases.txt"
    git -C "$root" worktree add --detach "$prod" "$product"
    cd "$prod"
    [[ "$(git rev-parse HEAD HEAD^{tree})" == "$(printf '%s\n' "$product" "$tree")" && -z "$(git status --porcelain)" ]]
    python3 -B scripts/tests/test_hidden_space_current_scope.py
    python3 -B scripts/tests/test_hidden_space_115_preview_scope.py
    PYTHONPATH=scripts python3 -B - <<'PYSCOPE'
from pathlib import Path
import verify_hidden_space_115_preview_scope as s
assert s.verify(Path.cwd(),False)[0]=="114"
PYSCOPE
    [[ "$(git hash-object scripts/qualification_producer_receipt.py)" == a5e05490fb3d11a5b23fee22f4140bad6081a19e ]]
    [[ "$(git hash-object scripts/qualification_input_bundle.py)" == 072b3e3d3d9207a8be8f3df943dd6fcd9f6425a2 ]]
    printf '%s  %s\n' 86b4c7c60d1f0cdbe25285f7f8b225d20fe296f7c52fc3180e125465d8b00d94 docs/novaos107/photo-model-release-admission.json \
      c83d587d07f37a072b6edcbb8344ede8fa3713fc779dcab52116d6dbeb65ed07 docs/novaos107/owned-runtime-production-pins.json | sha256sum -c
    PYTHONPATH=scripts python3 -B scripts/qualification_producer_receipt.py "$inputs" "$out" "$root/scripts/qualification-producer-pin.json"
    printf 'scope=NORMAL_DEBUG_MODEL_DIAGNOSTIC_ONLY_NO_CERTIFICATION_OR_RELEASE_AUTHORITY\nproduct=%s\nproduct_tree=%s\nworkflow_commit=%s\nrun=%s\nattempt=1\n' "$product" "$tree" "$wrapper" "$GITHUB_RUN_ID" > "$out/provenance.txt"
    # The consumer has already authenticated owner run/job, upload witness,
    # exact artifact digest and all 34 bundle entries; independently bind its
    # output and pinned AAR before allowing a compiler to read any input.
    python3 -B - "$out/producer-reuse.json" <<'PYRECEIPT'
import json,sys
r=json.load(open(sys.argv[1]))
assert r=={"scope":"REUSED_EXACT_ADMITTED_INPUTS_ONLY","source":"cc1560b8ff46787f8f60632f7d9f688c79d1099b",
"wrapper":"5c570b345070c69573f816d20df43357731c2229","run":52520375183,"job_id":162488021103,
"metadata_id":18150049514,"metadata_sha256":"ede32969499b28334f39a69380e0bf4db975e679d2bb012ee2ead99b4250642c",
"artifact_id":18151696824,"artifact_sha256":"526161c3d1a198dd4014ffa9e6e1c6ca9a7e8ee9f31acc5f6c482e6ee65618e3",
"bundle_sha256":"9d87bf7006cd13b20a9574604c7e0010624570d23d4377c5f83878add18a0055","entries":34}
PYRECEIPT
    printf '%s  %s\n' 8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e "$inputs/onnxruntime.aar" | sha256sum -c
    unset GH_TOKEN GITHUB_TOKEN OPENAI_API_KEY
    bash scripts/prime_gradle95_ci.sh
    bash .github/scripts/prepare_build100_api37_sdk.sh
    PYTHONPATH=scripts python3 -B -c 'from novaos_security_shard_runtime import prepare_compose; prepare_compose()'
    bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$tmp/novaos100-compose-seed.gradle"
    python3 scripts/verify_android17_sdk.py "$ANDROID_HOME" "$out/android17-sdk.json"
    cache="$tmp/verified-ocr-179.traineddata"
    [[ ! -e "$cache" ]]
    curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' --connect-timeout 15 --max-time 100 --retry 2 --max-filesize 4113088 -o "$cache" 'https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/4.1.0/eng.traineddata'
    [[ "$(wc -c < "$cache")" == 4113088 ]]
    printf '%s  %s\n' 7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2 "$cache" | sha256sum -c
    chmod 400 "$cache"
    printf 'EVIDENCE179_MODEL_CACHE=%s\n' "$cache" >> "$GITHUB_ENV"
}
build() {
    assert_context
    cd "$prod"
    [[ "$(git rev-parse HEAD HEAD^{tree})" == "$(printf '%s\n' "$product" "$tree")" && -z "$(git status --porcelain)" ]]
    unset GH_TOKEN GITHUB_TOKEN OPENAI_API_KEY
    rm -f "$HOME/.android/debug.keystore"
    if ! ./gradlew --init-script "$tmp/novaos100-compose-seed.gradle" -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process --max-workers=2 -Pkotlin.incremental=false --no-daemon --console=plain \
      -PnovaosBuild102Preview=false "-PnovaPhotoModelApprovedAssets=$inputs/assets" "-PnovaPhotoOwnedRuntimeAar=$inputs/onnxruntime.aar" \
      verifyReleasePhotoModelAdmission testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest; then
      report=app/build/intermediates/lint_intermediate_text_report/debug/lintReportDebug/lint-results-debug.txt
      if [[ -f "$report" ]]; then
        grep -E '^([^:]+):[0-9]+: Error:|^[0-9]+ errors?[, ]' "$report" | head -80 || true
      fi
      return 1
    fi
    cases jvm "$out/jvm-inventory.json" app/build/test-results/testDebugUnitTest
    python3 -B scripts/photointelligence/verify_packaged_models.py "$app" "$inputs/onnxruntime.aar" > "$out/model-package-receipt.json"
    python3 -B scripts/verify_local_ai_distribution.py
    python3 -B scripts/verify_hidden_tor_distribution.py "$app" "$out/tor-distribution.json"
    python3 -B scripts/verify_evidence179_distribution.py "$app" x86_64 "$out/ocr-distribution.json"
    python3 -B scripts/verify_backup_exclusions.py --apk "$app" --aapt2 "$ANDROID_HOME/build-tools/36.0.0/aapt2"
    "$ANDROID_HOME/build-tools/36.0.0/zipalign" -c -P 16 -v 4 "$app" > "$tmp/nova115-zipalign.txt"
    sha256sum "$app" "$testapk" > "$out/debug-apk-sha256.txt"
    analyzer="$ANDROID_HOME/cmdline-tools/22.0/bin/apkanalyzer"
    signer="$ANDROID_HOME/build-tools/36.0.0/apksigner"
    [[ "$("$analyzer" manifest application-id "$app")" == "$package" && "$("$analyzer" manifest application-id "$testapk")" == "$package.test" ]]
    [[ "$("$analyzer" manifest version-code "$app")" == 71 && "$("$analyzer" manifest version-name "$app")" == 1.7.38.7-TEST-ONLY ]]
    for apk in "$app" "$testapk"; do
      "$signer" verify --print-certs "$apk" > "$out/$(basename "$apk").debug-certs.txt"
      grep -Fq 'CN=Android Debug' "$out/$(basename "$apk").debug-certs.txt"
      "$analyzer" manifest print "$apk" > "$tmp/$(basename "$apk").xml"
      sha256sum "$tmp/$(basename "$apk").xml" >> "$out/manifest-sha256.txt"
    done
    diff <(grep 'certificate SHA-256 digest:' "$out/app-debug.apk.debug-certs.txt") <(grep 'certificate SHA-256 digest:' "$out/app-debug-androidTest.apk.debug-certs.txt")
    printf '71\n1.7.38.7-TEST-ONLY\n' > "$out/debug-version.txt"
}
guest() { adb shell "$@" | tr -d '\r'; }
offline() {
    local airplane wifi conn routes4 routes6 fw chain
    airplane=$(guest settings get global airplane_mode_on) || return 1
    wifi=$(guest cmd wifi status) || return 1
    conn=$(guest dumpsys connectivity) || return 1
    routes4=$(guest ip -4 route show default) || return 1
    routes6=$(guest ip -6 route show default) || return 1
    [[ "$airplane" == 1 && "$wifi" == *"Wifi is disabled"* ]] || return 1
    [[ "$(grep -c 'Active default network:' <<< "$conn")" == 1 ]] || return 1
    [[ "$(grep 'Active default network:' <<< "$conn")" == *"Active default network: none"* && -z "$routes4" && -z "$routes6" ]] || return 1
    for fw in iptables ip6tables; do
      chain=$(guest "$fw" -w -S OUTPUT) || return 1
      [[ "$(awk '/^-A OUTPUT / {print; exit}' <<<"$chain")" == '-A OUTPUT -j NOVA115_PREFLIGHT_NO_EGRESS' ]] || return 1
      chain=$(guest "$fw" -w -S NOVA115_PREFLIGHT_NO_EGRESS) || return 1
      [[ "$chain" == $'-N NOVA115_PREFLIGHT_NO_EGRESS\n-A NOVA115_PREFLIGHT_NO_EGRESS -o lo -j RETURN\n-A NOVA115_PREFLIGHT_NO_EGRESS -j DROP' ]] || return 1
    done
}
install_guest_fence() {
    adb root
    adb wait-for-device
    [[ "$(guest id -u)" == 0 ]]
    for fw in iptables ip6tables; do
      guest "$fw" -w -N NOVA115_PREFLIGHT_NO_EGRESS
      guest "$fw" -w -A NOVA115_PREFLIGHT_NO_EGRESS -o lo -j RETURN
      guest "$fw" -w -A NOVA115_PREFLIGHT_NO_EGRESS -j DROP
      guest "$fw" -w -I OUTPUT 1 -j NOVA115_PREFLIGHT_NO_EGRESS
    done
}
device() {
    assert_context
    cd "$prod"
    unset GH_TOKEN GITHUB_TOKEN OPENAI_API_KEY
    [[ "$(adb devices | awk 'NR>1 && NF>=2 {print $1":"$2}')" =~ ^emulator-[0-9]+:device$ ]]
    [[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 && "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" == 37 ]]
    sha256sum -c "$out/debug-apk-sha256.txt"
    install_guest_fence
    adb shell cmd connectivity airplane-mode enable
    adb shell svc wifi disable
    adb shell svc data disable
    for i in {1..15}; do if offline; then break; fi; sleep 2; done
    offline
    adb shell input keyevent KEYCODE_WAKEUP
    adb shell wm dismiss-keyguard
    adb shell settings put secure show_ime_with_hard_keyboard 1
    adb install --no-streaming -t "$app"
    adb install --no-streaming -t "$testapk"
    adb shell am instrument -w -r -e log true "$runner" > "$tmp/nova115-discovery.txt"
    cases android "$out/android-discovery.json" "$tmp/nova115-discovery.txt"
    IFS=, read -ra selected < "$tmp/nova115-focused-cases.txt"
    [[ "${#selected[@]}" -gt 0 ]]
    paths=()
    for i in "${!selected[@]}"; do
      offline
      adb shell pm clear "$package" | grep -Fx Success
      printf "Synthetic focused method: %s\n" "${selected[$i]}"
      f="$tmp/nova115-focused-$i.txt"
      adb shell am instrument -w -r -e class "${selected[$i]}" "$runner" > "$f"
      paths+=("$f")
      offline
    done
    cases focused "$out/focused-android.json" "${paths[@]}"
    sha256sum -c "$out/debug-apk-sha256.txt"
    printf 'Disposable API37 emulator with observed airplane-mode, Wi-Fi disabled, no IPv4/IPv6 default routes, first OUTPUT jump to verified guest loopback-only deny chains for both IP families; no API credentials. Not a host network namespace proof.\n' > "$out/network-scope.txt"
    adb uninstall "$package.test"
    adb uninstall "$package"
}
case "${1:-}" in
    setup) setup ;;
    build) build ;;
    device) device ;;
    cleanup)
      # Never delete external or user paths. Remove generated APK/model inputs and debug signer.
      [[ "$tmp" == "$RUNNER_TEMP" && "$tmp" != / ]]
      if [[ -d "$prod" ]]; then git -C "$root" worktree remove --force "$prod"; fi
      rm -rf -- "$inputs"
      rm -f -- "$HOME/.android/debug.keystore" "$tmp/verified-ocr-179.traineddata"
      ;;
    *) exit 2 ;;
esac
