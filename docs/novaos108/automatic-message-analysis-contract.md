# Build 108 message-analysis contract (development only)

The new automatic-message analysis capability is separate from manual Ask Nova and
the old redacted Guardian automatic-teacher route. No existing deployment is enabled
by this source change.

- Worker: authenticated GET /messages/status and POST /messages/analyze.
  `MESSAGE_ANALYSIS_ENABLED=true` is an independent deployment opt-in; it is false by default.
- Nova Brain Python: the same two authenticated endpoints, independently gated by
  `NOVA_CLOUD_MESSAGE_ANALYSIS_APPROVED=true`. Existing production reverse proxies
  do not expose these new endpoints without a reviewed deployment change.
- Both require the existing funded, finite, unexpired provider allowance and use
  their existing atomic global paid-request identity and quota ledger.
- Canonical POST JSON keys: message, consent (literal true), request_id (canonical UUID),
  scope_id (canonical UUID), protocol_version (integer 1). No sender identity or URL.
- The response contains message_analysis_protocol=1, request_id, scope_id, source=message_prediction,
  analysis (assessment, uncertainty, patterns, summary, intents), usage_cost_micro_usd
  (nullable), provider_billing_verified=false, authenticated status and existing budget report.
- Transport rejects missing consent, unsupported scope/identity, oversized text, suspected
  credentials/contact identifiers, controls and sensitive link text. These filters are
  conservative and not comprehensive. Android must first verify that the exact message
  is actually eligible and approved for this provider/source. Protected/hidden messages,
  withheld history and other exclusions must not be sent.
- Manual /assistant/ask consent and the old Guardian route remain unchanged.
- No raw message, summary or identifiers are written to the server ledger by this route.
  The ledger contains its existing request identity and reservation state (Python also
  has owner-keyed payload digest). Prior duplicate or uncertain paid UUIDs cannot be reused.
- Model output is a bounded structured advisory, not a diagnosis, trusted safety verdict,
  reminder creation authority or protection-rule override.

Android AutomaticMessageAnalysisClient only sends after current scope, provider revisions,
expiry, source, content and backend budget checks; its caller must revalidate these and
atomically persist the request UUID and local cumulative scope bound before body write.
That durable scheduling/capture integration and encrypted result restoration remain separate
work. A transport implementation alone is not an enabled automatic background processor.

Synthetic test coverage: existing local Python HTTP test server with mocked upstream, and
Cloudflare Worker fixture with SQLite and mocked fetch. Neither tests a live paid service.
No deployment, signing or publication is authorized by this document.
