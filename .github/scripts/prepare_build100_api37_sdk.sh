#!/usr/bin/env bash
# Install the Build 100 debug toolchain using only SDK Manager's official stable packages.
set -euo pipefail

: "${ANDROID_HOME:?Android SDK root is required}" "${RUNNER_TEMP:?Runner temp is required}"
[[ "$ANDROID_HOME" == /* && "$RUNNER_TEMP" == /* ]]
sdk=$(realpath -e -- "$ANDROID_HOME")
runner_temp=$(realpath -e -- "$RUNNER_TEMP")
[[ "$sdk" != / && "$runner_temp" != / && "$sdk" != "$runner_temp" ]]
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]

install_packages() {
    local manager=$1 attempt status
    shift
    for attempt in 1 2 3; do
        if timeout --kill-after=10s 3m "$manager" --install --channel=0 "$@"; then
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
        sleep "$((15 * attempt))"
    done
}

latest="$sdk/cmdline-tools/latest"
pinned="$sdk/cmdline-tools/22.0"
test -x "$latest/bin/sdkmanager"
install_packages "$latest/bin/sdkmanager" 'cmdline-tools;22.0'
test -x "$pinned/bin/sdkmanager"
test -s "$pinned/package.xml"
if ! [[ "$latest" -ef "$pinned" ]]; then
    backup=$(mktemp -d "$runner_temp/api37-cmdline-tools.XXXXXXXX")
    mv -- "$latest" "$backup/latest"
    ln -s -- "$pinned" "$latest"
fi

install_packages "$pinned/bin/sdkmanager" 'platforms;android-37.1' 'build-tools;36.0.0' 'emulator'
test -s "$sdk/platforms/android-37.1/android.jar"
test -s "$sdk/platforms/android-37.1/package.xml"
test -x "$sdk/build-tools/36.0.0/aapt2"
test -s "$sdk/build-tools/36.0.0/package.xml"
test -x "$sdk/emulator/emulator"
test -s "$sdk/emulator/package.xml"
