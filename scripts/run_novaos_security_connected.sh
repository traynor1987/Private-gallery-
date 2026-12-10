#!/usr/bin/env bash
# Keep AGP's instrumentation, logcat and additional-output collection. Exclude
# the APK producers and attest the exact files actually selected by the task.
set -euo pipefail
case "${GITHUB_JOB:-}" in
    shard|final_four|focused_comparison) bash scripts/verify_novaos_security_context.sh "$GITHUB_JOB" ;;
    *) exit 1 ;;
esac
out=app/build/full99
sha256sum --check "$out/debug-inputs.sha256"
status=0
./gradlew --init-script "$RUNNER_TEMP/novaos100-compose-seed.gradle" \
    --init-script .github/scripts/novaos_security_connected.gradle \
    -x :app:packageDebug -x :app:packageDebugAndroidTest \
    --no-configuration-cache -Pkotlin.incremental=false "$@" || status=$?
sha256sum --check "$out/debug-inputs.sha256"
exit "$status"
