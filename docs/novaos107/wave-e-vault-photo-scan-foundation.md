# Wave E — read-only vault photo review candidate

This candidate wires each source into authenticated Hidden-workspace Gallery,
only when pinned model assets are provisioned. Hidden is separately labelled
from Device Gallery; Primary source appears only on the selected Primary Gallery
with both authorities current. Its dedicated ephemeral Primary access borrows
the already independently authenticated exact Primary key identity, never Hidden
credentials, and closes on exit, navigation, activity loss or authority expiry.
Each source requires explicit foreground scan consent. No transfer, selection,
egress, or deletion actions exist for vault results.

Source adapters authenticate original length/digest at EOF before decode, enforce
16 MiB compressed and 1,024px longest edge limits, retain exact source ID/digest/
length revisions (rechecked before preview), and wipe owned decoded buffers.
No plaintext disk/cache or persisted query/scores. Ten-thousand row cap, skipped/
truncated/early stop counts presented as partial review. Secure and panic-bound
dialogs; scope must revoke immediately. Existing Device verified transfer remains
separate.

Local Java policy evidence: 11 read-only, 25 review, 21 lifecycle assertions
passed. Android synthetic tests for actual encrypted vault originals and auth
revocation are in run 50541480312. That run predates the UI host wiring; host compile
and UI verification still required. Physical Fold, performance on large vaults,
accuracy, production packaging and distribution approval are unverified. No model
bytes or production artifact admitted by this candidate.
