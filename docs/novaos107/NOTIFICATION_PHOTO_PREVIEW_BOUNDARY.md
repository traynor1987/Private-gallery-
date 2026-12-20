# D03 notification photo preview — exact-source boundary review, not implementation

Development candidate examined: `5969120d851281e03c522ec1a456251678440cae`. No notification capture or delivery code is changed. There is no safe, demonstrated general photo thumbnail transport from WhatsApp notifications under the owner's local-only/no-image-storage constraints at this checkpoint. This is an explicit remaining D03 requirement, not a completed feature or a release waiver.

## Findings from the current candidate

- `GuardianNotificationListener.kt` (guardianCaptureEntries, guardianWhatsAppNotificationEvent) converts incoming MessagingStyle entries to `GuardianCaptureEntry(time, sender, text, displayName)`. `GuardianCaptureStore.kt` retains the encrypted text event and row state, not an authenticated per-message attachment identity, MIME, URI, or bytes. A changed attachment with the same caption and sender/timestamp is not distinguished by the text event equality check. A notification-level picture, large icon or inferred "Photo" label cannot establish which exact message supplied image content.
- `GuardianNotificationListener.dismissStoredWhatsApp` checks the active original, trusted package/UID/profile and durable capture before requesting cancellation, and posts replacement only after confirmed removal. Its existing checks cannot establish attachment provenance, and the active original or its temporary URI grant can disappear after cancellation. Preserve that removal policy; do not retain or extend a grant for thumbnail retrieval.
- A standard MessagingStyle message attachment's data URI is only a reference, not proof of already-local immutable image bytes. Even a `content://` URI whose provider UID/package matches the trusted source app can execute provider-side I/O; Nova cannot assert that the provider will not fetch the content remotely. Do not call a content resolver or decode an attachment from that reference until a separate, verified local-only source contract exists. Network isolation tests alone would not turn an uninstrumented provider into a guaranteed local-only transport in normal connected use.
- `GuardianSafeNotifications.whatsUpPreview` and `centreWhatsUpPreviews` recompute text preview eligibility from current encrypted rules, strongest-repost decisions, profile/account aliases, concealment, consent, low-risk status and pause policy. `NovaNotificationCentre.kt` exposes only existing safe text strings, not a freshly authenticated What's Up per-image reader. A low-risk *caption* is not a low-risk *image*. Do not attach the raw image or thumbnail to Android Notification extras, BigPictureStyle, large icons, public versions, history, cache, backups or diagnostics; OS notification retention is outside Nova's control.

## Narrow future implementation, only after admission

An explicit owner-confirmed manual view inside the existing authenticated What's Up reader is the safest first target, not an automatic Android lock-screen or Nova Notification Centre thumbnail. Start with a verified personal Main WhatsApp direct message only. Group, summary, secret, partial, uncertain, concealed, held, ambiguous, cross-profile, Dual Messenger, Messenger and SMS cases remain denied until independently reviewed.

1. Bind an exact fresh active notification, package/op-package/UID, profile, account, stable direct sender, single incoming message, source timestamp, encrypted row ID, and precise attachment identity. Match the current row and current active notification before and after owner confirmation; reject same-caption changed attachments, duplicates, stale grants and all mismatches. Revalidate current consent, authenticated reader authority, current READY/LOW_RISK row, no concealment, no hold/pause, and no Sanctuary, lock or driving/protected mode. Metadata must not confer read permission.
2. Require an independently demonstrated source-owned, already-local bounded image payload transport. The current MessagingStyle URI reference and notification-level artwork fail this requirement. Do not dereference a content URI merely because its authority/package/UID appears trustworthy. Reject HTTP/file/network/remote icons and any unverified transport. Do not change application network permissions or use a provider as a remote-fetch workaround.
3. Only if a proven local transport is available, enforce byte and dimension limits before decoding, exact MIME/header validation, bounded pixel count, small thumbnail output, no full-size exposure, no URI/byte/hash/image retention, no image in logs or diagnostics, and no network or AI provider upload. Render ephemeral output only in the authenticated protected UI after explicit per-image confirmation and revalidation. Clear/discard bytes, bitmap and UI on lock, mode/consent change, source revision, authority expiry, navigation, cancellation and process teardown.
4. Retain the existing safe text notifications if proof is missing. Do not infer missing image bytes from a caption, substitute an avatar, create a fake photo preview, relax removal/retention policy, or persist an attachment just to survive original notification dismissal.

## Verification performed

Re-fetched the earlier review-only metadata experiment `621b35f770dc33f210d74af297b3df741e0d9237`, `docs/novaos2/experiments/photo-preview/TestRun.java`; verified exact Git blob `e6d477e29a167d3cc49abdc62ea4bc3c779d66b7`. Standalone Java 21 host compiler and synthetic main ran all **4 metadata-only policy tests successfully**:

- exactFreshOwnerApprovedSourceIsOnlyCandidate
- unknownOrCrossProfileProviderAndUnboundedMimeAreDenied
- ambiguousMessagesAndIncompleteCaptureNeverQualify
- metadataNeverAuthorizesUnboundedImageDecoding

No image was read, generated, transferred or decoded. The old policy is an experiment only and its positive metadata result does not establish a local-only transport. Its source/tests are not merged into the application. No Android/device test, successful attachment access, image classification, or physical Samsung/Fold preview is claimed.

## Required before implementation

- Synthetic source fixture proving one genuine message-to-attachment identity, changed image/same-caption rejection, duplicate/repost and source-profile denial.
- Guaranteed no-read behavior for metadata-only sources, ambiguous extras, unproven provider transport, network URI and missing/expired grants; prove any newly selected transport is already local, bounded and does not ask another provider to fetch content.
- End-to-end disposable Android synthetic test showing valid manually confirmed preview, rejected invalid/oversize/malformed images, reader authentication, and immediate retirement on lock/Sanctuary/Driving/conceal/pause/source or permission changes. Verify no image/URI/hash enters notification extras, archive, backup, files, logs or cloud requests.
- Physical owner acceptance on the Fold for original notification lifetime and URI grant behavior, source/profile accuracy, and protected viewer lifecycle using fictional/owner-authorized non-sensitive image fixtures only. No physical result is inferred from metadata tests.

No production code, manifest, Gradle dependency, permission, workflow, admission record or existing approval is modified. Keep the source repository public; no actual owner media in public CI.
