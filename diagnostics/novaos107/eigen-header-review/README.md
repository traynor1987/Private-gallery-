# Eigen-only source availability diagnostic — review only

The exact V8 runtime build, run 50649159461, recompiled both owned candidate
ABIs and reproduced the V6 AAR (SHA256
8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e).
Its native metadata artifact 17380758887 independently matched ZIP SHA256
c0b48a9ced0dbd985bb54491bc172a4665a4c61576cf2209f6d5de6fb70b45fe.
Both per-ABI comparison receipts verified downloaded-source/tool inventory,
native linker evidence, manifest hashes and vcpkg status exactly against V5.
V5 x86_64 artifact 17368430888 (ZIP SHA256
4495ddbfd3c8f9167916770afc82efa6d925cf73acbe2be178548e733a94b722)
and arm64-v8a artifact 17367879241 (ZIP SHA256
10d6ab92d4f6614e4b9cc3c9d5c5f374debc1802f2d4c351d48a5b1ff50f03ce)
were re-downloaded and rehashed. Their retained Ninja command inventories
each have 339 lines referencing the respective Eigen include/eigen3 path.
This is include path evidence, not proof every header is compiled.

The retained ABI status confirms eigen3 3.4.0#5/core on both ABIs. The actual
download is libeigen-eigen-1d8b82b0740839c0de7f1242a3585e3390ff5f33.tar.gz
with exact SHA256 c8adb6532fbfacd2ec1418c66404159b00c34d855bdc19cefa1f0db0e5e0aa5f;
the exact portfile's SHA512 pin is recorded in the verifier. The existing draft
source notice specifies .zip and remains unmodified/pending; a later independent
distribution review should disposition the actual tar.gz URL and digest:
https://gitlab.com/libeigen/eigen/-/archive/1d8b82b0740839c0de7f1242a3585e3390ff5f33/eigen-1d8b82b0740839c0de7f1242a3585e3390ff5f33.tar.gz

Actual V5 port ABI inventories list three .patch files, but the independently
fetched ORT override portfile (SHA256
fb2304afbb8f71650c255926732de8aa6f55f7dba9abcf3a318b741f794fd402)
does not supply PATCHES to vcpkg_from_gitlab. It modifies installed CMake
configuration, not headers, and copies headers to the conventional include
location. This is source-level evidence only.

This recipe reconstructs the actual Eigen port with exact ORT/vcpkg source
refs, registry baseline, portfile and tool hashes, generated Android API24
triplets, NDK 28.0.13004108 and CMake 3.31.6/Ninja 1.11.1.4. A narrow
manifest only selects Eigen and its required host CMake helpers, rather than
rebuilding the entire ORT or models. The previously verified per-ABI Eigen
ABI-info and installed status hashes are hard gates. The comparator hashes all
files under both installed header paths against same-relative-path exact tar
entries, never extracting upstream source. Any changed, missing duplicate or
unmapped installed file is reported with paths and hashes, not contents.
Missing or different ABI status fails closed. No binary/source artifacts,
model downloads, production signing, release or approval. Runner-local
sources, tools and installed trees are always deleted.

This is a new reconstructed header comparison tied by exact package ABI and
the V8 source/status evidence; it cannot retroactively attest the disposed V8
header files or identify every actual compiled header. Neither it nor an
unchanged result clears MPL source availability, other linked component
obligations or model distribution admission. Only a sanitized JSON receipt is
retained if the comparison completes; no source, binary or model data is
retained or published. Actual CI execution and recipient-source review remain
pending.
