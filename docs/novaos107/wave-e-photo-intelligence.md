# Build 107 Wave E — offline Photo Intelligence priority lane
Owner target: 23 December 2026 (target only, functionality mandatory).
Production baseline c043f704f42d86ba4993eef914b2c333ad1533ac (Build 106 / v2.5.0).
No production signing, publication, merging, modifications to security inventory or paid AI.
This lane is independent of focused regression run 50522608868.

## Licensing and architecture decision
Use original Nova code; do not import full applications. Review sources 19 Dec 2026:
- NudeNet: https://github.com/notAI-tech/NudeNet (upstream organization reports AGPL-3.0); converted variants have conflicting licence labels. Do not bundle without actual rights/obligations decision.
- Immich: https://github.com/immich-app/immich/blob/main/LICENSE (AGPL-3.0), server ML service https://docs.immich.app/developer/architecture/. Reference architecture only, no code copying or server uploading.
- Safe Vision: https://github.com/jedzqer/safe-vision (public source, no visible licence in reviewed listing, derived NudeNet pipeline). Reference only; public source does not establish reuse rights.
- MobileCLIP2: https://huggingface.co/apple/MobileCLIP2-B/blob/main/LICENSE (research-only, explicitly excludes product development); exclude weights.
- TinyCLIP: MIT upstream model card and https://github.com/microsoft/Cream/blob/main/TinyCLIP/LICENSE, MIT ONNX export explicitly identifies source. Candidate combined int8 weights 24,281,512 bytes, exact export revision and SHA in candidate manifest. Stronger candidate if accuracy insufficient: Apache-2.0 Google SigLIP base, heavier (Xenova vision uint8 ~94 MB + text ~111 MB); check export provenance first.
- Sensitive model: Apache-2.0 Marqo nsfw-image-detection-384; community int8 export reports 6,661,897 bytes with SHA. It is not yet independently validated. FalconSAI Apache-2.0 upstream is another candidate, larger ViT and conversion required. Both sensitive and semantic models must be qualified, not automatically assumed accurate.
- ONNX Runtime Android: https://onnxruntime.ai/docs/get-started/with-java.html and mobile docs; choose pinned Android AAR after ABI/API 37 and native dependency review. CPU first, bounded thread count, NNAPI only after comparison. No cloud provider credentials.

## Functional contract
Entry is Hidden Space only, protected screen, fresh authenticated Hidden generation.
Device Gallery scan with user consent and MediaStore permissions. Primary Vault scan requires independent Primary authority; do not expose Hidden search or sensitive results in Primary UI.
Photo-only first (videos not silently counted as scanned). Source-specific immutable IDs + reliable revision; decode scaled bitmaps, EXIF-aware, clear pixels and tensors after use. No plaintext temp files, cloud requests, analytics, logs, shared cache, notifications or backups containing sensitive results. Do not infer identity, gender as fact, or age. Scores are review suggestions and uncertain results are labelled; false positives and misses are expected.
Sensitive detection is independent from semantic query ranking. Text searches and suggested categories: nudity/sensitive and images resembling the requested adult-woman category; ordinary categories remain ordinary gallery search. Semantic cosine is not calibrated probability, sensitive score not proof of nudity. Require human selection; never automatically delete. Results should support deselect, bulk select, filters and cancel. No scan progress forced completion when items unreadable or skipped.

## Transfer integration (existing verified product)
- MainActivity.kt GalleryHome already accepts onTransfer with progress. Device gallery move pipeline uses verified encrypted destinations and Android MediaStore.createDeleteRequest only after verified copies; do not reimplement deletion.
- PrimaryCopyAccess.kt already authenticates independently, validates Hidden operation, uses encrypted transfer journal, verifies each copy before trashing Primary source, handles cancellation/resume. MainActivity.transferPrimaryToHidden routes by authenticated state; hidden dialog exposes PrimaryCopyDialog. Reuse these exact authorization/storage paths and report copy-only if deletion denied.
- From Device -> chosen Primary or Hidden: use destination-specific existing transfer path, require consent and recheck authority + source revision at handoff.
- From Primary -> Hidden: require both authorities and existing transfer journal; Primary -> Primary is no-op, reject rather than duplicating. Do not silently move Primary to Recently Deleted without explicit informed confirmation. Show verified/moved/failed/copy-only counts.
- Review plan is not authority or proof of a move. Must bind live generation, resolve exact item/revision, reject changed/missing items, recheck at dispatch/commit via existing helpers, never use reviewed scores to bypass source checks. Future adapter must not retain snapshots or present after lock.

## Milestones (strict release acceptance)
1. Host-only foundation: test-first, model contract math and in-memory bounded review policy. This does not enable UI, native runtime or any destructive operations.
2. Qualify binary: immutable revision + SHA + sizes for model/tokenizer/config, notices, no external graph data or custom ops, input/output/labels parity with upstream, local synthetic smoke, CPU benchmark, license review. No model redistribution or model download on owner device until ready.
3. Implement actual runtime adapters (pixel crop/resize, tokenization, tensor shape, secure cancellation), source scan adapters (paged device photos, authorized decrypted vault thumbnails or originals), protected review UI, explicit transfer dispatch via existing paths. No fake score or mock provider in product. Model missing/corrupt must be visible and fail closed.
4. Encrypted indexes: initial version memory only; explicitly no disk persistence. If resumable index required, use existing vault-key authenticated encrypted format with per-space keys and model/version/revision invalidation; verify no plaintext caches, no backups by default, lock/logout wipe. No background private scanning in initial release.
5. Focused tests: real model smoke (synthetic benign fixtures; accuracy with appropriately licensed private owner-controlled fixtures), airplane mode, missing/corrupt model, permission denied/revoked, cancellation/lock during scan and review, changed-media revision, incorrect matches, duplicate selection, transfer failure, denied Android deletion, resumed interrupted transfer, thousands of items, cover/inner Fold, source verified present/absent correctly. User must confirm real-device accuracy and transfer behaviour before release, not defer to 108.
6. Preserve existing eight-shard certification and protected rehearsal for final integrated candidate; no production actions without owner approval.

## Current evidence
Host RED->GREEN tests against Java 17 source/target with local Java 21 compiler module: review selection (25 assertions), candidate math (21 assertions). The compiler emits a system-modules-path warning because the host has JRE without Java 17 ct.sym. Neither Android compilation nor inference proved. No downloaded weights, no model licenses bundled, no actual scan, no vault transfer performed. Functional release gate remains open. No production candidate promotion.

Model-binary diagnostic helper (host): verifies supplied files against both published candidate SHA-256 pins and lengths, rejects symlinks, truncation and changed bytes, emits byte-match-only, never a release receipt. Four synthetic tests pass; no actual weights present. The next diagnostic must obtain model assets only (no owner images), pin the remaining source revisions, inspect ONNX graph and benchmark real CPU inference before adding native runtime/dependencies.
