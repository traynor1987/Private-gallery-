# C03 — Primary local exact Tasks permission review

The Tasks permission surface offers a restricted owner-mediated integration lookup; it does not enable the separate conversational assistant or cloud provider. Direct owner Tasks and the authenticated agenda are unchanged.

## Migration and current authority

- The old encrypted catalogue remains restrictive. Missing/corrupt/unknown/rollback state cannot be interpreted as prior approval. Establish a verified explicit legacy Deny before migration; failed old catalogue reads/writes never grant access.
- Primary only, bound to actual authenticated storage scope and fixed built-in app/profile/account/provider/capability identity. Establish a separate independently witnessed **Deny** record. The Java witness rejects initial Ask or duration grants even outside the UI, and rejects scope mismatch. A verified explicit reset rotates to **Ask eligibility only**; old state is not a grant and cannot dispatch reads.
- In Ask, enter an exact nonempty title and explicitly select Allow this exact read once. The owner may alternatively select a scoped **Allow for 1 hour** or **Always allow** from verified Ask. Longer-duration states use a distinct signed transcript including mode and monotonic clock binding. Earlier Deny/Ask records retain their exact old transcript and never migrate to an unrestricted permission.
- A one-hour grant uses Android boot count and elapsed realtime, not wall clock. It can survive a process reopen on the same boot, but a changed boot, unverified clock or expired elapsed window denies reads. Always persists until the owner returns to Ask or Deny, but remains bound to exactly this authenticated local Tasks scope. Neither duration starts an operation or permits a background request. Each deliberately initiated title lookup still needs foreground owner authority, exact one-shot dispatch and a new short-lived result ticket.
- One token, one actual bounded local Tasks source dispatch, up to four exact-title matches; no description/notes or unrelated rows returned. Revalidate current owner, independent witness and legacy restriction before/after source access. Discard result on expiry/revoke, pause, disposal, lock or restart. While displayed, recheck independent state on IO. No auto read, raw task title persistence, assistant chat, provider payload, background, writes or external action.
- Revoke removes live results immediately and rotates the witness to Deny; returning to Ask also retires the old grant. The previous marker is removed on confirmed rotation, old app-file replay with independent keyring intact is unavailable and cannot grant. Uncertain rotation remains unavailable. No hardware/whole-system rollback claim, no missing/corrupt marker repair, no portable backup inclusion. Hidden retains Deny-only dialog.

## Evidence and limits

Standalone Java 17 source/target host execution: five migration/witness/gate methods pass (original three; new duration transition, monotonic boot/expiry/mismatch, tamper/replay, durable Always, revocation and partial rotation checks).
`TaskLocalRead107AndroidTest` retains the existing real encrypted-library/keystore migration, once, foreground, reopen, revoke and replay journey. A new Android fixture exercises actual one-hour/Always modes, same-boot reopen, explicit exact lookup, foreground revocation and encrypted app-file replay after revoke. Android compiler and device execution still required.

This is a scoped local owner review only. No conversational Task reads, automatic or remote dispatch or permission to broaden this capability. This is not proof of complete general C03 permission brokerage for other capabilities. No production signing/publication/model or Build 106 change.
