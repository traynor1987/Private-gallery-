# Build 115: Device background indexing permission prerequisite

Base reference: `e72c855`. This record describes a separately staged, unintegrated **disabled candidate prototype**, not
a background scanner, a persistent index, or a new permission grant.

## Findings

The existing Device Gallery path uses `READ_MEDIA_IMAGES` /
`READ_MEDIA_VISUAL_USER_SELECTED`, `PhotoReviewPermissionScope` and a
foreground Hidden-authorized lifecycle. Android explicitly says not to persist
those permission states, since they can change through OS settings, inactivity
or background execution. Its selected-media URI access can lapse. MediaStore
volume/row generations and byte fingerprints identify a media row; they do not
identify a permission episode. Checking the same permission bit after a restart
cannot show that it remained valid in the interval. The current gate
`PhotoDeviceIndexQualification.ready()` therefore remains false;
`PhotoIndexEnrollment.ownerFor(DEVICE)` and device capture in
`PhotoInferenceSession` still deny. No production gate or vault path is changed.

A more granular alternative exists: system `MediaStore.ACTION_PICK_IMAGES`,
`image/*`, and documented `Intent.EXTRA_LOCAL_ONLY=true`. This avoids asking
for broad Gallery access and excludes cloud selection at the picker level.
Unlike ordinary selected-media permission, the system provides item-scoped
read grants. Android's documented `takePersistableUriPermission` can persist
offered read grants across reboot. Later, the app can inspect
`ContentResolver.getPersistedUriPermissions` and each exact
`UriPermission.getPersistedTime` value. Retaking a previously persisted grant
can change its timestamp. A timestamp is not cryptographic or uninterrupted
permission proof (including wall-clock collisions); exact URI and timestamp
remain only a necessary live-grant check alongside a separately authenticated,
revocable consent and exact byte identity.

## Locally staged prototype (not included in application source)

- `PhotoDevicePickerGrantProbe`: constructs a local-only framework photo-picker
  request with no alternate provider fallback; bounded selection (256, or lower
  system maximum). Observes only already-persisted read-only permissions for the
  exact chosen URI set via Android's actual permission-inventory API. It requires
  a live, explicit foreground-confirmation hook, an off-main thread and an
  unlocked Android credential-encrypted user profile; the last is not a vault
  unlock. It does not actually launch the picker, take or release permission,
  query/open a provider, decode photos, load models, or schedule work.
- `PhotoDevicePersistedGrantScope`: an in-memory exact-selection fence. It
  validates selected URI syntax, membership, unique grants, read-only mode and
  positive persisted timestamp before observation. Any observed grant loss,
  time/mode change, query fault, owner-confirmation loss or explicit close
  retires the scope irreversibly. Subsequent regrant cannot revive it. Unselected
  URI attempts do not trigger permission inventory reads. URI strings are not
  exposed in object diagnostic descriptions and are dropped on close. This
  class accepts no restored expected stamps, and no caller should construct it
  from cached selection without explicit current foreground confirmation. It
  cannot prove that inputs originated with the local-only system picker; the
  future UI host must bind the exact result to its one-time picker request.

## Remaining release gates for background execution

1. A dedicated owner-confirmed foreground flow must explain persistent grants,
   indexing while the app is not open, privacy, cancel/clear/revoke, capacity and
   scope. Bind its system-picker result to the exact originating request; never
   re-enroll broad media permission or restore an unauthenticated saved list.
   Confirm local-only behavior across real OEM builds before any file read; the
   current candidate never opens a provider.
2. Explicitly acquire only the offered read grants; recheck the inventory.
   Avoid retaking grants on restart (retaking can alter the observed timestamp).
   Account for existing grants possibly used by other features, partial-grant
   failure, and system eviction/expiry. No persistent acquisition occurs in
   this candidate.
3. Independently authenticate a device-only consent generation and revocation
   anchor, grant set and issue observations, with a distinct device-only
   Keystore keyspace; no Hidden/Primary owner or encryption key can substitute.
   Keep encrypted request/checkpoint identities out of JobScheduler extras,
   logs, notifications and plaintext preferences.
4. Verify exact currently readable bytes (length, content digest and local
   origin), permission and consent before/after read, inference and encrypted
   atomic promotion. Handle source deletion, URI reassignment, stale revisions,
   process death, and missed revocation; never infer completion from a pointer.
5. Only then introduce a nonexported device-only background job, preferably
   existing platform JobScheduler pattern (no new WorkManager dependency in
   current app). Constrain charging/non-low battery and thermal state, bounded
   batches, cancellation, user stop and consent revocation; do not request
   network, call upload APIs or cloud provider. A network-not-required job
   constraint alone does not prevent network I/O. Require real-device tests of
   permission change, full/partial denial, grant retaking/eviction, reboot,
   force-stop, cancellation between inference and commit, and lock/panic.
6. Protected vault indexing remains expressly unlocked-and-owner-authorized
   only, without any reuse of device background permission grants.

## Primary Android references

- [Partial photo and video access](https://developer.android.com/about/versions/14/changes/partial-photo-video-access):
  changing permission state, no durable permission flag, temporary URI access.
- [MediaStore.ACTION_PICK_IMAGES](https://developer.android.com/reference/android/provider/MediaStore#ACTION_PICK_IMAGES):
  system image selection; local-only extra; picker-only read semantics.
- [Photo picker](https://developer.android.com/training/data-storage/shared/photo-picker#persist-media-file-access):
  item grant persistence and 5,000 media grant limit/eviction.
- [ContentResolver.takePersistableUriPermission](https://developer.android.com/reference/android/content/ContentResolver#takePersistableUriPermission(android.net.Uri,%20int)):
  offered grant persistence across reboot and timestamp touch on retake.
- [ContentResolver.getPersistedUriPermissions](https://developer.android.com/reference/android/content/ContentResolver#getPersistedUriPermissions()):
  live persisted grant inventory.
- [UriPermission](https://developer.android.com/reference/android/content/UriPermission):
  URI, read/write mode and persistence timestamp; not an episode token.
- [JobInfo.Builder](https://developer.android.com/reference/android/app/job/JobInfo.Builder):
  charging and non-low battery constraints.

## Verification

Four local JVM prototype tests executed successfully with the JDK 21 compiler module and
existing lightweight JUnit assertions: exact set/no broadening; missing, replaced
or changed grant mode; invalid/duplicate/oversized selection, absent consent and
denial before IO; authority change during observation, query faults and
irreversible retirement. Android/Kotlin compile in CI and real OS picker/grant
lifecycle instrumentation are still required. No manifest, production callsites,
permissions, scheduling, network use, signing or publication were added.
