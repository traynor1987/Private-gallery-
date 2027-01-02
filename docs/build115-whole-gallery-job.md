# Build 115 whole-device background gallery index candidate
Add inside AndroidManifest application:
```xml
<activity android:name=".core.photointelligence.PhotoWholeGalleryActivity" android:exported="false" android:label="@string/app_name" />
<service android:name=".core.photointelligence.PhotoWholeGalleryJob" android:exported="false" android:permission="android.permission.BIND_JOB_SERVICE" />
```
Add to authenticated PhotoDeviceReviewHost dialog:
```kotlin
TextButton(enabled=authorityCurrent(),onClick={
    if(authorityCurrent()&&PhotoWholeGalleryActivity.launch(context){authorityCurrent()})close()
}){Text("Index whole local gallery in background")}
```
Panic exit should call PhotoWholeGalleryTask.pause(applicationContext).

Explicit Hidden entry, fresh Android device credential, fresh two-permission Android request, full READ_MEDIA_IMAGES required, explicit Start new/Resume. Physical mounted external MediaStore Images only; pending/trashed excluded. No selected-photo count cap. Image byte ceiling 16 MiB; empty/unsupported skipped; originals never changed. No vault, cloud picker, upload, network, or transfer. Background nonpersistent JobScheduler slices 32 images or ~60 seconds between inference calls, safe thermal/battery. Screen-off/lock, process death, expiry (30 minutes), or permission loss end authority. OS scheduling may delay or kill. Fresh enrollment required after loss of authority; no stale permission restoration. Current gallery version/generation and mounted volumes must exactly match or rebuild explicitly; frequent gallery changes can prevent completion. No overnight locked-device claim. Successful batches now finish without failure backoff; fresh jobs are scheduled only for a still-current lease, with a bounded delay for safe battery/thermal conditions.

Encrypted no-backup cursor and rows, separate AndroidKeyStore AES-GCM credential and unlocked-device bound key, authenticated ordinal/model pins, atomic row before cursor so crash orphans are ignored/overwritten; counts and timestamps observable in private app storage. Dedicated key deleted before files on clear or observed revocation. Permission revocation while process dead cannot be observed until an authorized UI opens without full permission. Exact byte digest verification before row promotion and at selected preview. Completed index ranking returns 20 suggestions, verified protected previews; existing foreground transfer stays separate.

Five pure policy tests staged (credential/full permission, process identity/lock/expiry/revoke, generation/volume mismatch, orphan/cursor). Local JRE lacks javac, Kotlin and Android SDK, so tests not run here. CI compilation and on-device runtime checks needed: Android partial/full grants, scheduling, credential/keystore token behavior, MediaStore order/visibility, crash recovery, lock/Panic, cleanup, search/preview. No production release claim.
