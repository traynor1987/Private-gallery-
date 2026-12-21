# F03 durable catalogue freshness investigation (review only)

Exact integrated parent: `2ca764e2eb9ca3fb753d0710ddc171986f3008d0`. Persistent catalogue remains inactive. Original session-only offline review and all owner/key/consent/revision gates are unchanged.

## Concrete adversarial proof, not certification

The standalone host diagnostic `scripts/tests/PhotoIndexRestartGapDiagnostic.java` launches separate JVMs using only a synthetic fixed key, one synthetic item and generation 1. It writes a valid encrypted catalogue with score 0.25, updates it to score 0.75 in a fresh process, proves the latter is accepted in another cold process, then restores the old *authentic* ciphertext (not unauthenticated tampering). It probes in another cold process, restores and verifies the latest snapshot, deletes the catalogue and probes again in another cold process. All files are synthetic and removed afterwards.

Observed exact parent result (JDK21 compiler source/target 17):
- Healthy cold-process catalogue: 0.75.
- Cold-process same-generation replay: SCORE:0.25.
- Cold-process catalogue deletion: EMPTY.
- DURABLE GAP OBSERVED — persistent activation blocked.

Retained exact synthetic tests also passed: 69 catalogue, 37 typed consent, 36 record cipher assertions (142). This diagnostic is intentionally standalone and not a release-admission pass. It reports a reproduced gap or rejected challenges, rather than turning a known security limitation into a successful certification result or a permanently failing normal test.

## Existing storage and trust limitation

The protected roots, HiddenRecordStore's authenticated atomic ciphertext promotion, owner-specific key derivation, catalogue HMAC process witness, and the app's PIN/recovery/biometric key envelopes do not supply an independent durable non-rollbackable freshness source. Authenticated bytes prove integrity, not that an old authentic snapshot is latest. A generation counter/tag stored alongside the catalogue (including in encrypted preferences, noBackupFilesDir, or a second encrypted file) can be replayed or removed with the same file snapshot. A static AndroidKeyStore HMAC key over app-file metadata doesn't solve this either: previous valid tags still verify. The existing PrimaryMemoryRuntimeAnchor identifies itself as process-lifetime only. No existing independently trusted durable anchor was found in this exact source.

Android's public Keystore API supports non-exportable keys and hardware security-level inspection, but hardware-backed/StrongBox alone does not demonstrate rollback-resistant key deletion or a monotonic application storage counter. AOSP KeyMint specifically distinguishes the rollback-resistance authorization: deleted keys are irrecoverable only where this property is supported; the functionality is implemented using trusted hardware storage, not generic app data. The public KeyGenParameterSpec/KeyInfo APIs reviewed do not provide an ordinary general-purpose monotonic storage capability or a demonstrated universally supported rollback-resistance request for this application. References:
- Android KeyMint implementer reference, rollback resistance: https://source.android.com/docs/security/features/keystore/implementer-ref#rollback_resistance
- Public key generation specification: https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec
- Public key characteristics: https://developer.android.com/reference/android/security/keystore/KeyInfo
- Android Keystore and StrongBox: https://developer.android.com/privacy-and-security/keystore

## Candidate approach and must-pass gates

An independently protected per-owner rotating Keystore key/alias could be considered for a **narrower** threat model where an attacker restores ordinary app-file snapshots but not the OS/Keystore database. A replaced/deleted anchor key would differ from the key associated with previous authentic catalogue snapshots. That is not proof against full-system/keyblob rollback, and ordinary API key replacement is not established here as an atomic transaction with the encrypted catalogue. Loss of both external anchor and catalogue cannot be presumed fresh enrollment. Thus no such adapter was enabled or declared durable.

Before implementation/admission, document the precise attacker and OS assumptions, independently verify actual device-supported hardware/rollback capability (including key characteristics/attestation where applicable), and establish an external freshness source that cannot be restored with ordinary catalogue files under that threat model. Require per-owner domain separation, a distinct exact anchor for every catalogue commit including maintenance, atomic or fail-closed interrupted-promotion ordering, no fallback acceptance or silent reset after missing/corrupt/uncertain anchor, explicit authenticated enrollment/repair that never modifies originals, and safe reinitialization policy when keys or app storage are cleared. Test real-device app-file snapshots across process death and reboot, replay of the catalogue and its application-file metadata together, delete/restore, interrupted stage/anchor/promotion at each boundary, stale model/revision, lock/revocation, independent Primary/Hidden roots, backup/restore exclusion and key loss. Hardware/full-system rollback claims require independent hardware evidence and threat-appropriate tests; emulator or fake backend results are insufficient.

No device/Android SDK execution or rollback-capable hardware evidence was available in this host. No persistent index activation, storage migration, new key handling, workflow, publication, model or signing was performed. F03 remains partial and must stay disabled pending the above gates. 
