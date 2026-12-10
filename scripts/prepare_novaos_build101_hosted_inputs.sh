#!/usr/bin/env bash
set -euo pipefail
umask 077
root="${RUNNER_TEMP:?}/novaos101-intake"
tools="${ANDROID_HOME:?}/build-tools/36.0.0"
mode=${1:?Expected a credential-free build or signed runtime preparation mode}
[[ "$mode" == build || "$mode" == runtime ]]
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
test -s "$root/intake.json"
mapfile -t pins < <(python3 -B - <<'PY' "$root/intake.json"
import json
import sys
with open(sys.argv[1]) as stream:
    authority = json.load(stream)
print(authority["build_source"])
print(authority["tree"])
PY
)
[[ ${#pins[@]} -eq 2 && "${pins[0]}" =~ ^[a-f0-9]{40}$ && "${pins[1]}" =~ ^[a-f0-9]{40}$ ]]
source="${pins[0]}"
tree="${pins[1]}"
baseline=95390f48bd753b1b1c519fee8b002aa146bd7151
base_url=https://github.com/traynor1987/Private-gallery-/releases/download/v2.1.0
mkdir -- "$root/baseline"
for name in private-gallery-release.apk private-gallery-release.apk.sha256 private-gallery-release.metadata.json; do
    curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
        --max-time 240 --output "$root/baseline/$name" "$base_url/$name"
done
python3 -B scripts/verify_android17_sdk.py "$ANDROID_HOME" "$root/sdk.json"
python3 -B scripts/novaos_build101_upgrade.py baseline "$root/baseline" "$tools"
test "$(git rev-parse "$source^{tree}")" = "$tree"
git worktree add --detach "$root/source" "$source"
python3 -B scripts/verify_backup_exclusions.py --project "$root/source"
if [[ "$mode" == runtime ]]; then exit 0; fi
mkdir -- "$root/baseline-source"
git archive "$baseline" | tar -x -C "$root/baseline-source"
for path in gradle/wrapper/gradle-wrapper.jar gradle/wrapper/gradle-wrapper.properties; do
    cmp "$root/source/$path" "$root/baseline-source/$path"
done
python3 -B scripts/novaos_build101_upgrade.py fixture . "$root/baseline-source"
init="$RUNNER_TEMP/novaos100-compose-seed.gradle"
test -s "$init"
(
    cd "$root/baseline-source"
    bash .github/scripts/retry_gradle_plugin_resolution.sh --init-script "$init"
    ./gradlew --init-script "$init" assembleDebugAndroidTest --no-daemon -Pkotlin.incremental=false --console=plain
)
fixture="$root/compiled-instrumentation.apk"
install -m 0400 "$root/baseline-source/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk" "$fixture"
python3 -B scripts/novaos_build101_upgrade.py manifest "$fixture" "$tools"
sha256sum "$root/intake.json" "$fixture" > "$root/prepared.sha256"
