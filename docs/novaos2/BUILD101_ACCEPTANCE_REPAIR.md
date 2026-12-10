# NovaOS 2.1.1 Build 101 owner acceptance repair

Build 100 (NovaOS 2.1.0) remains production on API 37. The owner installed it through the updater and rejected the What’s Up interaction and presentation. The technical release evidence remains valid for Build 100. Build 101 is limited to this usability repair, direct biometric entry, screenshot controls, parallel security verification and release approval infrastructure.

Build 102 is the original Wave B. Preserve the full scope and acceptance notes in [Wave B PR #90] and its [Working and Driving Mode PR #83] and [Desktop Mode PR #82]. Its integration head at the replan is `07f04450cc50ae07a25a301b8f43f20020d3965e`. Keep its Working, Driving and Desktop requirements, including the vehicle pairing, timing and dashboard behaviours already in the branch. This replan is a release number change. Its code stays in Wave B.

[Wave B PR #90]: https://github.com/traynor1987/Private-gallery-/pull/90
[Working and Driving Mode PR #83]: https://github.com/traynor1987/Private-gallery-/pull/83
[Desktop Mode PR #82]: https://github.com/traynor1987/Private-gallery-/pull/82

## Build 100 findings

The production merge is `95390f48bd753b1b1c519fee8b002aa146bd7151`, with tree `33b4c35967e53cfb64d90687d2ef42fd5616c4a8`.

- What’s Up uses the Guardian Inbox activity. The list presents status and capture counts, and its rows use the latest notification ID. A stable conversation key groups rows where available. A capture with no key becomes a separate list entry.
- Android notification identity can vary between a conversation shortcut, sender key, sender URI and a notification-level fallback. Retain the package, Android user/profile, capture account and direct/group identity boundaries. Display names alone cannot resolve identity. Older ambiguous captures need an isolated fallback. Use the existing capture fingerprint as the first duplicate filter. Verify reposted bundles and genuinely repeated messages at different times.
- The conversation screen uses Guardian review cards and only scrolls on a linked message ID. The list entry path has no latest-message anchor. The new UI needs separate presentation state, stable anchors for older pages, local unread counts and the existing message-specific eligibility checks for any preview and reveal. Display captured incoming messages only.
- Guardian uses Android device credential confirmation and clears authenticated state and previews on pause. The gallery has an existing AndroidX BiometricPrompt and a Keystore-bound CryptoObject for the Primary vault. A direct What’s Up prompt needs its own short-lived foreground authorization. It must recheck device lock and Sanctuary before opening data and after authentication. Keep the existing PIN fallback and independent Hidden Vault authority.
- MainActivity already has a Primary screenshot preference and a separate Hidden policy. Guardian sets FLAG_SECURE directly. Hidden VPN browser windows, evidence dialogs, media dialogs and Sanctuary overlays also have their own capture handling. Integrate the owner-authenticated setting with each eligible foreground window, test both directions and preserve protection for credential entry, Recents and privacy covers. Android imposes its own limits on other apps and system surfaces. Android 17 also uses FLAG_SECURE to protect against platform Content Capture, so the warning needs to explain that allowing capture can expose sensitive content.

The approved design is implemented as a standalone reader. The cover uses one pane and the unfolded layout uses a conversation rail alongside the selected thread. It uses the active Nova launcher palette, keeps verified local contact photos within the authenticated reader, and opens each conversation at the latest message. The global setting requires the Primary owner’s fresh authorization both ways. What's Up uses a separate auth-per-use biometric key and Android's system device credential fallback. A loss of foreground, Sanctuary protection, expiry or archive errors revoke access or clear the affected content.

The branch runs focused verification and a debug-only Android compositor preview with an empty fixture archive, fictional captures and a synthetic test credential. The preview precedes the eight-shard full gate. Physical Fold usability requires explicit owner acceptance.

## Security job preparation

The inventory comes from GitHub [Build 100 run 48327149000] and its full artifact `16323986151`. The archived ZIP digest is `117d5506b0f454f6bc2ae13808a0f8cf6d2470291b0a8497c2e71046657871ea`. The Build 100 receipt accounts for 1,325 Android cases and 799 JVM cases. Android includes 1,161 broad cases and the dedicated VPN, Tor, Evidence Locker, Guardian and process tests. Four Android process methods use separately verified host receipts. Focused, final-four and populated unsigned upgrade checkpoints are distinct and still required.

The planner requires all historical case identities and assigns any newly discovered Android cases. JVM results are verified once against the shared build. The eight Android allocations keep each instrumentation class within its batch unless it already has a fresh selection. Native route and Tor origin fixtures keep their dedicated selections. Evidence Locker, process restarts, and Guardian have distinct runners. Planning inputs include measured test-case time and allowances for fixture and batch overhead. Hosted execution is needed to report wall time. The historical Android emulator step lasted 2 h 35 min 31 s.

The aggregation code rejects a plan that differs from the one derived from verified inputs. It binds results to the source commit and tree, the same GitHub run, the debug APK and instrumentation APK, toolchain and discovery hashes, the latest execution of each shard, and the artifact digest and inventory. Missing and failing results block the gate. GitHub retains outputs of jobs it does not rerun. A failed-shard retry must match the same plan and test inputs. A later failure of a shard cannot fall back to an older success.

The sharded workflow uses these hosted checks for unsigned certification:

1. Run shared host, lint, JVM, package, backup, architecture and toolchain verification. Discover the Android inventory from the exact APK bytes and require the explicit new Build 101 regression identities.
2. Run the eight independently retryable jobs on isolated Android 17 runners. Move the current broad batch and dedicated fixture runners into those jobs without reducing existing checks. Keep verified install bytes, actual emulator identity, separate route fixtures, media state, process receipts and fail-closed cleanup.
3. Retain each job’s raw evidence and apply the existing full-proof checks to the complete shard collection. Authenticate the prepare job and plan, attempt/job/step inventories and archive bytes through GitHub. Local replay covers the Build 100 inventory, fixture receipts and the APK input selection wiring.
4. Benchmark the approved source on Actions and record elapsed time from shared input preparation to aggregation. Record individual shard times and retry behavior.

[Build 100 run 48327149000]: https://github.com/traynor1987/Private-gallery-/actions/runs/48327149000

## Protected release approval preparation

Build 100 used [PR #88] custody and receipts, an independent technical audit and authenticated owner commits. Build 101 proposes one GitHub file commit per stage, on `release-controls/novaos-build101`. The owner adds `.novaos-build101-rehearsal-approval` for the populated rehearsal, then `.novaos-build101-production-approval` after the rehearsal succeeds and the owner merges the exact tested product tree. Each file contains one line, `approve <intent SHA-256>`, supplied with the reviewed stage intent. The production approval covers original-key signing, the signed populated update check, publication and the live updater confirmation.

The staged intent pins the candidate source and tree, reviewed controls, independent technical audit and security evidence. For production it also pins the exact merge and original-key rehearsal receipt. The workflow authenticates the GitHub account, push, workflow, live controls ref, exact one-file commit and first run attempt. It checks the branch protection revisions, exact evidence and owner approval again before key access and publication. The normal branch-push workflow can first register on its controls branch, keeping the frozen main and product tree available for rehearsal. [GitHub push events] document this behavior.

### Activation inputs

1. On the dedicated controls branch, activate an update ruleset scoped to its exact ref with only the owner account as an `always` bypass. Activate a separate deletion and non-fast-forward ruleset on the same ref with an empty bypass list. Record both GitHub rule IDs and their exact `updated_at` revisions under `controls_rulesets.updates` and `controls_rulesets.history` in `release-controls/build101-active-policy.json` beside the template. Its other fields are `schema` (`1`), `signer_environment` (`novaos-build100-original-key-rehearsal`) and `publication_environment` (`novaos-production-publication`). The read-only runner checks active rules and their revisions. An independent custody check needs to see the actual bypass entries in the authenticated settings.
2. Extend the existing original-key environment to the Build 101 controls branch and keep its Build 100 branch entry. Configure the publication environment for the Build 101 controls branch and the existing Build 100 and `main` routes. Both environments need exact branch policies with administrator bypass disabled. Confirm the original key is environment-scoped and the release credential remains scoped to the publication job. The audit should record which workflows can use the publication environment through `main`, whose branch protection is managed separately.
3. Copy the reviewed template byte-for-byte to `.github/workflows/novaos-release-approval.yml` on the dedicated branch. Keep both approval files absent while staging the audited controls commit. Gather the exact-source repository and Actions evidence for the focused preview, populated debug upgrade, eight security shards, final four, focused companion and prepared comparison. Supply the reviewed evidence JSON in `NOVAOS_BUILD101_EVIDENCE`.
4. Run a separate read-only AI technical audit of the exact controls commit, evidence and authenticated custody settings. The owner checks the original task and its disposition. Retain the passing report in the release evidence so its Git blob stays reachable without changing the controls branch. Set `NOVAOS_BUILD101_AUDIT_BLOB` to that blob ID and bind the SHA-256 of its exact bytes in both intent records. The report includes the original task URL, scope and findings, the policy and source bindings, and the observed settings snapshot digest, ruleset revisions and bypass entries. Supply the exact intent JSON through `NOVAOS_BUILD101_REHEARSAL_INTENT` and, after the owner merge and receipt-only rehearsal, `NOVAOS_BUILD101_PRODUCTION_INTENT`.

The workflow template stays inactive in this review checkout. A failed or cancelled owner run consumes the first attempt. Follow [the recovery procedure](release-controls/BUILD101_RECOVERY.md) for review of any further protected action.

[PR #88]: https://github.com/traynor1987/Private-gallery-/pull/88
[GitHub push events]: https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows#push
