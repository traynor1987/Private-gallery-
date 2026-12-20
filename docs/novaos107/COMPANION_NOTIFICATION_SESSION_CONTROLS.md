# Floating Companion notification controls — Build 107

Base source: `7020f58292c361272b5d833b69f9de25733b9f7b`.

An explicitly started outside-Home Companion session now exposes Pause or
Resume alongside Stop in its existing generic foreground-service
notification. Pausing previously hid the overlay and required the owner to
return to Nova settings before explicit resumption. The notification changes
with the same live session; no extra notification channel, background task,
AI request, permission, application scope or session duration is added.

Pause/Resume controls use an explicit non-exported service Intent with
an immutable PendingIntent identity unique to the opaque session token,
original expiry and revision. The service rejects stale or mismatched
controls and still requires its current monitor, current session, current
owner opt-in, overlay/usage/notification grants, screen on, unlocked user,
normal launcher mode, Nova default Home and no Sanctuary. A paused
session stays hidden and its monitor issues no usage queries. Resumption
requires the existing live gates and fresh foreground evidence; Stop,
screen-off, lost authorization, failed notification refresh or failed overlay
attachment retire access and never extend expiry. The lock-screen notice
remains secret; no message, app identity, reminder content or AI data appears.

Verification:
- Local host Java policy test: 74 assertions passed, including nine
  explicit stale/invalid session identity assertions. JUnit annotations
  were removed only in a temporary host copy; the checked-in source retains them.
- New Android synthetic Intent identity test does not start the service or
  acquire permissions. Its compilation/execution and actual Android
  notification pause/resume lifecycle still require an approved exact-source
  diagnostic and physical acceptance.
- No protected device activation, no signing, publication or workflow changes.
