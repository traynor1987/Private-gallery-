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
        if ! test -s "$image/system.img"; then
            echo "SDK Manager did not install a nonempty API 37 system image." >&2
            return 1
        fi
        # The official r08 ZIP still carries Pkg.Revision=7 in source.properties.
        # SDK Manager installs the package identity and revision from Google's catalog.
        python3 - "$image/package.xml" "$package" <<'PY'
import sys
import xml.etree.ElementTree as ET

metadata, package = sys.argv[1:]
try:
    root = ET.parse(metadata).getroot()
except (OSError, ET.ParseError):
    raise SystemExit("Invalid SDK Manager API 37 local package metadata.")
entries = root.findall("{*}localPackage")
if len(entries) != 1 or entries[0].get("path") != package:
    raise SystemExit("SDK Manager did not register the exact API 37 image package.")
revisions = entries[0].findall("{*}revision")
parts = [(node.tag.rsplit("}", 1)[-1], (node.text or "").strip())
         for node in revisions[0]] if len(revisions) == 1 else []
version = dict(parts)
if (len(version) != len(parts) or version.get("major") != "8"
    or any(part not in {"major", "minor", "micro"} for part in version)
    or version.get("minor", "0") != "0" or version.get("micro", "0") != "0"):
    raise SystemExit("SDK Manager local package must be stable API 37 image revision 8.")
PY
    fi
}

for attempt in 1 2 3; do
    if "${installer[@]}" --install "$package"; then
        if image_ready "$@"; then
            exit 0
        else
            status=$?
            echo "API 37 image readiness validation failed (attempt $attempt, exit $status)." >&2
        fi
    else
        status=$?
        echo "API 37 sdkmanager install failed (attempt $attempt, exit $status)." >&2
    fi
    rm -rf -- "$image" "$ANDROID_HOME/.temp" "$ANDROID_HOME/temp"
    if ((attempt == 3)); then
        exit "$status"
    fi
    delay=$((15 * attempt))
    echo "Android API 37 emulator image download was incomplete (attempt $attempt). Retrying in $delay seconds."
    sleep "$delay"
done
