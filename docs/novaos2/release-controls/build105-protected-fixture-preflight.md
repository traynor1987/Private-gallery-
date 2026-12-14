# Build 105 protected rehearsal input preflight

The offline source generator prepares the archived original-key instrumentation against published Build 104, commit `07caeb91` and tree `0f26326e`. Its Build 105 target is `448ce1aa` and tree `3f4dbfb5`.

```bash
python3 -B scripts/prepare_novaos_build105_rehearsal_fixture.py --repo . --output /path/to/new/fixture-inputs
```

The generator authenticates the archived Kotlin fixture and the Build 104 rehearsal adaptations before applying seven Build 104 → 105 version and tag substitutions. It applies the existing production-package and test-build transformations exactly. The output includes the prior protected runtime as a non-executable reference and a template of the existing in-app installer driver with one additional version mapping. The Build 104 installer and downgrade control flow is retained.

| Check | Offline outcome |
| --- | --- |
| Published Build 104 inputs | APK, checksum and metadata bytes matched their published SHA-256 values. Android build tools identified version code 104 and confirmed the original single signer, v2 signature and alignment. |
| Fixture source | SHA-256 `98d40963c74318e459a276213fbc1f992dad9a0bd19e238bc91ce10eb2a23655` |
| Transformed baseline build input | SHA-256 `59288bddec68f7a2fadcf21601fbe6bbe1f617db5d264fd2dcea1d91c7272ef8` |
| Kotlin ABI smoke compile | The fixture compiled as a class JAR against cached Build 104 application classes and API 37.1. The JAR SHA-256 is `09b9b5dc8c809bb860ebf64b1035e736c9a3f27b85c627bdbca98ef64ecc6ba6`. This check produced no instrumentation APK. |

The fixture continues to cover populated encrypted data, the launcher and selected Home, saved cover and inner layout, widget identity and footprint, updater eligibility, and state after restart. The protected runner must preserve controlled-loopback discovery using the authentic Build 104 APK, candidate download and signature verification, Android installer confirmation, package replacement and both APK hashes, and the failed downgrade retaining the exact Build 105 installation. The original runner leaves full device and signing evidence in its protected receipt.

The actual rehearsal requires a reviewed Build 105 controls revision, independent review of the exact unsigned evidence, and authenticated owner authorization for the receipt-only original-key rehearsal. It uses the established protected environment. The offline fixture output carries no authorization to access or use the key, and the original-key rehearsal and final production approval remain pending.
