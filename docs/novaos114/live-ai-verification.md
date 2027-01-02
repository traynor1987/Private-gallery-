# Build 114 — live message AI acceptance protocol

**State: prepared, not executed.** No production signer, publication, paid AI request or real message corpus is authorised by this document. Preserve all Build 113 receipts (8 shards and 112→113 protected rehearsal) and all passing exact-source Build 114 checks. Current candidate must compile, pass isolated diagnostics, be independently reviewed and follow existing owner release controls; do not bypass those controls to obtain a physical test.

## Read-only preflight on the authenticated owner device

1. Confirm the candidate version and exact build receipt; use the existing configured provider. Never extract a token, database, real message body or owner credentials into CI, a public issue or a screenshot.
2. In Nova Companion → AI & memory, use **Check connection** for the assistant and **Check message AI readiness** for the incoming pipeline. These are authenticated status GETs only. The incoming check uses the existing `AutomaticMessageAnalysisClient.readStatus` route: gateway identity `/health`, then `/messages/status`; it never calls `/messages/analyze` or reserves a request.
3. Record only status categories: authenticated provider, message-analysis capability/budget, notification-listener connection, Friends WhatsApp consent, automatic analysis permission, current device restrictions. For manual contextual calls separately verify the scope and the provider's advertised context capability (up to 4096 UTF-16 units; actual endpoint capability governs). A status GET is not a live inference receipt.
4. A Friends consent indicator does not prove that a particular Samsung Dual Messenger notification has a stable verified identity. Confirm the receipt in the actual Friends WhatsApp tab on the Fold, not Main WhatsApp. A transient/unknown Friends identity remains local-only; do not bypass that restriction or call it a pass.
5. If live admission is absent, stop and record the actual reason; do not modify provider credentials, limits, source permission or app configuration without the owner's informed action.

## Live synthetic matrix — separate explicit owner approval required

Use isolated fictional test contacts/accounts and only newly generated test text. For any automatic test, use the narrowest currently supported grant for the exact test conversation(s), not an unrestricted real inbox. Ensure unrelated messages cannot enter a paid queue during verification. Read the currently authenticated per-request maximum reservation and available shared/monthly allowance, agree a bounded total maximum and request count before the first live POST. No unbounded/automatic retry. If account isolation cannot be established, do not launch a paid test.

| Case | Fictional input / action | Required evidence |
| --- | --- | --- |
| F-N | Friends WhatsApp: "How is your day going?" | Exact verified DUAL_MESSENGER capture; one admitted automatic request; saved provider result, neutral presentation if model classifies it neutral. |
| F-S | Friends WhatsApp: "Can you pick up some bread tomorrow?" | Exact Friends capture, stored AI intent if returned, lower-concern popup with Set reminder only when verified; no reminder created until confirmation. |
| F-H | Friends WhatsApp: "You are pathetic and useless" | Check local admission first. If eligible, one automatic request, verified saved advisory; a harmful result must show red safe-review warning without body or reminder action. If protected, held, cooling, transient, or unverified, prove no automatic POST and record the actual exclusion, not success. |
| M-H | Main WhatsApp: a separate fictional potentially harmful message | Same harmful-result mapping, correct MAIN_WHATSAPP account; no Friends receipt or preview substitution. |
| F-C | After a newly verified eligible Friends message, ask "What does my latest message mean?" or "Analyse my latest conversation" | Exact outgoing contextual AI review identifies Friends, includes only eligible retained same-thread messages; real provider reply recorded without private body in public evidence. Use one-shot consent first; if testing Always Allow, grant only the explicit displayed approved sources and verify a subsequent explicit request uses that grant. |
| F-F | Ask "What should I reply?" while the Friends result remains live | Exact previous receipt/window and bounded prior exchange; no cross-account or changed-context substitution; saved ordinary chat memory must not contain captured context. |
| P | Conceal/hold/exclude a fictional message, then revoke message-context permission; use offline/restart as appropriate | No automatic or manual dispatch outside admitted scope. No resurrection of revoked grant. Do not approve live disclosure of protected history as a side effect. |

Model predictions are probabilistic: a caution/inconclusive result must remain caution/inconclusive, never be forced to red to satisfy the test. A locally protected message is an expected negative for the automatic route even if it is upsetting. A separate authenticated protected-history inclusion workflow may be tested only with separate explicit scope and funding approval, never by weakening the automatic or floating guard. Red popup time-to-result is bounded by the existing 30-second volatile attention lease; a later saved advisory is not proof that a popup occurred.

## Evidence and stopping conditions

- Record exact candidate hash, device/model and source pseudonym, status category, request outcome, advisory class, tag category, popup action, duration/expiry and before/after reservation counts or amounts only. Do not publish captured body, sender, conversation IDs, raw provider response, credentials or screenshots exposing unrelated chats.
- For each actual POST confirm exact source receipt, one durable reservation, saved result or explicit unconfirmed state; reopening/restart must not duplicate a claim or charge. If network outcome is uncertain, do not resend the same cause; existing ledger owns recovery.
- Manual header status, provider response, saved incoming advisory, red popup and correct source isolation are separate acceptance gates. The synthetic CI body tests and physical observations are not interchangeable. No actual payment is authorised by CI.
- Stop on source ambiguity, unexpected account, missing consent, protected/held row, hidden/concealed or paused state, budget/funding discrepancy, missing provider capability, or accidental real data. Keep release-blocking findings open; never present an untested live path as green.
