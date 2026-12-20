# Build 107 — Private Test Edition destination, inactive handoff

Status: **BLOCKED / REVIEW ONLY.** Do not activate a workflow, create a private repository, change source visibility, access or create a credential, retain an APK, or set admission to approved from this handoff.

## Current exact evidence

- Public source: `traynor1987/Private-gallery-`, repository ID `1374324372`, owner ID `16270479`. Keep it public.
- Preserved Build 106 baseline: `c043f704f42d86ba4993eef914b2c333ad1533ac`.
- Integrated feature compile product source `619f84369095a6abce5e1f0526d03fa974363d0e`, tree `0daad809db87eed863bc4b81831c24e62bcc2bc2`; successful diagnostic wrapper `0a92c1fe4ac1884e0a6bf608fe7fc61130e21c72`, run 50667957136, job 156345245979, text artifact 17382972776, SHA-256 `8f99a6c7443205a69f6c185cd2459ad6f1b7875e5b021b081569ba2f0feb39c3`. Model-free compiler/JVM and manifest verification only; no APK.
- V8 exact owned-runtime/model diagnostic run 50649159461, wrapper `ce30264194aead8f01bd90e85fa52bf37c11693e`, job 156286528856; metadata-only native artifact 17380758887, SHA-256 `c0b48a9ced0dbd985bb54491bc172a4665a4c61576cf2209f6d5de6fb70b45fe`; Android artifact 17380489789, SHA-256 `8cc94fb3a8708655d5c0eb2ee340b6aebc2c11d6fc5b65e35d0143c7b0c34ce3`. Both passed, raw binaries destroyed.
- Model-free synthetic restoration run 50645258564, 13 Android identities passed. Does not replace isolated Test Edition three-case journey.
- Reviewed private producer preparation `ca27ff96821525d18f6cc01f9e94690d3c5f9b43`; strengthened owner retention candidate `808402640c9b042d9feecaa1ce6ae8267416b0dc` (25 host tests pass). Latest feature compile source does not yet contain the full private producer dependency set. Integrate only reviewed changes into the final product candidate.
- Canonical model admission at compiled source is still pending / approval null; this handoff is not admission. Independently establish all source/notice obligations and release disposition first, bind the final candidate source/tree and reviewed pin record, and verify exact product package pins. V8 success alone does not open packaging or redistribution.

## One minimum owner setup step (not approval to release)

Create a **new private, owner-only** GitHub repository under your own account (suggested name: `NovaOS-owner-delivery`) and return its repository URL. Do not fork or change visibility of the public source. Do not supply passwords, API keys, PATs, recovery keys, backup contents, or production signing credentials. Empty repository with a README is sufficient. No collaborators or teams other than the owner; review actual repository visibility and access before accepting it. No repository has been chosen or independently verified yet.

Once the exact new repository name and numeric ID are verified, prepare a separately reviewed private wrapper. Owner's later fresh push to the exact reviewed branch is the one activation action; creating a private repo alone is neither activation nor admission. Do not change public repo or bypass the existing public-repo refusal. If a private owner-only destination cannot be verified, retain no APK. Do not use public Actions artifacts, a public release, updater, or externally shared links for Test Edition delivery.

## Private runner workflow contract

The existing public-source-specific guards must not be overridden by exporting fake `GITHUB_REPOSITORY` or `GITHUB_SHA`, nor removed. A new restricted context is required with independently reviewed exact target identity. Review and bind the following **before** any activation (no placeholder accepted):

1. Exact destination repository name + numeric ID, owner login + numeric ID, verified current private visibility and sole-owner access, exact activation branch, wrapper parent SHA/tree, exact review/activation receipt SHA-256, fresh first-attempt owner push and exact workflow path. Check immutable event identities, same destination live API result, not a fork, no force/deletion/branch-creation activation. Require repository-scoped default read-only Actions token only if necessary to inspect destination; unset before source/model execution. No PAT, production environment, paid AI or backend credentials.
2. Separate public source identity and immutable final admitted commit/tree, Build 106 ancestor and exact reviewed source delta. Initialize destination workflow checkout without persisting credentials; fetch exact public source into an independent runner-local checkout without an authentication header. Validate commit/tree, ancestor, clean checkout, no ignored or untracked app/scripts inputs. Bind source identity separately from the private wrapper SHA: they are deliberately different. Adapt every existing helper's source/runner guard by an independently reviewed shared context; retain exact source checks, no false GITHUB_* values. Bind all changed scripts/fixtures byte-for-byte; no unknown execution paths.
3. Transfer independently pinned **text-metadata archives only** into reviewed private destination source as exact byte inputs. Do not require cross-repository Actions token/PAT. The three public artifacts already exist and may be retrieved by the authorized connected account, with independent archive SHA-256 and entry-inventory review before private staging. In the private run use immutable read-only local archive inputs, no external artifact credential. The existing public acquisition helper must be adapted only for the separately verified private context; retain canonical admission *first* and the same metadata parser/entry checks. No raw models, native AAR, APK or keys transferred through source.
4. Use the exact genuine owned-runtime gate and real model admission; exact deterministic V6 merge + V8 compatibility receipts, exact native/model source reconstruction and notices. Rebuild entirely inside one disposable runner; compare the four native libraries, full merged AAR, both quantized graphs, tokenizer and exact admitted notice hashes. No fallback publisher runtime, diagnostic assets, third-party binary substitutions or model cache. No package/signing work until admission and private context both pass.
5. Pinned JDK/Gradle/API37 tools and reviewed source-build recipe; bound native/Gradle preflight from successful V8 only if exact evidence reused and separately reviewed. Private job timeout 240 minutes as prepared; V8 elapsed around 150 minutes, so do not promise immediate APK. Do not use caches for APKs, models, keys or AARs. Build only `rehearsalEdition` and matching instrumentation. Generate disposable separate test key in private scratch, prove signer differs from production, exact package `uk.co.traynor.privategallery.testedition`, code 107, version `2.6.0-Test-Edition`, non-debuggable, allowed permissions and restricted manifest, actual distinct signature, zip alignment, full package model/native verification and lint. No original production signing.
6. On disposable x86_64 API37 emulator with production package absent, exact signed APK + instrumentation: clean install, fresh PIN/recovery setup and workspace entry, synthetic encrypted portable import, both spaces re-encrypted on replacement-device simulation, credible restoration opt-ins cannot activate messaging/Guardian/Home/notifications. Exact three-method manifest:
   - `TestEditionFirstLaunchTest#freshLauncherCreatesPinOpensWorkspaceAndImportsPortableArchive`
   - `TestEditionIsolation107Test#bothSpacesReencryptMediaCollectionsNotesAndPreferencesOnReplacementDevice`
   - `TestEditionIsolation107Test#restoredOptInsCannotActivateDeviceIntegration`
   Reject skipped/duplicate identities or any missing actual result. Bind exact source, signer, both APK hashes, package model/AAR receipts and all journey receipts; no substitution after test. Synthetic only, never owner backup or personal files. Physical Fold ARM64 owner qualification remains distinct.
7. Before retention, execute tightened owner verifier from 80840264 or reviewed successor. Independently rehash every admitted asset/notice/native entry, verify exact builder and journey package receipts, actual signed APK pair and passing inventory, sole-owner private visibility and fresh activation. Keep only `NovaOS-2.6.0-Build107-Test-Edition.apk`, `SHA256SUMS`, `delivery-receipt.json` as a private artifact with seven-day retention. No instrumentation, keys, raw model or AAR, logs, backups or production outputs retained. Never upload a failure or partial artifact. Always destroy all scratch output including on failure.
8. Report private run and receipt to owner only after exact success; APK generation is not production approval; no main branch merges, release tags, publication, updater changes or production signing. Separate certification remains exact admitted source eight-shard process; later owner production signature/release approval.

## Exact text metadata for private staging (verified IDs and digests; expires on 3 Jan 2027)

| File | Public run | Artifact | SHA-256 | Size |
|---|---:|---:|---|---:|
| arm64-v8a-v5.zip | 50626463420 | 17367879241 | 10d6ab92d4f6614e4b9cc3c9d5c5f374debc1802f2d4c351d48a5b1ff50f03ce | 567207 |
| x86_64-v5.zip | 50626463420 | 17368430888 | 4495ddbfd3c8f9167916770afc82efa6d925cf73acbe2be178548e733a94b722 | 556009 |
| v6.zip | 50632685075 | 17372871454 | 078d822397ffae955639f52e82386f688873cc4f8233366137f7d1f85e09811c | 86371 |

Preserve exact ZIP bytes if transferring. Validate digest and entry allowlist; never extract arbitrary paths. Verify archive expiry before staging. Reproduce evidence under an approved diagnostic if irretrievable; do not edit pins to substitute a different artifact.

## Remaining concrete gates

- Verified owner-only private destination, no credentials required; separate exact private wrapper context implementation/test/review and one authenticated owner activation.
- Genuine distribution admission + exact reviewed admitted final integrated product source, full private producer dependencies, no null digests.
- Exact model-equipped isolated signed Test Edition run and private retention.
- Physical Fold acceptance and independent eight-shard gate are separate production requirements; no production signing/publication approved here.

This file is an inactive plan only. No executable workflow, private destination, owner authorization, credential, signed APK, or genuine model admission is created.
