#!/usr/bin/env bash
set -euo pipefail

: "${ANDROID_HOME:?Android SDK root is required}"
[[ "$ANDROID_HOME" == /* && "$ANDROID_HOME" != / ]]

package='system-images;android-37.0;google_apis;x86_64'
image="$ANDROID_HOME/system-images/android-37.0/google_apis/x86_64"
sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
test -x "$sdkmanager"
installer=("$sdkmanager")
case "$#" in
    0) ;;
    1)
        [[ "$1" == --bounded ]]
        installer=(timeout --kill-after=15s 8m "$sdkmanager")
        ;;
    *) exit 2 ;;
esac

image_ready() {
    test -f "$image/package.xml" || return
    if (($#)); then
        test -s "$image/system.img" &&
            grep -Fxq 'Pkg.Revision=8' "$image/source.properties"
    fi
}

for attempt in 1 2 3; do
    if "${installer[@]}" --install "$package" && image_ready "$@"; then
        exit 0
    else
        status=$?
    fi
    rm -rf -- "$image" "$ANDROID_HOME/.temp" "$ANDROID_HOME/temp"
    if ((attempt == 3)); then
        exit "$status"
    fi
    delay=$((15 * attempt))
    echo "Android API 37 emulator image download was incomplete (attempt $attempt). Retrying in $delay seconds."
    sleep "$delay"
done
