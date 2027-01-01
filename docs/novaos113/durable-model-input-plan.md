# Build 113 — durable model inputs (#153)

Status: exact original artifact and metadata verified in runner-local temporary scratch. No durable storage created or model bytes uploaded. Existing exact qualification approval is limited to temporary standard qualification artifacts; do not treat it as permission to publish or permanently redistribute.

## Proposed storage contract

- Owner-controlled private, access-restricted, immutable versioned storage, with no automatic expiry. No public repository, public release, user data, credentials or paid storage by default.
- Store the exact three approved model/tokenizer files, 30 exact licence notices and source-owned runtime AAR, under a version identified by the canonical admission and runtime hashes. Preserve the separate reproducible rebuild recipe/evidence and native ABI identity. Never replace a version or accept a mutable "latest" alias.
- Before enabling a fetch path, obtain explicit owner approval for the storage origin and access/retention policy, plus independently verified distribution scope and immutable origin identifier. Record source producer and provenance separately from byte pins. Authenticate access with minimum necessary read-only runner authorization; no secrets in source, output or artifacts.
- A retrieved bundle is untrusted until exact local inventory verification, existing independent owned runtime gate, canonical source admission and origin verification pass. Never use a fallback model that changes approved bytes. On missing or tampered inputs fail closed; allow the existing reviewed reproducible rebuild as a separate explicit fallback.
- Keep packaging verification, effective manifest, signed/unsigned release gates, independent review and protected rehearsal unchanged. This is not approval to launch production certification.

## Implemented local preflight

`python3 -B scripts/photointelligence/verify_local_model_inputs.py /private/input-bundle`

Expected layout: root contains only `photointelligence/` (three exact assets plus `licenses/`) and `runtime.aar` (exact owned AAR). Exact names, regular files, sizes/digests, no extra entries or links, and all approved native library hashes required. Verified private temporary copies removed after use. Output is a local byte inventory receipt, explicitly not origin or distribution admission. The CLI requires the existing canonical reviewed runtime gate and source-pinned model admission.

Synthetic host tests exercise missing, extra, tampered, symlink and native inventory/digest rejection. The exact real admitted bundle was subsequently verified locally (see below). Actual durable retrieval must be tested in both qualification lanes and exact-source certification only after an approved storage origin exists. Until then photo search is not declared fixed.

## Exact previously admitted source retained as review evidence

- Producer run 52520375183, attempt 1; job 162488021103; wrapper 5c570b345070c69573f816d20df43357731c2229/tree 59f5b3a3f9b8827b24a44cc153bf170c18c8a776; source cc1560b8ff46787f8f60632f7d9f688c79d1099b/tree b1298f9ad8a15ab14b3e8e74686c831300d79153.
- Metadata artifact 18150049514 (6,221 bytes, SHA-256 ede32969499b28334f39a69380e0bf4db975e679d2bb012ee2ead99b4250642c); binary artifact 18151696824 (78,643,475 bytes, SHA-256 526161c3d1a198dd4014ffa9e6e1c6ca9a7e8ee9f31acc5f6c482e6ee65618e3). Both expire 5 January 2027 14:10 UTC.
- Existing unsigned packaging and formal certification independently pin the same exact producer file blob c92a9751e018ff4d7a261a27463d63e3701e2bcc, copied verbatim into build112-model-producer-pin.json. The exact original inner ZIP is 78,643,323 bytes, SHA-256 9d87bf7006cd13b20a9574604c7e0010624570d23d4377c5f83878add18a0055; 34 exact files. Original transport and producer metadata verifier restored without activation, for repeatable verification only.
- Actual metadata, outer archive, inner archive, all model/tokenizer and notice bytes, exact AAR and four native-library digests verified against canonical pins in local temporary scratch. No rebuilt or substituted model bytes. No storage/distribution admission inferred from this verification. The original producer artifact remains the existing temporary transport route.
- Proposed destination: new owner-controlled private GitHub repository `traynor1987/NovaOS-Model-Inputs` separate from owner Test Edition delivery. Creation paused for explicit owner approval; no repository exists as a result of the attempted setup. Independent permanent-retention scope, repository ID/ACL, immutable commit/tree/blob and narrow protected runner read access must still be reviewed and bound before any permanent transfer/use. Public product repo must never receive model binaries.
- Store only the original verified inner ZIP and exact reviewed text pin/provenance under immutable version; verify read-back hashes and private origin. Existing corresponding-source and complete notice obligations apply. No credentials, source checkpoints, APKs, or user data.
- No eight-shard activation, signing, publishing, paid storage or paid AI authorized by this document.
