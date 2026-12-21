# C03 — Primary local exact Tasks permission review

The existing Tasks permission surface now offers a restricted owner-mediated integration lookup; it does not enable the separate conversational assistant or cloud provider. Direct owner Tasks and the authenticated agenda are unchanged.

## Migration and current authority

- The old encrypted catalogue is still restrictive. Missing/corrupt/unknown/rollback state cannot be interpreted as a prior approval. Establish a verified explicit legacy Deny before migration; a failed old catalogue read/write never grants access.
- Primary only, bind to the actual authenticated storage scope and fixed built-in app/profile/account/provider/capability identity. Establish a NEW separate independently witnessed **Deny** record. Its Java witness rejects initial Ask even if invoked outside UI, and rejects scope mismatch. A verified explicit reset rotates that record to **Ask eligibility only**; old state is not a grant, and neither reset nor process reopen can dispatch a read.
- Owner enters an exact nonempty title and explicitly chooses Allow this exact read once. One token, one actual bounded local Tasks source dispatch, up to four exact-title matches; no description/notes or unrelated rows returned. Revalidate current owner, witness and legacy restriction before/after source access, consume the token once, discard on expiry/revoke, pause, disposal, lock or restart. While displayed, recheck independent state on IO. No auto read, raw task title persistence, assistant chat, provider payload, background, writes or external action.
- Revoke removes the live result immediately, rotates the independent record to Deny; uncertain rotation remains unavailable. Old Ask file replay with independent keyring intact cannot reset or grant. No hardware/whole-system rollback claim; no missing/corrupt marker repair, no portable backup inclusion. Hidden retains the existing Deny-only dialog.

## Evidence and limits

Standalone Java 17 source/target host execution: three migration/witness/gate methods pass (explicit restrictive enrollment, exact binding, reset, revoke, replay, missing/corrupt/ambiguous state, one-dispatch token, expiry/restart/retirement).
`TaskLocalRead107AndroidTest` covers the actual encrypted task library, independent AndroidKeyStore, three explicit migration stages, exact local result, no grant without owner action, foreground retirement, reopen/retirement, revoke and app-file replay. Android compiler and device execution required.

This is a scoped local owner review only. It does not permit conversational Task reads, automatic or remote dispatch, nor claim complete general C03 permission brokerage. No production signing/publication/model or Build 106 change.
