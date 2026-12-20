# Owned runtime reproduction: inactive Test Edition draft

This review branch does not activate any workflow, change release admission,
or produce a runtime/APK. The prospective app and package verification
select the exact source-owned V6 candidate instead of the publisher AAR for
release and rehearsal; the actually admitted selection remains pending. V6
run 50632685075 passed and retained metadata-only artifact 17372871454.
The 41,165,668-byte hypothetical canonical AAR SHA-256 is
`8b33e6cf5cf80192121453faa766a19b60351a20e36e00a4d68033010d9b874e`.
All exact candidate diagnostic pins are recorded in the pending template and
enforced in the verifier; they are NOT distribution admission. No binary is
committed or uploaded.

The final approved canonical runtime record must explicitly select the owned
runtime (not relabel a publisher AAR) and carry the exact SHA-256 of a final
`docs/novaos107/owned-runtime-production-pins.json`; this file is absent.
The draft expects `runtime.owned_source.kind` to be
`novaos-owned-two-abi-v6-reviewed` and
`runtime.owned_source.review_record_sha256` to bind the exact private production
pin record. This is a proposed mapping only, not an approved schema.
The template's status is still pending and the actual reviewed record is absent.
Both conditions fail closed. The workflow performs the owned-runtime gate before
setup/cache or any external input retrieval.

Before any activation, independently reconcile the actual canonical admission
schema and evidence requirements, the exact runtime AAR checksum and byte size,
the four native library checksums, runtime source/notice and redistribution
terms, the Gradle dependency and packaged-model verifier pins, V6 successful run
50632685075 artifact identity and archive digest, its exact merge report digest,
both V5 metadata archives, and the V6 reproducibility receipt for each ABI.
Review the exact parent and acquisition script digest and retain the existing
owner-only delivery and installer journey checks. Neither this draft nor a
successful diagnostic alone grants permission to sign, publish or admit.

The producer validates real admission first, downloads only exact pinned private
diagnostic metadata, removes its GitHub credentials from the source build
environment, replays the exact V6 source/tool recipe, and verifies both native
inventories against reviewed evidence. The reviewed deterministic archive
normalization runs before the final AAR bytes are compared against the exact
approved size and SHA-256 and written in mode 0600 to a fresh canonical path in
the same runner. No workflow/artifact upload is introduced by the producer.
Scratch cleanup is explicit. The separate existing draft installer-delivery
gate remains disabled and independent. The isolated V7 run 50644041509 is
not a delivery or signing workflow; it independently verifies runtime compilation
and synthetic Android inference/vault behaviour. The producer itself still
requires reviewed admission before any native or model build.

Synthetic tests exercise positive deterministic merge and fail-closed behavior
only; they are not genuine runtime evidence or a substitute for CI verification.
