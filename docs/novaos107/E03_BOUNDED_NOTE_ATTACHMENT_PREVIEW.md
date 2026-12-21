# E03 — bounded local Notes attachment preview

Base product `6ce93944aadca79ce2adb176bd0ee47f6af89f10`.

Notes now displays its existing real attachment limit (3 files, 24 KiB each)
and explains when the limit has been reached. Explicitly opening an
already-encrypted local JPEG or PNG attachment can show an in-memory
image preview. It uses only the bytes retained with the authenticated
note, not the original provider, a URI, or any download. Declared MIME
must match decoder-detected MIME; source dimensions are capped at
4096 per side and decoded preview dimensions at 512 per side. Other
formats and invalid/corrupt data do not pretend to have an available
image preview. The stored attachment is unchanged.

The preview is bound to the current exact note and attachment, existing
notebook authorization, live Space authority and resumed lifecycle; it
retires on pause, revocation, source change or dismissal. A SecureOn dialog
and disposal-owned bitmap avoid leaving the new preview in external or
lockscreen surfaces. Decrypted input bytes are wiped, and a discarded
bitmap is recycled. Existing external-copy restrictions are retained and
rechecked; attachment/picker actions also recheck current authority and
the current note/count before dispatch. This does not add image storage,
capture, provider access, or permissions.

Host Java bounds policy: 14 checks passed (temporary local copy removes
JUnit annotation only). Two Android synthetic cases are supplied:
actual JPEG/PNG-compatible bounds/MIME decoder path (PNG fixture) and
authenticated Notes UI limit/preview retirement. Android Kotlin
compilation, instrumentation and device acceptance are pending. No
production signing, publication or workflow changes.
