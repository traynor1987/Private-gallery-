# Build 113 — durable model inputs (#153)

Status: local verification preparation only; no durable storage created or model bytes transferred. Existing exact qualification approval is limited to temporary standard qualification artifacts; do not treat it as permission to publish or permanently redistribute.

## Proposed storage contract

- Owner-controlled private, access-restricted, immutable versioned storage, with no automatic expiry. No public repository, public release, user data, credentials or paid storage by default.
- Store the exact three approved model/tokenizer files, 30 exact licence notices and source-owned runtime AAR, under a version identified by the canonical admission and runtime hashes. Preserve the separate reproducible rebuild recipe/evidence and native ABI identity. Never replace a version or accept a mutable "latest" alias.
- Before enabling a fetch path, obtain explicit owner approval for the storage origin and access/retention policy, plus independently verified distribution scope and immutable origin identifier. Record source producer and provenance separately from byte pins. Authenticate access with minimum necessary read-only runner authorization; no secrets in source, output or artifacts.
- A retrieved bundle is untrusted until exact local inventory verification, existing independent owned runtime gate, canonical source admission and origin verification pass. Never use a fallback model that changes approved bytes. On missing or tampered inputs fail closed; allow the existing reviewed reproducible rebuild as a separate explicit fallback.
- Keep packaging verification, effective manifest, signed/unsigned release gates, independent review and protected rehearsal unchanged. This is not approval to launch production certification.

## Implemented local preflight

`python3 -B scripts/photointelligence/verify_local_model_inputs.py /private/input-bundle`

Expected layout: root contains only `photointelligence/` (three exact assets plus `licenses/`) and `runtime.aar` (exact owned AAR). Exact names, regular files, sizes/digests, no extra entries or links, and all approved native library hashes required. Verified private temporary copies removed after use. Output is a local byte inventory receipt, explicitly not origin or distribution admission. The CLI requires the existing canonical reviewed runtime gate and source-pinned model admission.

Synthetic host tests exercise missing, extra, tampered, symlink and native inventory/digest rejection. No real admitted assets were consumed. Actual retrieval must be tested in both qualification lanes and exact-source certification only after an approved storage origin exists. Until then photo search is not declared fixed.
