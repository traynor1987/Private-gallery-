# Hidden Space protected-source gate — Build 114

Issue #160: the former Hidden Space workflow called the Code69/Code81 historical
scope verifier with its default `build99` context even on current versions.
That exact transform passed against the v2.0.0 historical tag and failed against
the identical Build 112 and Build 113 backup wiring. This was not evidence of
a new Build 113 defect. The actual certified Build 113 scope was authenticated
and 47 related raw runtime/JVM test cases independently passed (issue #160
review comment 8284701906).

## Scope and fail-closed rules

- Leave the existing historical verifier byte-for-byte unchanged and preserve
  the original historical pull request paths; no fallback to them for main or
  Build 114.
- Anchor the new current-scope verifier to exact frozen Build 113 product
  `13d4b78edb06244cdb654b8061a9ac16323f5fd9`, tree
  `29cda9f4fa685f9a3411fb7c51c04c6de0e3140f`. It was authenticated by protected
  certification run 53128974300, aggregate artifact 18404690129, scope
  `1e470033ebe27015a524b29ae638cb981b9260976e2f8058865e1bc8615970f5`.
- Compare **all** current `app/src/main/**` and packaged variant source
  (`debug`, `release`, `nativeMessaging`, `rehearsalEdition`), checked-in
  libraries, application and root Gradle build configuration, and wrapper inputs;
  not just protected core or the manifest. Build 113 must match that boundary
  exactly. Build 114 may differ only by the precise pinned Companion and
  Guardian source blobs and the literal version-only 114 / 2.6.11 Gradle
  change. No directory-level permit, no permission/manifest exception.
- Both the committed source and actual worktree must match. Reject missing or
  extra files including ignored untracked source, symlinks, unexpected modes,
  staged changes, changed Gradle/manifest, wrong ancestry/tree, incorrect
  before-pins and wrong SHA-256 of an admitted changed file.
- The Build 114 pins initially represent the exact development source snapshot
  `7f72a625f7a060356e190b2d3e8aeff4f02601ed`. They are **not** a claim of
  final certification or independent approval. If the integrated source
  changes, refresh only the exact pins after independent source review; an
  unexplained mismatch must fail. No broad allowlist and no test deletion.
- Unknown future versions/configuration fail closed until separately reviewed.
  Explicit local draft mode allows the exact 114 source pins before the version
  bump, and is rejected in GitHub Actions. Never use draft mode for main,
  qualification or release.

## Verify

From a clean actual Git checkout of the integrated branch after the version bump:
`python3 -B scripts/tests/test_hidden_space_current_scope.py` and
`python3 -B scripts/verify_hidden_space_current_scope.py`.
Before the bump, the second command intentionally refuses changed product source
unless the reviewer explicitly uses local-only `--draft`.

This gate provides local exact-source consistency only. It neither independently
re-authenticates the historical external artifact nor replaces the separately
required protected eight-shard certification, receipt verification, production
approval or upgrade rehearsal. All existing foundation, camera, hidden browser,
JVM, home host, Android 17 and route fixture checks remain in the workflow.
