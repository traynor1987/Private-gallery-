# Explicit device-only selected-photo index with encrypted restart-resume
Base 3bc41567a5a423b991b379d33c0462984fc8cec9. This is a bounded selected-photo
flow, not broad unattended indexing or an automatic background service. Vault
keys and the existing permanent Device gate are unchanged.

Authenticated Hidden entry opens a nonexported FLAG_SECURE Activity, requiring
a fresh Android device credential, strict local-only framework picker selection
(up to 16 images, 16 MiB each), exact explicit temporary read grants, and explicit
Start new or Resume. A fresh credential also permits clearing without selecting
originals. No persisted permissions are acquired or restored. Active process work
is capped at five minutes since credential, safe thermal and >=20% battery.
Android may kill or suspend it. Pause/screen-off/expiry/process death retain only
already committed encrypted progress; resume requires fresh authentication,
identical new exact picker selection, current byte identity, model identity.

Checkpoint: independent AndroidKeyStore AES-256-GCM key, 300-second device
credential authorization and unlocked-device requirement; dedicated no-backup
directory; Android AtomicFile per ordinal; authenticated marker binding exact
sorted picker selection and model/tokenizer pins; row AAD adds ordinal and exact
SHA-256 of original. Each new row is re-read and re-hashed before writing, and
ciphertext is read back after promotion. Resume opens model assets with existing
hash verification, authenticates marker, verifies every cached row against
current exact original bytes twice, restores encrypted process-local index,
and processes missing rows. No plaintext URI, selection list, original, photo
digest, prompts, filename, key or transfer data on disk. File existence, count,
ordinals, size and timestamps remain visible within private app storage.
Search uses cached image vector plus pinned model text embedding, exact live
source revisions and foreground-only protected previews.
Known live grant loss, original read/deletion failure, changed/mismatched known
record or revision retire and cryptographically erase the checkpoint; failures
to erase are retriable and not reported as cleared. Wrong initial selection/model
marker denies reuse without clearing the previous selection's checkpoint.
Explicit Stop and clear deletes key before files; Start new independently rotates
key. Disk lock held only across bounded checkpoint I/O, never native inference,
which may return after retirement but cannot promote a result. Old ciphertext
within one key lifetime could be replayed by a privileged filesystem attacker,
but fresh owner authorization, identical selection/model/current bytes are
always checked. No automatic permission continuity claim, upload or cloud API.

Manifest inside application, coordinate shared file separately:
<activity android:name=".core.photointelligence.PhotoDeviceBackgroundActivity"
    android:exported="false" android:label="@string/app_name" />
No launcher filter, service, recents exclusion or new media permission.
Activity uses secure neutral dark Nova surface.

Local seven JVM tests passed: PhotoDeviceTemporaryIndexTest (4),
PhotoDeviceCheckpointCodecTest (3), including exact roundtrip, wrong selection,
model, ordinal, byte digest, tamper, replacement key, revocation, cloud/duplicate/
wrong-provider/no-consent, invalid/retired. Android build/runtime, credential
token and key behavior, AtomicFile crash semantics, OEM picker URI compatibility,
temporary grant after Home, lock/death/restart resume, on-device clear/revoke,
native model execution and Hidden/Panic integration remain release gates.
