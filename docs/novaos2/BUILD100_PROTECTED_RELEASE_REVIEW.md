# Build 100 protected release controls for review

The local controls draft targets NovaOS 2.1.0, version code 100 and Android API 37, for `uk.co.traynor.privategallery`. The Build 100 admission, rehearsal, signing and publication workflow jobs remain disabled. The draft adds a read-only GitHub evidence collector, a deterministic rehearsal fixture preparation command and the Build 99 → 100 selection in the existing controlled-loopback updater driver.

## Frozen inputs

| Input | Value |
| --- | --- |
| Production PR | #117, GitHub ID `5735502875` |
| Exact candidate | `2c4b3d89548a5c6376555816ba9c59f6a54907a4` |
| Exact candidate tree | `33b4c35967e53cfb64d90687d2ef42fd5616c4a8` |
| Sole parent and live main | `3b39951f9fd1c520841e2537f28225aacf13c373` |
| Dedicated v11 refs | `review/novaos100-whats-up-production-v11` and `review/novaos100-whats-up-pr-first-checks-v11` |
| Protected baseline | Build 99 release `470417188`, tag `v2.0.0`, source `d71feefd11e0d0472bb852b8b1541700c67df03c` |
| Baseline APK | Asset `837123756`, SHA-256 `9acc365f66d256ba43debf15683c3d4be240dd9cd022ed3d61c35811244c5bee` |
| Required signer | SHA-256 `94f2bfc6567f26d067d29077111cfd0ce86d38263c642ad115e43365f05b0d17` |

| Evidence | Workflow ID | Run | Attempt | Job | Artifact |
| --- | ---: | ---: | ---: | ---: | ---: |
| Focused Android 17 | 444094952 | 48327149036 | 1 | 148385269972 | 16297989008 |
| Focused prerequisite | 444094956 | 48327149000 | 1 | 148385268166 | 16297989008 from the focused run |
| Full Android 17 security | 444094956 | 48327149000 | 1 | 148448665737 | 16323986151 |
| Populated debug upgrade | 444094956 | 48327149000 | 1 | 148397935785 | 16300845183 |
| Final four and Compose seed | 444094956 | 48327149000 | 1 | 148397936029 | 16302457175 and 16300221240 |
| Prepared API 37 comparison | 444094956 | 48327149000 | 1 | 148423003561 | 16303144587 |

The evidence collector compares the exact frozen Git objects and 13 product entries, the original independently pinned opening, both GitHub refs, workflow registrations, attempt-one inventories, required successful steps, and the six archives against their pinned IDs and SHA-256 values. It verifies owning upload logs and the timestamped prerequisite before replaying the focused feature, installed-byte debug upgrade and raw full runtime reports. The APK-dependent full verifier additionally had to pass in the original hosted job with both debug APKs available. The collector repeats live inventory, PR/ref and baseline checks before returning. Its result is unsigned evidence for review. The v10 results stay historical on their original source.

## Changes required before activation

| Location | Release control to implement and verify |
| --- | --- |
| `.github/workflows/novaos-build100-protected.yml` | Introduce an explicitly authorized receipt-only rehearsal on a dedicated protected controls ref from the frozen main. Pin exact reviewed controls bytes, including workflow and action inputs. Give preflight read-only Actions, Contents and PR access. Check the exact owner event and stage and authenticated independent review records, then run the evidence collector. Repeat those checks immediately before the sole authorized signer step. Require the original signer, isolate the rehearsal package and retain only bound receipts. A separate post-merge production job must require its own owner marker and successful authentic rehearsal receipt. |
| Owner and review binding | Bind each authorized stage to the repository ID, owner GitHub ID `16270479`, original review task and report digests, exact controls commit and tree, candidate, evidence inventory, and current ref lease. Check the actual GitHub event, sender, triggering actor, exact ref and first attempt, the sole marker change on the authorized parent, and the registered current workflow and job. Retrieve the independently attributed original task through a trusted source. The Wave B offline admission schema and locally supplied JSON cannot establish these facts for PR #117. |
| Repository and signer custody | Verify restriction of the dedicated controls ref and protected environment, the ability to enforce owner authorization, and exclusive at-use access to the existing original signer. Scope key access to the reviewed signer step and exclude alternate workflow access to the credential. Legacy `release.yml` and `signed-device-test.yml` are manually disabled, but other registered workflows still reference the same secret names. GitHub reported that `main` was unprotected. Effective environment and secret configuration must be verified with authorized access before enabling signing. |
| Pre-merge protected rehearsal | Build the candidate from the frozen PR commit and the baseline-ABI test APK from the actual Build 99 source with the two reviewed generated test files. Check the toolchain, frozen source, wrapper, dependencies, test APK hash and manifest targeting before signer access. Verify original certificate, package, version, API level and release packaging, including alignment, backup exclusions and Tor/OCR distribution. Follow the populated upgrade phases below, hash actual APKs, and retain the bound receipt and witnessed phase results. |
| Merge and production signing | After the rehearsal passes, obtain explicit approval for the normal exact PR #117 merge on the frozen main. Verify the real merge actor, ordered parents and exact tree `33b4c35967e53cfb64d90687d2ef42fd5616c4a8`. Bind the production authorization to that actual main merge, original CI and rehearsal receipt. Sign and repeat the populated upgrade on the exact production bytes. Only the production job may retain the verified signing output for the publisher. |
| `.github/workflows/novaos-build100-publication.yml` | Use a separate approved publication marker tied to the exact verified signing and upgrade receipts. Stage only the APK, checksum and metadata verified against the original certificate. Recheck tag availability and provenance before publishing `v2.1.0`. Verify the live assets and exercise discovery, download verification, installation and restart from the authentic Build 99 updater. |

### Controls ref and evidence reuse

The v11 collector requires live `main` to equal the recorded PR opening base. Merging controls to main first would change that base. Prepare and review the release controls on a separate ref targeting the frozen main for the pre-merge stage. An approved rehearsal must check out PR #117 by its immutable source and use the reviewed controls only for orchestration. It must leave PR #117, both v11 refs and main at their recorded SHAs. The product merge then preserves the tested tree, and the later authenticated collector must verify the transition from the historical open PR to its actual merged state. This requires a distinct What’s Up release policy for the controls ref and post-merge proof. The older Wave B main-only rehearsal marker contract is specific to that workstream. If the approval path moves the frozen tree or changes app, test, build or protected inputs, re-evaluate eligibility under the existing security policy before using the v11 results.

## Rehearsal preparation

1. Verify the three published Build 99 assets and original certificate with `prepare_novaos_build100_rehearsal.py verify-baseline`. Obtain the Build 99 Git object and prepare the two transformations with `prepare_novaos_build100_rehearsal.py fixture` in a new private directory. Apply them only to an isolated extraction of the Build 99 source. Compile and verify the unsigned instrumentation targeting the production package. Keep the product checkout clean.
2. Recheck the owner’s separately authorized marker, reviewer provenance, exact CI evidence, baseline and signer access inside the protected invocation. Sign only the candidate and verified instrumentation with the existing production identity in an ephemeral directory. Verify exact package, version, Android level, distribution, alignment and signer before install.
3. Boot an empty disposable API 37 emulator with SELinux enforcing. Install the authentic Build 99 APK and signed fixture. Seed synthetic encrypted Primary and Hidden vault state, Guardian and Sanctuary preferences, and launcher state using the existing original-key fixture. Verify selected Nova Home across update and process restart, then restore the previous Home and verify the restored selection and restart.
4. Use the authentic Build 99 app’s updater with the existing controlled-loopback transport to serve the exact signed rehearsal APK. Require metadata validation, app-verified APK bytes, a real Android installer confirmation and installed Build 100. Verify installed bytes, encrypted data and settings, restart and downgrade rejection. Record source/tree, original certificate, baseline, candidate and instrumentation hashes, stage and owner event, CI and review identities, and raw witnesses for every required phase.
5. Retain the receipt-only rehearsal artifact with an explicit allowlist of report files. Delete the keys, APKs, emulator state and intermediate materials. Live in-app updater acceptance follows the later separate publication approval.

The fixture preparation command generates source files. A successful source generation or archived debug upgrade cannot certify the original-key emulator rehearsal. The first authorized hosted invocation still needs live workflow and signing-control verification and a successful genuine device run.

[PR #117](https://github.com/traynor1987/Private-gallery-/pull/117) · [Focused verification](https://github.com/traynor1987/Private-gallery-/actions/runs/48327149036) · [Full verification](https://github.com/traynor1987/Private-gallery-/actions/runs/48327149000) · [Build 99 release](https://github.com/traynor1987/Private-gallery-/releases/tag/v2.0.0)
