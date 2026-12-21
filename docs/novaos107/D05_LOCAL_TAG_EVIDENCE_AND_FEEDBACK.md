# D05 — local tag explanation and presentation feedback

Base integrated product `2ca764e2eb9ca3fb753d0710ddc171986f3008d0`.

In the existing authenticated non-concealed What's Up Nova mode, **Why
this tag?** now explains the existing local evidence: warning/protection,
unassessed, owner label, incomplete capture, older assessment, uncertainty,
or the recorded current local rule basis. There is no invented numerical
confidence, message content or classification change. The explanation
does not assert a message is safe. Nova off retains the existing no-tag
behavior.

The adaptive suggestion card now offers **Dismiss suggestion** and
**Show suggestion again** in the current view, explicitly without altering
any stored feedback, protection, active hold, scope, consent, automated
settings or local learning. It cannot dismiss during approval or dispatch;
existing second-tap confirmation and current authority checks remain.
The state is tied to the exact recommendation and resets when changed or
when the view retires.

GuardianInboxActivity is a device-authenticated archive reader, not a
Primary Vault authority. The existing reviewed message-to-reminder route
therefore remains data-free and separately authenticated; no excerpt,
message identifier, or draft content crosses sessions.

Verification: 21 host Java assessment-basis checks passed on the exact
policy and fixture (JUnit annotation removed only in a temporary copy).
Two synthetic Compose methods added for explanation disclosure and
dismiss/restore with zero dispatch, including recommendation change.
Android compilation and execution are pending. No new permission, paid
AI, background capture, signing, publication, or workflow change.
