# Build 101 release recovery

GitHub publishes the verified archive before the real Build 100 updater can discover it through the public stable feed. The publication job records failure if that live exercise fails. Treat the Build 101 release as unconfirmed until the live receipt records the exact signed bytes, installer confirmation, restart and the up-to-date screen. The Android 17 emulator verifies updater mechanics. The owner separately accepts the physical Fold experience.

If the live check stops after promotion, first read back the stable release ID, exact tag target and all asset digests. Preserve the signed release, updater diagnostics and the original completed approval run. Repeat a read-only live verification of those same public bytes when the failure is transient. The original signing and publication approvals stay consumed.

If the live failure is reproducible or the public release identity differs, a separately authorized owner can stop further rollout by verifying the pinned Build 100 stable release ID `475962754`, tag `v2.1.0`, source and all three assets, then restoring that exact release as GitHub’s latest stable feed. Confirm the actual public `releases/latest` response and Build 100 asset digests. Preserve the Build 101 tag, release and assets for investigation. Users who installed Build 101 keep their installation and wait for a newer verified build. Android and the updater reject installing an older version over it.

Any public-feed restoration is an incident action. The two planned approval commits and the release template contain no automatic recovery mutation.

If an approval run fails or is cancelled, retain its marker, run and available receipts. First recheck the current controls ref, original-key step outcome, Build 101 tag, release and stable feed. A new attempt requires a separately audited and authorized controls revision. The failed stage on the current approval chain cannot be retried by editing its marker or re-running its job.
