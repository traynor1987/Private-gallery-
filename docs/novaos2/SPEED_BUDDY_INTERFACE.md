# Driving Home and Speed Buddy

## Current support

NovaOS opens the installed Speed Buddy launcher activity through the existing road information shortcut. A GPS speed is not a road limit. Driving Home shows “Limit unknown” when no verified limit is available.

The Speed Buddy source inspected at commit `6584c5a7575fd72e7fd8d7d4b9f4d2cb551d25b1` exposes a launcher activity in `app/src/main/AndroidManifest.xml`. The driving service and update file provider are private. In `DrivingService.kt`, road decisions stay in the app’s own `DriveBus`. The ongoing notification contains the fixed message “GPS speed and camera alerts” and no limit, quality or observation time. Reading notifications, screen contents or private storage cannot provide a supported stream.

## Proposed opt-in contract for a separate Speed Buddy update

This interface is a proposal. Neither app currently implements it.

- Speed Buddy could provide an explicit bound service for read-only snapshots of an already active driving session. Enabling sharing must require a choice in Speed Buddy while parked. Binding must never start tracking, request location or change either app’s permissions.
- Both ends must verify the expected package, user profile and approved production signing certificate. Verify the caller UID on each request. Reject shared or ambiguous identities. Use a signature permission if both applications share a signing identity. A package name alone is insufficient.
- Return a schema version, state (confirmed, uncertain, unavailable), integer limit in mph for confirmed readings only, and elapsed realtime of the matched GPS fix in milliseconds. The producer must invalidate assumed limits, unresolved road matches, stale road data, stale fixes and pending boundary changes. Refreshing a snapshot must never advance the fix time.
- Bind only while Driving Home is visible and authorised. Reject malformed, unknown-version, future, out-of-order and older-than-five-second readings. Expire the display using the fix time even if no more updates arrive. Clear immediately on uncertain status, lost permission, service death, a stopped session, leaving foreground or a protection change. Reset any pending requests on disconnect so a late response cannot revive a stale limit.
- Share no coordinates, road names, routes, driver history or identifiers. Keep the value in memory only. Preserve the existing parked-only interactions and show posted road signs as authoritative.

Before enabling this feature, test both apps together on device with verified and uncertain fixes, two adjacent roads, a changing limit, loss of GPS, revoked consent, an untrusted caller and provider, process death and a stale callback.
