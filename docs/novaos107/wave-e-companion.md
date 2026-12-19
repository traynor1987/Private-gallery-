# Build 107 – Nova Companion independent lane

The initial UI candidate is a launcher-only opt-in floating Nova shortcut with an expanding panel. Enable it from Launcher settings → Gestures & Navigation. It opens the existing authenticated Ask Nova, Guardian, Notes and Tasks routes. It does not replace the provider selector or send another AI request. Its saved state is only the opt-in preference. The expanded state is ephemeral; Home must be active, unprotected, unlocked, in normal mode, resumed, unobstructed and foreground-authorized. Each navigation click recomputes the gate and the existing destination callback independently enforces its own access rules.

No overlay permission is requested by this candidate. The panel exposes no private message or conversation content and cannot authorize a paid request, change Sanctuary, create a reminder, access another app or bypass PIN/consent. This deliberate boundary keeps the UI candidate independent of the Unified AI/Guardian implementation. Existing security inventories and Build 106 are unchanged.

## Acceptance remaining
- Android UI compile and instrumentation; on both Fold display modes verify the opt-in persists, default off, accessible controls, no panel outside Home, hide on lock, Sanctuary, app-switch and modes, and no interaction with drag/folder/lens surfaces. Check placement on different home layouts.
- Companion character artwork/animation, draggable position, optional voice, app approvals and an explicitly permitted system overlay remain future product work.
- Unified provider chat embedded in companion, ongoing suggestions and persistent reminders, Guardian cooldown recommendations and approved automation depend on separately reviewed AI and Guardian contracts. None is implemented or represented as live.
- Device smoke: no paid requests, no automatic secondary actions, no sensitive payload from the companion; route through existing UI only.

## Character and tool navigation extension
The companion now shows an original Nova orb character rather than a placeholder glyph, with a compact two-column tool panel and edge repositioning. "Reminders & today" enters the authenticated existing Nova private briefing (where real reminders are displayed); Calendar and Tasks enter their existing stores, Notifications opens real Safe Notifications, and Held messages enters the guarded review queue. These routes do not fabricate reminders, read their content without authentication, or execute any AI/Guardian action. The owner still needs to use the existing tool to create or approve a persistent reminder. A rejected dispatch is shown as unavailable; a dispatched request closes the panel without claiming the destination opened, and the existing destination still decides its own authentication and launch result. Home long-press/drag gestures are excluded from separately tracked visible panel and bubble rectangles; position is non-sensitive and resets on the launcher/display lifecycle.

Automated extraction of reminder suggestions from messages, persistent notification creation, cross-app overlay, and character drag remain open behind the approved Unified AI, authority and lifecycle contracts.
