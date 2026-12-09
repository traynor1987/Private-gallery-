#!/usr/bin/env bash
# Prepare the public baseline, pristine candidate and compiled test fixture without signing.
set -euo pipefail
umask 077

root=${1:?A private intake directory is required}
[[ "$root" == "${RUNNER_TEMP:?}/novaos100-intake" && -d "$root" && ! -L "$root" ]]
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
test -s "$root/intake.json"
source=2c4b3d89548a5c6376555816ba9c59f6a54907a4
if [[ "${2:-}" == --production ]]; then
    source=$(python3 -B -c 'import json,sys; print(json.load(open(sys.argv[1]))["build_source"])' "$root/intake.json")
    [[ "$source" =~ ^[0-9a-f]{40}$ ]]
fi
tree=33b4c35967e53cfb64d90687d2ef42fd5616c4a8
baseline=d71feefd11e0d0472bb852b8b1541700c67df03c
tools="${ANDROID_HOME:?}/build-tools/36.0.0"
base_url=https://github.com/traynor1987/Private-gallery-/releases/download/v2.0.0
apk=private-gallery-release.apk

mkdir -- "$root/baseline" "$root/baseline-source"
for name in "$apk" "$apk.sha256" private-gallery-release.metadata.json; do
    curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
        --max-time 180 --output "$root/baseline/$name" "$base_url/$name"
done
python3 -B scripts/verify_android17_sdk.py "$ANDROID_HOME" "$root/sdk.json"
python3 -B scripts/prepare_novaos_build100_rehearsal.py verify-baseline "$root/baseline" "$tools" \
    > "$root/verified-baseline.json"
test "$(git rev-parse "$source^{tree}")" = "$tree"
git worktree add --detach "$root/source" "$source"
python3 -B scripts/verify_backup_exclusions.py --project "$root/source"
git archive "$baseline" | tar -x -C "$root/baseline-source"
cmp "$root/source/gradle/wrapper/gradle-wrapper.jar" "$root/baseline-source/gradle/wrapper/gradle-wrapper.jar"
cmp "$root/source/gradle/wrapper/gradle-wrapper.properties" "$root/baseline-source/gradle/wrapper/gradle-wrapper.properties"
python3 -B scripts/prepare_novaos_build100_rehearsal.py fixture . "$root/fixture-delta" > "$root/fixture-source.json"
cp -R "$root/fixture-delta/app/." "$root/baseline-source/app/"
(
    cd "$root/baseline-source"
    ./gradlew assembleDebugAndroidTest --no-daemon -Pkotlin.incremental=false --console=plain
)
fixture="$root/compiled-instrumentation.apk"
install -m 0400 "$root/baseline-source/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk" "$fixture"
"$tools/aapt" dump badging "$fixture" > "$root/fixture-badging.txt"
"$tools/aapt" dump xmltree "$fixture" AndroidManifest.xml > "$root/fixture-manifest.txt"
grep -Fq "package: name='uk.co.traynor.privategallery.test'" "$root/fixture-badging.txt"
test "$(grep -Ec '^\s*E: instrumentation\b' "$root/fixture-manifest.txt")" = 1
test "$(grep -Ec 'A: android:targetPackage\([^)]*\)="uk\.co\.traynor\.privategallery"' "$root/fixture-manifest.txt")" = 1
test "$(grep -Ec 'A: android:name\([^)]*\)="androidx\.test\.runner\.AndroidJUnitRunner"' "$root/fixture-manifest.txt")" = 1
sha256sum "$root/intake.json" "$fixture" "$root/fixture-source.json" "$root/fixture-manifest.txt" \
    > "$root/compiled-instrumentation.sha256"
