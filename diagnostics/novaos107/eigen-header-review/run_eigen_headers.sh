#!/usr/bin/env bash
set -euo pipefail
umask 077
unset PYTHONOPTIMIZE GH_TOKEN GITHUB_TOKEN V5_ARTIFACT_TOKEN
export VCPKG_BINARY_SOURCES=clear VCPKG_DISABLE_METRICS=1 PYTHONDONTWRITEBYTECODE=1
root="${RUNNER_TEMP:?}/nova107-ort"
receipt="$RUNNER_TEMP/nova107-eigen-receipt"
[[ "$RUNNER_TEMP" == /* && "$RUNNER_TEMP" != / && ! -e "$root" && ! -e "$receipt" ]]
mkdir -p "$root/downloads" "$receipt"
export VCPKG_DOWNLOADS="$root/downloads" VCPKG_INSTALLATION_ROOT="$root/vcpkg" VCPKG_ROOT="$root/vcpkg"
ort=f217402897f40ebba457e2421bc0a4702771968e
vcpkg=b02e341c927f16d991edbd915d8ea43eac52096c
registry=a29711cc86340a43c054cd37b8bd2871332a01e9
ndk=28.0.13004108
helper="$GITHUB_WORKSPACE/diagnostics/novaos107/eigen-header-review"
cd "$root"
git init -q ort
git -C ort remote add origin https://github.com/microsoft/onnxruntime.git
git -C ort -c protocol.file.allow=never fetch --depth=1 origin "$ort"
git -C ort checkout --detach "$ort"
[[ "$(git -C ort rev-parse HEAD)" == "$ort" ]]
git init -q vcpkg
git -C vcpkg remote add origin https://github.com/microsoft/vcpkg.git
git -C vcpkg -c protocol.file.allow=never fetch --depth=1 origin "$vcpkg"
git -C vcpkg checkout --detach "$vcpkg"
[[ "$(git -C vcpkg rev-parse HEAD)" == "$vcpkg" ]]
git -C vcpkg fetch --depth=1 origin "$registry"
./vcpkg/bootstrap-vcpkg.sh -disableMetrics
printf '%s  %s\n' d76b8c880b8999ae64d9adb9c3bc8217a7e9b08644a3a60e628e9e42a47ade5f "$root/vcpkg/vcpkg" | sha256sum -c -
printf '%s  %s\n' fb2304afbb8f71650c255926732de8aa6f55f7dba9abcf3a318b741f794fd402 "$root/ort/cmake/vcpkg-ports/eigen3/portfile.cmake" | sha256sum -c -
printf '%s  %s\n' a76794c3c836e1cbc9adb3307dc3f2af6d629815642832fcb56d3172690e2129 ort/cmake/vcpkg.json 11d905868d78604f6c4ed97718b7e229c8cc5e5ea78d566ce53e2748c5fe6f1f ort/cmake/vcpkg-configuration.json | sha256sum -c -
python3 -m venv "$root/venv"
"$root/venv/bin/pip" install --only-binary=:all: cmake==3.31.6 ninja==1.11.1.4 packaging==24.2
export PATH="$root/venv/bin:$root/vcpkg:$PATH"
"$ANDROID_SDK_ROOT/cmdline-tools/latest/bin/sdkmanager" --install "ndk;$ndk" "platforms;android-34"
export ANDROID_NDK_HOME="$ANDROID_SDK_ROOT/ndk/$ndk" ANDROID_NDK_ROOT="$ANDROID_SDK_ROOT/ndk/$ndk"
grep -F "$ndk" "$ANDROID_NDK_HOME/source.properties"
printf '%s  %s\n' 315eee3085eef60d589d62c1c81d8525f31f55bf1416bc1a1abe8572a60cd372 "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" | sha256sum -c -
# Exact V8 triplets come from the pinned ORT generator, API24/static C++.
# Import the helper directly, avoiding unrelated ONNX/Python dependencies.
PYTHONPATH="$root/ort/tools/python/util" python - "$root/build" <<'PY'
from vcpkg_helpers import generate_android_triplets
import sys
generate_android_triplets(sys.argv[1],False,24)
PY
# Preserve exact registry baseline and exact overlay files. Restrict dependency
# solving to Eigen and its own host helpers: no ORT/protobuf/runtime builds.
mkdir -p "$root/eigen-manifest"
cp "$root/ort/cmake/vcpkg-configuration.json" "$root/eigen-manifest/"
cp -a "$root/ort/cmake/vcpkg-ports" "$root/eigen-manifest/"
printf '%s\n' '{"name":"novaos-eigen-header-audit","version-string":"1","dependencies":["eigen3"]}' > "$root/eigen-manifest/vcpkg.json"
for triplet in x64-android arm64-android; do
    install="$root/build/Release/vcpkg_installed"
    test ! -e "$install"
    "$root/vcpkg/vcpkg" install --triplet="$triplet" --host-triplet=x64-linux \
      --x-manifest-root="$root/eigen-manifest" --x-install-root="$install" \
      --overlay-triplets="$root/build/default" --x-buildtrees-root="$root/buildtrees"
    mv "$install" "$root/snapshot-$triplet"
    rm -rf -- "$root/buildtrees" "$root/vcpkg/packages"
done
python3 -B "$helper/eigen_headers.py" "$root" "$receipt/eigen-header-report.json"
# The only retained object is static metadata; always remove source/install/tool trees.
rm -rf -- "$root"
