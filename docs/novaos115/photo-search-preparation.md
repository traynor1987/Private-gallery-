# NovaOS 115 — Nova Photo Search preparation
Planning only, isolated from Companion 1.0. Based on Build 114 baseline b32f26dcee8fa31d223f945727e5b3dfa9ad0ae2. No product source, signing, release, provider calls or cloud photo uploads are authorized by this plan.

## Existing foundation and observed gaps
- PhotoIntelligenceReviewDialog.kt already has a lazy thumbnail grid, per-item preview, selection, transfer gates, and scan status. Retain those authorization and transfer gates; redesign the presentation, not the trust boundary.
- PhotoDeviceReviewController and PhotoVaultReviewController currently own bounded foreground sessions. Device scan iterates volumes; vault scan verifies source capability/consent and may use enrolled encrypted index. Both publish running counts and stop reasons. Existing 30-second foreground pause is not durable restart recovery.
- PhotoIndexStore uses authenticated encrypted row/catalogue bindings, generation tickets and a 256-row limit. Do not interpret that cap as full-library coverage. Keep PhotoIndexEnrollment, durable witness/key retirement, PhotoReviewPermissionScope, PhotoScanBoundary and owner-only transfer safeguards.
- The requested screenshot reference is not attached in this turn; the layout below follows the owner's textual mockup requirements, not a claimed visual match.

## Design
1. Nova Photo Search: top query field, scope selector (Device / authenticated current vault only), actionable scan status including counts and paused/resume/retry. Responsive thumbnail grid; direct tap selection, long-press optionally enters multi-select. Per-item selection tick; show selection count and Select all visible eligible results only. Explain when results are partial.
2. Full-screen swipe review of current authorised result set, with same selected state and a compact bottom action bar. No persistent plaintext thumbnail cache; leases end on lock/revoke/background as currently required. No cross-space previews.
3. Move to Vault uses the existing reviewed staged transfer, authentication, owner-specific destination eligibility, transactional commit and rollback. No irreversible default deletion or bulk cross-owner transfer. Confirm exact count/scope/destination.
4. Background scanner: separate durable encrypted checkpoint and index catalogue per source owner, permission generation, model/version and item identity/revision. Store cursor, completed/skipped/remaining status without raw photo bytes. Bounded pages and cache; a full scan cannot exceed declared limits silently. Incremental work only on new/modified items, deletion reconciliation, permission change and source replacement. Device uses supported system-authorized background access and foreground notification only if necessary. Vault scanner must pause when capability or authenticated lease ends, and resume only after a new valid lease for the exact owner. No secret persistence, no unlocking from background, no cloud uploads, no external API.
5. Resume after app minimisation, process recreation and restart by opening checkpoint only after current authority and consent checks. Cache invalidation is atomic and fail closed; stale source/model/permission checkpoints cannot reveal or migrate protected results. Preserve thermal/battery and size limits; progress truthful when paused or incomplete.

## Acceptance
- Fictional media corpus: incremental scan with additions, renames, deletions and revocation; interruption before/after atomic checkpoints; restart, resume, idempotence and exact source reconciliation.
- Device permission subsets, Primary and Hidden spaces isolated; revoke/unlock/lock mid-scan and mid-transfer; no plaintext photo/index/checkpoint, no unauthorized result or thumbnail; no network.
- Thumbnail grid, tap select, select-all visible scope, full-screen swipe review, Move to Vault confirmation and rollback; Fold cover/inner screenshot comparison with generated fixture photos, no private photos.
- Validate performance and scan progress on a realistically populated permitted corpus and prove no photo data ever enters cloud payload.
- Establish model storage admission separately. No signing, release, 114 integration or certification until explicitly ordered.

Status: PREPARED / NOT IMPLEMENTED; do not count as Companion 1.0 completion.
