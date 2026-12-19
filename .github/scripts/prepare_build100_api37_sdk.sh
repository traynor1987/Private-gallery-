#!/usr/bin/env bash
# Install the Build 100 debug toolchain using only SDK Manager's official stable packages.
set -euo pipefail

: "${ANDROID_HOME:?Android SDK root is required}" "${RUNNER_TEMP:?Runner temp is required}"
[[ "$ANDROID_HOME" == /* && "$RUNNER_TEMP" == /* ]]
sdk=$(realpath -e -- "$ANDROID_HOME")
runner_temp=$(realpath -e -- "$RUNNER_TEMP")
[[ "$sdk" != / && "$runner_temp" != / && "$sdk" != "$runner_temp" ]]
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]

preview=false
release_preview=false
case "${1:-}" in
    '') [[ "$#" == 0 ]] ;;
    --focused-preview) [[ "$#" == 1 ]]; preview=true ;;
    --release-preview) [[ "$#" == 1 ]]; release_preview=true ;;
    *) exit 2 ;;
esac

install_packages() {
    local manager=$1 deadline=$2 attempt status
    shift 2
    for attempt in 1 2 3; do
        if timeout --kill-after=10s "$deadline" "$manager" --install --channel=0 "$@"; then
            return 0
        else
            status=$?
        fi
        printf 'SDK Manager install failed (attempt %s, exit %s): %s\n' "$attempt" "$status" "$*" >&2
        if ((attempt == 3)); then
            return "$status"
        fi
        # These are SDK Manager work areas on this disposable runner. Keep installed
        # packages, manifests and the SDK selection unchanged.
        rm -rf -- "$sdk/.temp" "$sdk/temp"
        if [[ "$preview" == true && "$*" == emulator && -d "$sdk/emulator" ]] &&
            ! python3 -c 'import sys, xml.etree.ElementTree as ET; ET.parse(sys.argv[1])' "$sdk/emulator/package.xml" 2>/dev/null; then
            # SDK Manager installs into emulator-2 if the timed-out tree is still present.
            local incomplete
            incomplete=$(mktemp -d "$runner_temp/api37-incomplete-emulator.XXXXXXXX")
            mv -- "$sdk/emulator" "$incomplete/emulator"
        fi
        sleep "$((15 * attempt))"
    done
}

latest="$sdk/cmdline-tools/latest"
pinned="$sdk/cmdline-tools/22.0"
test -x "$latest/bin/sdkmanager"
install_packages "$latest/bin/sdkmanager" 3m 'cmdline-tools;22.0'
test -x "$pinned/bin/sdkmanager"
test -s "$pinned/package.xml"
if ! [[ "$latest" -ef "$pinned" ]]; then
    backup=$(mktemp -d "$runner_temp/api37-cmdline-tools.XXXXXXXX")
    mv -- "$latest" "$backup/latest"
    ln -s -- "$pinned" "$latest"
fi

if [[ "$release_preview" == true ]]; then
    install_packages "$pinned/bin/sdkmanager" 3m 'platforms;android-37.1' 'build-tools;36.0.0'
elif [[ "$preview" == true ]]; then
    install_packages "$pinned/bin/sdkmanager" 3m 'platforms;android-37.1' 'build-tools;36.0.0'
    install_packages "$pinned/bin/sdkmanager" 8m emulator
else
    install_packages "$pinned/bin/sdkmanager" 3m 'platforms;android-37.1' 'build-tools;36.0.0' 'emulator'
fi
test -s "$sdk/platforms/android-37.1/android.jar"
test -s "$sdk/platforms/android-37.1/package.xml"
test -x "$sdk/build-tools/36.0.0/aapt2"
test -s "$sdk/build-tools/36.0.0/package.xml"
if [[ "$release_preview" != true ]]; then
    test -x "$sdk/emulator/emulator"
    test -s "$sdk/emulator/package.xml"
fi
