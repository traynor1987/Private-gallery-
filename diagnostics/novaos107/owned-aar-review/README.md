# Build 107 owned-source ONNX Runtime AAR packaging feasibility

**Internal diagnostic only. Do not distribute, sign or integrate an artifact based
on this tool.** Build 106, product pins, model admission, release packaging and
security gates are untouched.

V4 successfully built public ORT source for x86_64 but its actual native outputs
did not equal the publisher AAR. V5 (run 50626463420, immutable one-file workflow
commit cdb62a7fa3d71eee5eadaa67f8997c8a6433ec87) independently builds both ABIs and
retains **metadata only**; the source-owned local release AARs are discarded.
The V5 per-ABI metadata must be independently downloaded and rehashed before
using this helper. Future isolated source builds would have to recreate the
input AARs. Neither V5 nor this helper attest publisher equivalence.

## Prospective merge, no binary output

From this review directory, once the relevant V5 receipts really exist:

```sh
python3 -B owned_aar_inventory.py \
    --arm64-aar /tmp/fresh/source-arm64.aar \
    --arm64-evidence /tmp/independently-verified-v5-arm64-metadata.zip \
    --arm64-evidence-sha256 "$ACTUAL_ARM64_ARTIFACT_SHA256" \
    --x86-64-aar /tmp/fresh/source-x86_64.aar \
    --x86-64-evidence /tmp/independently-verified-v5-x86_64-metadata.zip \
    --x86-64-evidence-sha256 "$ACTUAL_X86_64_ARTIFACT_SHA256"
```

It requires the known V5 source/tool/ABI/wrapper/run identity, successful build
outcome, exact evidence ZIP SHA, and every normalized input AAR and Java entry
digest and length. A different outer ZIP hash is expressly reported. Only the
outer ZIP layout and classes.jar ZIP layout may differ; every entry payload
(including all Java entries) must match its own V5 inventory. It rejects unsafe,
duplicate, symlinked, signed or conflicting archive entries.

The two source AARs must agree byte-for-byte on all non-ABI entries (except
classes.jar container metadata, normalized using the exact unsigned nested entry
payloads). Only `jni/<abi>/libonnxruntime.so` and
`jni/<abi>/libonnxruntime4j_jni.so` are mandatory/allowed JNI entries. If actual V5
inventory identifies ABI-specific prefab files, supply each individually with
`--prefab-entry prefab/modules/<module>/libs/android.<abi>/<name>`, after an
independent review. No wildcard, unknown ABI, unexpected native library,
missing entry or unused allowlist entry is accepted. Prefab common headers must
be exactly equal. JNI and prefab shared libraries receive basic ELF64 ABI and
16 KiB LOAD-alignment checks; this is not an APK alignment or runtime test.

The program calculates a hypothetical deterministic merged ZIP SHA-256, size
and sorted entry inventory in memory. The canonical representation uses
ZIP_STORED, fixed 1980 timestamps and 100644 UNIX modes, and similarly normalizes
classes.jar. It outputs JSON only, **never materializes or returns the binary**.
A successful diagnostic report does not approve the candidate.

## Verification and remaining gates

```sh
python3 -B -m unittest -v test_owned_aar_inventory.py
python3 -B -O -m unittest -v test_owned_aar_inventory.py
```

20 synthetic positive/negative fixtures passed in normal and optimized Python,
using only dummy data/ELF-shaped metadata. No real AAR was retained or packaged;
no V5 result has been fabricated or inferred from passing fixtures.

A future owned-runtime proposal would need independently reviewed exact
source/rebuild and per-ABI notice and linking evidence (including NDK static
runtime archives, headers and applicable source obligations), reviewed POM and
transitive dependencies, deterministic whole-AAR and JNI digest pins across
Gradle and Python, validated extraction into the exact isolated APK, independent
Android x86_64 and physical ARM64 inference/accuracy tests, 16 KiB packaging,
full security certification, owner authorization, and updated formal
redistribution admission. None of those gates is relaxed here.
