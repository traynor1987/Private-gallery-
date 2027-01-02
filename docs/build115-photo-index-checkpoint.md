# Build 115 — authenticated durable photo-index checkpoint

Base: `1595b98f382c9fc554aa171ed0204af42c255090`.

The protected Primary/Hidden review already saves individual query-independent
embeddings and sensitive scores using encrypted catalogue promotion and independent
durable freshness witnesses. An interrupted review could reuse those entries but
previously displayed only per-session reuse/save counters. This change reconstructs
a bounded checkpoint after an explicitly authorized index enrollment. On a normal
review end (safe thermal state, no user stop) it observes the checkpoint again.

The checkpoint authenticates the encrypted catalogue and its independent witness,
requires an exact owner, generation, model pins and candidate identity, excludes
superseded or currently invalid revisions, and authenticates the matching inner
record. It returns only matching snapshot-entry count, eligible snapshot-entry
count, and occupied catalogue slots. The checkpoint does not store or expose row
identities, filenames, search terms, vectors, images, or a new persistent cursor.
The existing per-record ciphertext is the only durable source of checkpoint
progress. No change to its on-disk format or the 256-entry bound is required.

The UI reports checkpoint observation time and snapshot limitations separately
from actual scanned/skipped counts. A cached entry is not evidence that the
original remains readable or that a review completed. Existing indexed review
continues to verify every reused original to EOF before evaluating a query; a
checkpoint cannot be used to authorize a move, preview, review, or skip this check.
Only the existing protected, consented review publishes checkpoints; lock,
navigation, lifecycle loss, and revoked owner access retain existing retirement
behavior.

## Device and background limitations

This does not enable a background worker or resume without renewed owner
authorization. The Device Gallery source's `PhotoDeviceIndexQualification.ready()`
explicitly denies durable device indexing: no supported durable permission-episode
identity is qualified. A MediaStore volume version, item generation, size and
readable-byte fingerprint are not an Android permission grant or durable consent.
`PhotoIndexEnrollment.ownerFor(DEVICE)` denies enrollment; `PhotoInferenceSession`
denies device capture and the codec has only Primary and Hidden spaces.
`PhotoDeviceReviewHost` retires scan consent on ON_PAUSE/ON_STOP, and the device
worker is a foreground-session job rather than a WorkManager operation.

Future background indexing needs a separately reviewed Android permission-episode
and user opt-in/revocation design, a device-only keyspace and authenticated
checkpoint format, exact readable-byte verification on reuse, a cancellation and
lock authority that can lawfully survive the intended background transition,
explicit OS scheduling/thermal/battery constraints, and isolated tests across
permission changes/restarts. A saved pointer, a preference flag or existing Hidden
session is not a substitute. Protected vault indexing must never continue while
that owner's key/authority is locked.

## Verification

Locally compiled the exact-base Java dependencies and staged changes with
JDK 21's compiler module, using the existing lightweight local JUnit stub for
assertions. Ran the durable-index executable test suite (including the added
checkpoint test), enrollment probe and consent retirement executable tests.
The added fixture verifies empty/new checkpoint, independently witnessed
re-open at a fresh path (fresh process-observer simulation, not an Android process
test), revision/model mismatch, stale authority revision, wrong owner/generation,
duplicate candidates, unchanged ciphertext after checkpoint, revoked scope and
tampered ciphertext.

Android/Compose build, Android Keystore witness behavior and true process-death
UI/permission behavior still require CI and device qualification.
