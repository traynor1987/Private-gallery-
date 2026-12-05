#!/usr/bin/env bash
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_REPOSITORY:-}" == traynor1987/Private-gallery- ]]
[[ "${GITHUB_EVENT_NAME:-}" == push ]]
[[ "${GITHUB_WORKFLOW_REF:-}" == "traynor1987/Private-gallery-/.github/workflows/novaos99-full.yml@$GITHUB_REF" ]]
[[ "${GITHUB_SHA:-}" =~ ^[a-f0-9]{40}$ && "$(git rev-parse HEAD)" == "$GITHUB_SHA" ]]
case "$GITHUB_REF" in
    refs/heads/feature/novaos2-wave-a)
        [[ "$(git log -1 --format=%B)" == *'[novaos-build99-full]'* ]]
        grep -Fxq '    versionCode = 99' app/build.gradle.kts
        grep -Fxq '    versionName = "2.0.0"' app/build.gradle.kts
        ;;
    refs/heads/feature/novaos2-wave-b)
        [[ "$(git log -1 --format=%B)" == *'[novaos-wave-b-full]'* ]]
        grep -Fxq '    versionCode = 100' app/build.gradle.kts
        grep -Fxq '    versionName = "2.1.0"' app/build.gradle.kts
        integrated=4bed01a2beea7f7c0f0222440dd949262b96b29c
        git merge-base --is-ancestor "$integrated" "$GITHUB_SHA"
        git show "$integrated:app/build.gradle.kts" |
            sed -e 's/^    versionCode = 99$/    versionCode = 100/' \
                -e 's/^    versionName = "2.0.0"$/    versionName = "2.1.0"/' |
            cmp - app/build.gradle.kts
        git diff --exit-code "$integrated" "$GITHUB_SHA" -- . \
            ':(exclude,literal)app/build.gradle.kts' \
            ':(exclude,literal)app/src/main/java/uk/co/traynor/privategallery/novaos2/working/WorkingVehicleBluetooth.kt' \
            ':(exclude,literal)app/src/androidTest/java/uk/co/traynor/privategallery/novaos2/WaveBNavigationTest.kt' \
            ':(exclude,literal)app/src/test/java/uk/co/traynor/privategallery/novaos2/working/WorkingStateTest.kt' \
            ':(exclude,literal).github/workflows/novaos99-full.yml' \
            ':(exclude,literal)scripts/verify_novaos99_full_context.sh' \
            ':(exclude,literal)scripts/verify_novaos99_full_evidence.py' \
            ':(exclude,literal)scripts/verify_sanctuary_browser_scope.py' \
            ':(exclude,literal)scripts/verify_novaos_wave_b_focused.py' \
            ':(exclude,literal)scripts/run_novaos_wave_b_debug_upgrade.sh'
        ;;
    *)
        exit 1
        ;;
esac
