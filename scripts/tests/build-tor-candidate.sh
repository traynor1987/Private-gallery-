#!/usr/bin/env bash
# The default is the original x86_64 candidate. An explicit ABI builds one release input.
set -euo pipefail
abi=${1:-x86_64}
case "$abi" in arm64-v8a|armeabi-v7a|x86|x86_64) ;; *) exit 2 ;; esac
root="$RUNNER_TEMP/tor-android-source"
output="$GITHUB_WORKSPACE/candidate-evidence"
mkdir -p "$output"
git rev-parse HEAD HEAD^{tree} > "$output/verification-source.txt"
upstream=0340ba1609cb73e663e202a316d083803e399db4
publisher=5fdb8dbcfe98d1b7e027e2f99bc086709870b005
ndk=30.0.16248370
echo '178478c153d63ff084d22ffe2dd7e23d2a7e8b610dc0530ff8732b254e247f5b  docs/novaos2/review/tor-control-connect-deadline.patch' | sha256sum -c
echo 'dcf18efe3cdb4707e2aae2331e17e371d67b283d94172d13178b6294107a1dee  app/src/main/java/uk/co/traynor/privategallery/core/browser/hidden/HiddenTorService.kt' | sha256sum -c
git init -q "$root"
git -C "$root" remote add origin https://github.com/guardianproject/tor-android.git
git -C "$root" fetch --quiet --depth=1 origin "$upstream"
git -C "$root" checkout -q --detach "$upstream"
git -C "$root" submodule update --init --depth=1 --jobs=4
git -C "$root" submodule status > "$output/gitlinks.txt"
if grep -Eq '^[-+U]' "$output/gitlinks.txt"; then exit 1; fi
test "$(git -C "$root/external/tor" rev-parse HEAD)" = 4a522a3ca491c6c04d4a44cb006b92101c42efc1
source_file=src/feature/api/org_torproject_jni_TorService.c
cd "$root/external/tor"
echo "56b2ada79bc967114b4d4867153b42d742ee480bc9a771de277480a156bbeab0  $source_file" | sha256sum -c
git apply --check "$GITHUB_WORKSPACE/docs/novaos2/review/tor-control-connect-deadline.patch"
git apply "$GITHUB_WORKSPACE/docs/novaos2/review/tor-control-connect-deadline.patch"
test "$(git diff --name-only)" = "$source_file"
echo "6b082dbad4a46b5b7efb85db0147c09825d8414a635ccbab19b5920d7fb72050  $source_file" | sha256sum -c
# Test the exact connector extracted from the patched, hash-verified source.
sed -n '/^#define CONTROL_CONNECT_BUDGET_NS/,/^JNIEXPORT jobject JNICALL/{ /^JNIEXPORT jobject JNICALL/!p; }' "$source_file" > "$RUNNER_TEMP/connector.inc"
cc -std=c11 -D_GNU_SOURCE -Wall -Werror -I"$RUNNER_TEMP" "$GITHUB_WORKSPACE/scripts/tests/tor-connector-deadline.c" -o "$RUNNER_TEMP/deadline-check"
"$RUNNER_TEMP/deadline-check" "$RUNNER_TEMP/deadline-socket" | tee "$output/deadline.txt"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/$ndk"
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "ndk;$ndk"
grep -Eq "^Pkg.Revision *= *$ndk$" "$ANDROID_NDK_HOME/source.properties"
sudo apt-get -q update
sudo apt-get install -qq autoconf automake autopoint gettext libtool pkg-config
cd "$root"
make -C external -f build-tools
# The external Makefile has ordered configure prerequisites. Parallelize sub-makes only.
for target in test-setup zlib-build-stamp zstd-build-stamp openssl-build-stamp libevent-build-stamp tor-build-stamp PREBUILD_SHARED_LIBRARY; do
    package_options=()
    if [[ "$abi" == x86 && "$target" == PREBUILD_SHARED_LIBRARY ]]; then
        input=external/tor/src/app/tor
        file "$input"
        # file(1) spells EM_386 as either i386 or 80386 across host releases.
        python3 -c 'import struct, sys; h = open(sys.argv[1], "rb").read(20); assert h[:6] == b"\x7fELF\x01\x01" and struct.unpack_from("<HH", h, 16) == (3, 3), h' "$input"
        package_options+=(GREP_CHECK=386)
    fi
    V=0 APP_ABI="$abi" make -C external -j"$(nproc)" "${package_options[@]}" "$target"
done
so="$root/external/lib/$abi/libtor.so"
test -s "$so"
"$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf" --dyn-syms -W "$so" | grep 'Java_org_torproject_jni_TorService_prepareFileDescriptor' > "$output/jni-export.txt"
if [[ $# -gt 0 ]]; then
    # Every release ABI gets its own fresh checkout, NDK, work directory and evidence.
    cp "$so" "$output/libtor.so"
    "${ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf" -h -l -d -W "$so" > "$output/elf.txt"
    (cd "$output" && sha256sum libtor.so > libtor.sha256)
    printf '%s\n' "abi=$abi" "upstream=$upstream" "publisher=$publisher" "tor=$(git -C external/tor rev-parse HEAD)" "ndk=$ndk" "runner=$ImageVersion" > "$output/toolchain.txt"
    exit 0
fi
url="https://raw.githubusercontent.com/guardianproject/gpmaven/$publisher/info/guardianproject/tor-android/0.4.9.14/tor-android-0.4.9.14.aar"
curl -fsSL --retry 3 "$url" -o "$RUNNER_TEMP/publisher.aar"
echo "28ff2bb6d4d42eabe57183dedd7a97fce77e8ce4b6f5af6fa03993b3ca054edd  $RUNNER_TEMP/publisher.aar" | sha256sum -c
python3 "$GITHUB_WORKSPACE/scripts/tests/tor-candidate-package.py" "$RUNNER_TEMP/publisher.aar" "$so" "$RUNNER_TEMP/tor-candidate.aar"
cd "$RUNNER_TEMP"
sha256sum tor-candidate.aar > "$output/dependency.sha256"
sha256sum "$so" | cut -d' ' -f1 > "$output/libtor-x86_64.sha256"
printf '%s\n' "upstream=$upstream" "publisher=$publisher" "ndk=$ndk" "runner=$ImageVersion" > "$output/toolchain.txt"
