# C02 — occupied-memory observation and authenticated review preparation

Base: `d4d793f6e609c098f25d4a0d3eae839a19193871`. Development only; not qualified.

## Local storage tightening

- Authenticated encrypted preferences are now inspected before returning claim denial or refusing an initialization of occupied storage. The process watermark includes disabled/revoked data on first observation, independently of caller-supplied synthetic claims. A disabled or wrong-consent caller is not given metadata, data or inventory and no memory records are materialized for a disabled/readiness-only observation.
- Nonempty malformed storage without a valid watermark quarantines the scope for the process. Other valid observations are preserved; removing a previously observed malformed or revoked namespace cannot enable reinitialization in that process. This does not solve first-observation rollback, unreadable ciphertext before it can be identified as occupied, process restart or multiprocess rollback.
- No new persistent key, authority, network route, serialization or backup changes.

## Authenticated consent review surface — no activation

A clearly unavailable Nova memory consent information review is reachable in the actual authenticated Primary workspace (Modern Space Management and original Home settings). It uses the original live SpaceContext, refuses Hidden, rechecks before opening, is removed with retirement, uses the existing panic-aware dialog wrapper and requests a secure dialog window. It presents eligible/excluded information and blockers. Its only action is to close; there is no enable control, authority minting, consent change/storage, record access, account creation, connection or transmission. No production memory feature is advertised as available.

Persisting real consent now would be misleading and unsafe: trusted owner/device binding, durable rollback-resistant consent/generation, re-consent and recovery semantics, and an admitted authenticated server transport with retention/deletion obligations remain unresolved. This UI is not the final opt-in/reset UX and no actual records may reach the prototype.

## Tests and evidence

Host JDK 21 / Java 17 source/target, local stub of JUnit's annotation: 378 policy, 387 codec and 38 watermark assertions passed (803 total). The new malformed-presence test failed against a no-op placeholder before implementation. Added three Android storage regressions for first-observed revoked storage via read and initialize and malformed storage deletion; added two Android Compose fixtures for Primary review closure/retirement without writing the memory namespace and Hidden absence. **Android source is authored, not compiled or run here**. Exact-candidate Android compilation, integration and instrumentation required. No protected workflow, production signing, release/publication, server access or paid AI.
