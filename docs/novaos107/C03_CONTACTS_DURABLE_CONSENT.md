# C03 Contacts saved local exact-search permission (Build 107)

Extends the isolated Calendar permission pattern to a separate Contacts-only route. This change builds **on the exact Contacts publication dispatcher repair** (fb56c193a29bcf50f9ba02de20f3b75b5f22eca3). The corrected Main.immediate fence remains in place.

## Scope and owner journey

- Enter Primary Workspace with existing authentication and host authority; retain Android READ_CONTACTS runtime gate.
- Enter a nonempty exact search (100 characters maximum). Existing Allow once and 15-minute foreground review are unchanged.
- Explicitly choose Always allow local exact searches. Store only the witnessed capability approval, not search terms, provider rows, phone numbers or source account identities.
- The saved binding is to the app, actual Android user/profile serial, Contacts authority/provider package and component, current APK signer(s), and the phone/filter URI read route. Missing identity disables durable access. It does not authorize another capability/provider, Hidden Space, assistant, VPS, background, writes, messages, calls or full-directory saved authority.
- On a later route opening the saved state does not query Contacts. Enter a new exact search and explicitly Use saved Always access. Each use creates one 60-second, single-dispatch token. Verify scope and proof before/after provider reads and periodically while showing results; the existing lifecycle, runtime permission, host, cancellation, single-query and Main publication gates remain. No automatically opened review.
- Revoke saved Contacts access from the active exact-search result or the review controls, even if Android permission is absent. It clears the live view before writing the restrictive record. Ambiguous witness/scope state blocks saved access rather than silently resetting it. Android permission must still be granted each use and can independently block all reads.
- Hide, lock, pause, disposal or Android permission loss retires the live query; it cannot resurrect after resuming. The saved grant persists only as local future review eligibility; each query needs new explicit owner intent.

## Ordinary app-file replay protection

Independent Contacts-only encrypted Primary preference namespace, HMAC transcript domain and AndroidKeyStore marker namespace. On an authorized fresh decision, stage a new marker/proof and verify encrypted record readback before retiring the previous key. Missing, mismatched, corrupt or overlapping marker state is fail-closed. Old allow records after a successful deny rotation cannot match the lone independent marker. No automatic cleanup, no portable backup inclusion. This protects against ordinary application-file rollback while the independent device keyring survives; it is not a hardware or whole-device rollback guarantee.

## Acceptance evidence

- NovaContactsDurableConsentTest: host witness tests (grant/reopen/identity mismatch/revoke/replay and negative controls), independently compiled/executed; three methods passing.
- NovaContactsDurableConsentAndroidTest: actual AndroidKeyStore + encrypted synthetic app-file replay, hidden/currentness and backup rejection; requires emulator/device execution.
- NovaContactReview107UiTest.savedAlwaysRequiresNewExplicitExactSearchAndCanBeRevoked: synthetic directory and synthetic authority, no device contact data or permission mutation; new explicit query, no query before owner choice, hide, new query and revocation. Existing review tests retained. Requires Android compiler and instrumentation execution.

No model, network, paid service, logging, release/signing or backup policy expansion. No claim that the wider C03 ledger or Android verification is complete.
