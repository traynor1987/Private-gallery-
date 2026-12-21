# D06 — exact floating session confirmation

Base: 5ba977c7bcb37a2f82f00e096783778e48e330c4 (V8).

The existing Home setting now reviews the exact selected media apps and chosen 15/30/60-minute session duration before a separate Start action. This review is inline, ephemeral and cleared on selection change, loss of eligibility, lifecycle pause/stop or disposal. No private text, package expansion, permission grant, automatic start or duration extension is introduced.

The service independently checks the exact reviewed scope, fresh admission state and the existing start path. Lock, Driving/Desktop, Sanctuary, Home role, owner preference, overlay/usage and notification admission, existing stop and expiry gates remain unchanged. No foreground-focus exception is introduced.

Verification: 95 host outside-Companion policy assertions passed, including 21 additional exact-scope, stale selection, false explicit approval and gate denial checks. Android synthetic Compose confirmation/stale-action and admission regressions are added; these need Android qualification execution and do not activate the outside service. This is source-level progress, not device certification, production signing or APK publication.
