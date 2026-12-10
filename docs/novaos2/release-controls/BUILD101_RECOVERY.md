# Build 101 release recovery

## Before rehearsal

Install the exact reviewed controls commit on `release-controls/novaos-build101` without either approval marker. The workflow-file push runs a read-only preflight. Verify the registered workflow, exact controls SHA and tree, deployment branch policies, frozen PR #122, published Build 100 baseline and all six evidence lanes. The evidence plan is stored beside the workflow template and its raw SHA-256 is bound by both release intents. The 2,135 successful security cases remain bound to the original product tree.

### Original-key custody cutover

Keep an encrypted offline recovery copy under the owner's control before retiring the repository entries. After specific owner authorization, restrict the existing `novaos-build100-original-key-rehearsal` environment to `release-controls/novaos-build101` alone, with administrator bypass disabled. The published Build 100 updater and publication environment stay in place. Build 100's historical signing definitions do not use this signer environment.

The owner provisions the same original signer through the environment's GitHub settings using the four new `NOVAOS_BUILD101_SIGNING_*` names from the workflow. Keep those names absent at repository scope. Rehearsal and production both use the same protected signing job. A rehearsal still requires its separate owner approval and retains only its receipt.

After the owner verifies the environment, its four secret entries and the offline recovery evidence, retire the four old repository signing entries only under explicit owner authorization. Legacy original-key jobs then lose access. Recreating repository-wide credentials is a separate custody action and would reopen the original exposure. Before any retirement, preserve the exact original signer offline and verify the recovery and restoration procedure with disposable inputs.

The read-only custodian checks both scopes with authenticated GitHub settings and records names and scope only. The admission record must list all four environment entries and an empty repository list covering both the historical and Build 101 names. Until the independently verified scope is recorded and accepted by the owner, signing admission stays blocked.

The fresh read-only audit must record the exact live controls, policy, evidence digest and authenticated settings snapshot. Its admission record must match `verify_audit` in `scripts/novaos_build101_admission.py`. Retain the passing record as a Git blob and set `NOVAOS_BUILD101_AUDIT_BLOB` to its Git blob SHA. The owner reviews the original separate task report before adding an approval marker.

Prepare `NOVAOS_BUILD101_REHEARSAL_INTENT` from the audited candidate and controls IDs, evidence digest and SHA-256 of the exact audit bytes. The owner adds only `.novaos-build101-rehearsal-approval` with `approve <SHA-256 of the exact rehearsal intent bytes>` and a final newline. Leave `NOVAOS_BUILD101_PRODUCTION_INTENT` unset until the receipt-only rehearsal succeeds and the owner merges the exact verified tree. Prepare the production intent with those same bindings plus the authenticated merge commit, rehearsal run, receipt artifact and receipt archive digest. The owner then adds only `.novaos-build101-production-approval` with the corresponding production intent digest. Admission rejects an incomplete or mismatched intent at either stage.

## After promotion or a failed run

GitHub publishes the verified archive before the real Build 100 updater can discover it through the public stable feed. The publication job records failure if that live exercise fails. Treat the Build 101 release as unconfirmed until the live receipt records the exact signed bytes, installer confirmation, restart and the up-to-date screen. The Android 17 emulator verifies updater mechanics. The owner separately accepts the physical Fold experience.

If the live check stops after promotion, first read back the stable release ID, exact tag target and all asset digests. Preserve the signed release, updater diagnostics and the original completed approval run. Repeat a read-only live verification of those same public bytes when the failure is transient. The original signing and publication approvals stay consumed.

If the live failure is reproducible or the public release identity differs, a separately authorized owner can stop further rollout by verifying the pinned Build 100 stable release ID `475962754`, tag `v2.1.0`, source and all three assets, then restoring that exact release as GitHub’s latest stable feed. Confirm the actual public `releases/latest` response and Build 100 asset digests. Preserve the Build 101 tag, release and assets for investigation. Users who installed Build 101 keep their installation and wait for a newer verified build. Android and the updater reject installing an older version over it.

Any public-feed restoration is an incident action. The two planned approval commits and the release template contain no automatic recovery mutation.

If an approval run fails or is cancelled, retain its marker, run and available receipts. First recheck the current controls ref, original-key step outcome, Build 101 tag, release and stable feed. A new attempt requires a separately audited and authorized controls revision. The failed stage on the current approval chain cannot be retried by editing its marker or re-running its job.
