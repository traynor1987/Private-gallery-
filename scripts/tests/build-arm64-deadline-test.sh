#!/usr/bin/env bash
# Build the existing deterministic deadline regression as a test-only Android library.
set -euo pipefail
driver=${1:?verification checkout}
root="$RUNNER_TEMP/arm64-source"
evidence=app/build/arm64-security
out=app/src/androidTest/jniLibs/arm64-v8a
ndk="$ANDROID_HOME/ndk/30.0.16248370"
mkdir -p "$evidence" "$out"
grep -Eq '^Pkg.Revision *= *30\.0\.16248370$' "$ndk/source.properties"
git init -q "$root"
git -C "$root" fetch --quiet --depth=1 https://github.com/guardianproject/tor-android.git 0340ba1609cb73e663e202a316d083803e399db4
git -C "$root" checkout -q --detach FETCH_HEAD
git -C "$root" submodule update --init --depth=1 external/tor
src="$root/external/tor"
file=src/feature/api/org_torproject_jni_TorService.c
test "$(git -C "$src" rev-parse HEAD)" = 4a522a3ca491c6c04d4a44cb006b92101c42efc1
patch=docs/novaos2/review/tor-control-connect-deadline.patch
echo "178478c153d63ff084d22ffe2dd7e23d2a7e8b610dc0530ff8732b254e247f5b  $patch" | sha256sum -c
echo "56b2ada79bc967114b4d4867153b42d742ee480bc9a771de277480a156bbeab0  $src/$file" | sha256sum -c
git -C "$src" apply "$(realpath "$patch")"
echo "6b082dbad4a46b5b7efb85db0147c09825d8414a635ccbab19b5920d7fb72050  $src/$file" | sha256sum -c
sed -n '/^#define CONTROL_CONNECT_BUDGET_NS/,/^JNIEXPORT jobject JNICALL/{ /^JNIEXPORT jobject JNICALL/!p; }' "$src/$file" > "$RUNNER_TEMP/connector.inc"
echo "e0cae14be4c68f86c8f9854e0f7edd2aabf896574c3272b51e9a65e298433065  $RUNNER_TEMP/connector.inc" | sha256sum -c
"$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android35-clang" -std=c11 -D_GNU_SOURCE -UNDEBUG -Wall -Werror -fPIC -fvisibility=hidden -shared -Wl,-z,max-page-size=16384 -I"$RUNNER_TEMP" "$driver/scripts/tests/arm64-deadline-jni.c" -o "$out/libnova99deadline.so"
"$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-unneeded "$out/libnova99deadline.so"
sha256sum "$out/libnova99deadline.so" "$driver/scripts/tests/tor-connector-deadline.c" > "$evidence/deadline-inputs.sha256"
cp "$driver/scripts/tests/Arm64TorSecurityTest.kt" app/src/androidTest/java/uk/co/traynor/privategallery/core/browser/hidden/
