#!/usr/bin/env bash
# Keep AGP's instrumentation, logcat and additional-output collection. Exclude
# APK producers and attest the exact files actually selected by the task.
set -euo pipefail
v11=refs/heads/review/novaos-build109-certified-security-v3
v111=refs/heads/review/novaos-build111-certified-security-v4
v112=refs/heads/review/novaos-build112-certified-security-v1
recovery_ref=refs/heads/diagnostic/novaos112-shard8-recovery-v1
preflight=false
if [[ "${1:-}" == --verify-task-graph ]]; then
    [[ ( "${GITHUB_REF:-}" == "$v11" || "${GITHUB_REF:-}" == "$v111" || "${GITHUB_REF:-}" == "$v112" ) && "${GITHUB_JOB:-}" == prepare && "$#" == 1 ]]
    bash scripts/verify_novaos_security_context.sh prepare
    preflight=true
    set -- connectedDebugAndroidTest --dry-run --console=plain
else
    case "${GITHUB_JOB:-}" in
        recipient_probe) bash scripts/verify_novaos_security_context.sh shard ;;
        shard|final_four|focused_comparison) bash scripts/verify_novaos_security_context.sh "$GITHUB_JOB" ;;
        *) exit 1 ;;
    esac
fi
out=app/build/full99
sha256sum --check "$out/debug-inputs.sha256"
# Build 111 recovery: AGP's preBuild still depends on the always-validating
# OCR preparation task, even with APK producers excluded. Supply the exact
# pinned model already inside the authenticated shared APK instead of a new
# network download. Keep prepareEvidence179Model and its own SHA/size checks.
if [[ "${GITHUB_REF:-}" == "$v111" || "${GITHUB_REF:-}" == "$v112" || "${GITHUB_REF:-}" == "$recovery_ref" ]]; then
    ocr_tmp=$(mktemp -d "${RUNNER_TEMP:?}/novaos111-recipient-ocr.XXXXXX")
    trap 'rm -rf -- "$ocr_tmp"' EXIT
    python3 -B scripts/novaos111_recipient_ocr.py app/build/outputs/apk/debug/app-debug.apk "$ocr_tmp/eng.traineddata"
    export EVIDENCE179_MODEL_CACHE="$ocr_tmp/eng.traineddata"
fi
args=(-x :app:packageDebug -x :app:packageDebugAndroidTest)
if [[ "${GITHUB_REF:-}" == "$v11" || "${GITHUB_REF:-}" == "$v111" || "${GITHUB_REF:-}" == "$v112" || "${GITHUB_REF:-}" == "$recovery_ref" ]]; then
    # AGP 9.3.3 still introduces compile tasks through non-APK providers.
    # Keep manifest/resource inputs available; only remove code producers.
    # The prepare job already compiled, linted and discovered these exact APKs.
    args+=(-x :app:compileDebugKotlin -x :app:compileDebugAndroidTestKotlin
           -x :app:compileDebugJavaWithJavac -x :app:compileDebugAndroidTestJavaWithJavac
           -x :app:bundleDebugClassesToCompileJar
           -Dorg.gradle.jvmargs="-Xmx4g -Dfile.encoding=UTF-8"
           -Pkotlin.compiler.execution.strategy=in-process --max-workers=2
           --init-script scripts/novaos107_connected_graph.gradle)
    # Only the authenticated disposable shard lane may exercise real reminder
    # scheduler effects in its dedicated instrumented fixture. No production flag.
    if [[ "$preflight" == false && "${GITHUB_JOB:-}" == shard ]]; then
        args+=(-Pandroid.testInstrumentationRunnerArguments.novaosSecurityDisposableReminderFixture=true)
    fi
fi
if [[ "${GITHUB_REF:-}" == "$recovery_ref" ]]; then
    # Recovery compiled the already admitted model-bearing debug pair locally.
    # Keep the same reviewed inputs in AGP's connected-test configuration.
    model="${RUNNER_TEMP:?}/nova112-shard8-model-inputs"
    [[ -d "$model/assets" && ! -L "$model/assets" && -f "$model/onnxruntime.aar" && ! -L "$model/onnxruntime.aar" ]]
    printf '%s  %s\n' 8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e "$model/onnxruntime.aar" | sha256sum -c -
    args+=("-PnovaPhotoModelApprovedAssets=$model/assets" "-PnovaPhotoOwnedRuntimeAar=$model/onnxruntime.aar")
fi
status=0
./gradlew --init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" \
    --init-script .github/scripts/novaos_security_connected.gradle \
    "${args[@]}" --no-configuration-cache -Pkotlin.incremental=false "$@" || status=$?
sha256sum --check "$out/debug-inputs.sha256"
if [[ "$preflight" == true && "$status" == 0 ]]; then
    echo "Prepared APK recipient task graph verified (dry run only)"
fi
exit "$status"
