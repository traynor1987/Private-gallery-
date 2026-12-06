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
        # The full-depth official checkout supplies origin/main. Reuse intake's
        # exact source check before any test, independently of future receipts.
        python3 -B scripts/novaos_build100_intake.py --ci-source "$GITHUB_SHA"
        ;;
    *)
        exit 1
        ;;
esac
