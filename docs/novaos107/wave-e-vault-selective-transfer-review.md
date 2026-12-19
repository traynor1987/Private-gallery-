# Wave E selective vault photo transfer — security review (not enabled)

Reviewed source: 022cc73742d036170b831ea92f6c7197a6e5288b.

Device photos have an explicit reviewed source revision and consent, verified
encrypted copy-before-delete, current authority gate, and Android original
deletion approval. The corrected checked-exception gate passed receipt 50541321911.
Primary and Hidden vault photo review sources, UI and controller are intentionally
read-only: no selection or transfer callback, no egress, and no original mutation.
Separate Primary authentication remains mandatory for the Primary source.

The older general vault transfer paths are not safe adapters for handing AI
review selections directly to transfer:
- PrimaryCopyAccess.transfer accepts IDs and creates a journal, then reads an
  authenticated current original; HiddenRestoreAccess.transfer similarly creates
  a journal from IDs for HIDDEN_TO_PRIMARY and has a separate phone export path.
- Both resumable paths can load a source again by ID. Source copy/verification and
  trashVerifiedSource authenticate original data and compare its current metadata,
  but neither proves it is the same revision selected by an earlier model review.
- Initial HiddenRestoreAccess transfer does not expose a caller cancellation
  parameter; its recorded path uses cancellation at boundaries, but source reads
  and destination import use the existing access-active check. Simply passing
  the review's selection IDs or a one-time preflight could admit a changed source,
  persist ambiguous resumable work, or let an old confirmation affect a new scope.

## Required new admission before any vault-photo selective copy/move

1. Exactly one authenticated source/destination direction, exact session/epoch
   identities, explicit owner confirmation and explicit copy-or-move intent;
   never default to move or enable device/phone egress from vault review.
2. A frozen selection of IDs with immutable content digest/length and authenticated
   source revision (including nonce or equivalent metadata identity), checked
   atomically against the original before copying. Metadata/provenance and
   vaultOnly restrictions must remain unchanged.
3. An encrypted durable journal schema carrying the exact selected revisions and
   direction. An older ID-only record cannot inherit new review authority. A new
   or resumed attempt must require current scope, exact source revision and explicit
   fresh confirmation; journal recovery must not silently run an AI-selected move.
4. Check cancellation and current authority during authenticated streaming, before
   committing destination, after verifying encrypted destination, and atomically
   before recoverable source trash. On any change keep originals, report partial
   results, preserve recoverable receipts. Correctly handle existing destinations
   bound to the same exact receipt, not merely equal bytes or reused identifiers.
5. Focused synthetic encrypted-vault tests: alteration after selection/before
   source open, between encrypted verification and removal, separate Primary auth
   expiration/reauth, Hidden lock/panic/navigation, cancellation mid-stream, exact
   journal migration/resume, duplicates/provenance restrictions, copy-only and
   denied removal. Require zero failures/errors/skips plus physical Fold gates.
6. Keep the existing general transfer behavior and security controls intact;
   photo-specific authorization is not a global policy override.

Until those controls are implemented and independently verified, the Hidden and
Primary source host remain read-only. No transfer UI or file egress is enabled by
this review. No additional CI run or model distribution was requested.
