# Build 114 — Companion contextual AI is the priority (#159)
Base: exact merged Build 113 `2b6e0e8a4d68f2b69443f93846c271cd0a8cd25d`, certified tree `29cda9f4fa685f9a3411fb7c51c04c6de0e3140f`. No change to Build 113 release candidate or protected controls from this branch. Build 114 development is independent of release signing/publication.

## Observed failure
- CompanionChat.send routes recognized message intents into queryLocal and returns; sendNonLocal constructs provider payload only from current question and prior same-provider cloud exchanges.
- CompanionLocalData.latestMessage is a transient safe local preview with explicit non-cloud policy; do not repurpose that local grant as cloud authority.
- CompanionCloudConsent and its per-request review are independent of local access; persistent opt-in must be a distinct purpose-specific message-context scope.
- GuardianCapture's automatic analysis scheduler and CompanionIncomingSignal persisted-result lane are separate from manual contextual conversation. Preserve those paths and verify coverage end-to-end, rather than treating a saved tag or popup as proof of chat AI.

## Implementation order (tests first)
1. Define a purpose-bound contextual message request and explicit scope (provider identity, account/space, capture generation, permitted sources/contacts, bounded history, approval revision, expiry, budget). Default deny; Hidden Space excluded; no messages while locked. Use an independent context reader, not CompanionLocalData's preview strings. Preserve source IDs and untrusted-content boundary. No arbitrary screen scraping.
2. Integrate retrieval into the actual Companion request route. An eligible question must use real provider transport with approved question + minimum relevant message context, and return its response. Choose a visible per-request review or consciously configured recurring consent for that exact scoped provider use; support revocation, changed settings and lock at read, dispatch, and response. No implicit cloud consent from local scopes; no paid testing without owner authorization.
3. Connect proactive popups to automatic eligible provider results; distinguish pending/unavailable/excluded/offline, preserve redaction of harmful text, and show shopping reminder suggestion versus ordinary message versus protected warning. Existing saved analyses are authoritative only for their proper scope.
4. Keep local/offline fallback useful and explicitly labelled. Persist analysis and appropriate conversational context encrypted and purpose-bound; no duplicate requests or charges; retain budget ceiling enforcement. Require exact user confirmation for reminders or other writes.

## Acceptance gate
Synthetic, distinct per-source messages through supported capture routes, then transport-boundary recording provider tests:
- Latest message question and free-form paraphrase, contextual follow-up, contact/history question: assert provider actually receives the correct minimum authorized source rows and returns a non-canned test response derived from a unique message nonce.
- SMS, Main WhatsApp, Friends WhatsApp, Messenger each isolated. Negative cases: wrong contact/app/account, hidden or excluded message, lock/revoke/delete/pause/provider switch between selection and dispatch/response, consent expiration, budget exceeded, offline, retry, no duplicate billing or stale data. No unauthorized bytes in prompt/log/memory/UI. 
- Incoming synthetic shopping/ordinary/harmful messages while What's Up is closed: verify eligible analysis dispatch, actual persisted result and popup actions; harmful raw preview not shown. Prompt content untrusted; no action because of a message's instruction. Reminder suggestion only; explicit confirmation creates durable reminder.
- Test actual inside/outside Companion UI path on Fold emulator and physical owner Fold, with provider test double then separately authorized live provider test. Prove the live response and permission flow; do not classify a local parser as AI. Record unverified device/provider paths as pending, never inferred from compile/security passes.
- Preserve security and performance, existing encryption/consent/Hidden Space boundaries, eight-shard certification. No new features unrelated to Companion; no production signing or publishing of 114 until its separate approval.

Status: requirement and test contract prepared; implementation and actual transport-boundary tests not yet run. Build 113 remains a distinct release awaiting final authorization.
