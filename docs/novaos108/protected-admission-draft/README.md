# Build 108 protected eight-shard admission: inactive review draft

This directory is data and a read-only exact-source audit, **not** a runnable GitHub
Actions workflow, signing lane, publication lane, or a released product. Do not
set dispatch variables or represent Build 108 as certified from this draft.

Product version 108 (2.6.5); commit `267b62901f1c79a27244e26cc3583acabd5e7b08`,
tree `c25861b30999924b455f1c0f1c78391d784a241c`. Main/Build 107 remains untouched.

## Evidence already pinned

* Build 107 original protected run 51356482444: shards 1–7 and recipient probe
  passed, shard 8 and aggregate failed. Recovery run 51425159941 authenticated
  the original seven shards plus recovered shard 8 and passed aggregate (job
  158921377336). Never represent the original run alone as all-green.
* Exact reviewed Build 107 wrapper a7d25ef2fa79059658787bec9a093c95a4cc11f6
  is the starting reference, not a Build 108 approval.
* Original producer 50860394209: reuse exact metadata artifact 17473934747 and
  bundle 17474357042, with independently reviewed receipt pins in the JSON.
  Both currently reported unexpired on December 24, with December 28 expiry.
  Authenticate all byte sizes, hashes, producer run/job, wrapper tree and
  provenance through the established producer receipt / qualification-input
  bundle routines; unchanged product model pins do not waive runtime verification.
  If artifacts expire or are unavailable, fail closed and obtain a separately
  reviewed exact producer; do not swap artifact IDs or silently rebuild.
* Preserve retained inventory verifier and original inventory, plus exact
  1,537 Android and 998 JVM historical minimums (and all new discovered cases).
  The existing verifier handles the reviewed V23 renamed companion case;
  preserve its exact semantics, every required identifier and duplicate/missing
  detection, not only counts.

## Non-negotiable activation sequence

1. Authenticate successful exact-product focused Android result and metadata
   (product commit/tree, device observed test cases, APK hashes, effective
   manifests, actual version, test debug cert). A diagnostic debug run is not
   proof of the model-equipped release candidate. Do not silently waive
   failures, skipped tests, changed test IDs or incomplete evidence.
2. Obtain exact-product unsigned release/package evidence under the approved
   input lane, authenticate its source and package parity, preserve release
   permission/exported component/intent controls and recipient-probe checks.
   No production signing/publishing. Ephemeral emulator/debug signing only
   where required for device verification.
3. Independently review all exact source changes and new test inventory. Reuse
   Build 107 protected wrapper controls as a migration reference. Keep
   producer receipt/provenance, retained inventory, shard selection,
   duplicate/missing evidence, strict runtime and aggregate checks, and
   recipient probe integrity, including prior fixture/VPN/Compose corrections.
   Product Build 108 has a legacy shard workflow, **not** the protected Build
   107 wrapper; do not dispatch the legacy lane as certification.
4. New Build 108 wrapper must be a dedicated **single-parent** overlay of
   the exact reviewed product commit, with exact allowlisted changed workflow
   and tooling paths, no product edits and no superseded V23 provenance
   assumptions. Pin every overlay blob, product tree, security scope,
   independently reviewed prereq receipt and active variables. Do not replace
   the previous Build 107 workflow's source or checks.
5. Proposed Build 108 repository Actions variables (after independent review):
   `NOVAOS_BUILD108_SOURCE`, `NOVAOS_BUILD108_TREE`,
   `NOVAOS_BUILD108_SCOPE_SHA256`, `NOVAOS_BUILD108_SECURITY_REVIEW_SHA256`.
   Verify repository/owner/actor identity and guarded owner trigger conditions;
   previous exact wrapper used owner actor ID 16270479 and repository ID
   1374324372. Actual variable values require the final source-bound scope and
   security-review artifacts; **do not use draft hashes**.
6. Only after gates are satisfied and owner authorization is available, dispatch
   the new guarded lane and reconcile all eight actual shard results against the
   exact same source/inputs and full inventory. Require the final aggregate and
   recipient probe. No signing or publication workflow is authorized here.

## Source-only audit

Run from a complete Git checkout containing both pinned commits:

    python3 docs/novaos108/protected-admission-draft/verify_source_boundary.py

The audit checks exact source/tree identity, baseline-certified tree parity,
ancestry, all changed Git path entries, absence of deletion, and the unchanged
protected metadata/manifest/workflow entries. It is intentionally unable to
dispatch a workflow or mark any other required gate passed.

This is an inactive planning branch. It should not be merged into production or
used as a final certification wrapper; freeze a clean single-parent overlay
only after the actual evidence and independent review exist.
