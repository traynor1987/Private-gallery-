# Build 111 point 10 — launcher setting surfaces

Base: exact integrated commit 86a89149d8c15a8cc44c7f89721adc1f7228ff10.
All 12 pre-existing modified files compared against the exact GitHub directory SHA; new test is the 13th file. Each changed source passed git diff --no-index --check locally. No Android compiler or physical device available here.

## Preserved menu inventory
| Existing path | Presentation changes | Controls and restrictions retained |
| --- | --- | --- |
| Launcher settings root | Search static semantic aliases, group NovaOS / Launcher, consistent icon rows | All seven existing category routes, NovaOS systems and Permissions & Access callbacks remain conditional; search never opens a privileged destination or saves anything. |
| Home & Default Launcher | Actual current Home status, grouped default launcher controls and collapsible recovery explanation | Ask default, check default, change default, exit-protection route and system Home recovery; underlying challenge still enforces original PIN/phrase/five-second hold. Exit configuration choice and cooldown are dropdowns; original challenge unchanged. |
| Home Screen & Layout | Fold preview of grid positions, setup dropdown, switch sections, grid/dock options, badges/reminder cards | Fold layout toggle, all Copy/Blank/Tablet options with existing enabled checks and same confirmation; no setup preview while protected; layout lock, header, heading, Sanctuary banner, Home editor, Widget Centre, all three badge preferences, workspace mirroring, reminder-widget opt-in, dock labels/lock/background/reset. No badge settings or reminder widget exposed while protected. |
| Gestures & Navigation | Grouped navigation, Lens and Companion cards; concise expandable explanatory help and duration dropdown | Workspace gesture enum, native navigation haptics setting/test, Lens slider and Home shortcut, hold-to-magnify, approved Android settings handoff, Home Companion switch, allowed outside media app selection, exact reviewed duration/selection, session stop/pause/resume and permission links. Existing Test Edition/permission/protected restrictions and onPause review retirement unchanged. |
| Appearance & Wallpapers | Compact links and grouped theme editor/dropdowns, original previews retained | Notification bar visibility; Guardian Home, folder appearance; theme gallery, Cover / Inner preview, apply/reset draft, import/export gating and all original draft settings: seasonal palette/snowfall, wallpaper, colour schedule, accent/custom colour, typography, icon pack/shape/size/labels, cover/inner grids, dock, folder options, widget frame and motion. No automatic apply. |
| Folders & App Library | Grouped folder options and app drawer controls, App Library links/cards | Folder shape/finish/density/layout/colour/icon size/labels/opacity, new app placement, drawer direction, search placement, sort, folders, recent apps and Android app shortcut search; existing Android role requirement. Smart tracking keeps radio consent flow, usage permission, recent limit dropdown, history/reset confirmations, pinned/excluded pickers; library pins still outside protection only; smart folders restore same edit authority. |
| Sanctuary Integration | Grouped status and actions | Persistent protection switch, open Sanctuary, review approved apps, exit protection, emergency access; same callbacks and policy summary/actual counts. |
| Advanced & Recovery | Compact export/restore/reset/compatibility rows, expandable recovery guidance | Same export/restore controls; reset disabled under protection; existing reset confirmation; diagnostics link hidden while protected. |
| Notification compatibility | Compact status, processing/test/presentation/capture/notification handling sections | Actual Android listener access and system intent resolver, permission change guard, DND and filter read, harmless probe/test, exact synthetic and external notification dismissal controls, existing user confirmations and Main/Friends source separation, capture consent, scope, retention and archive confirmation. No original notification tests, permissions or guard logic removed. |
| Guardian Home linked settings | Compact notification/tool routes, grouped Home content switches | Same GuardianInbox Activity entry points, diagnostic callbacks, adaptive card and original show/count/status toggles. Guardian-owned nested screens not changed by this stream. |
| Workspace Layout linked options | Status row and compact actions | Existing authenticated Primary handoff, cancel pending, mirror/separate source selection, restore previous and exact confirm/cancel choices. |
| Linked NovaOS Systems & Permissions & Access | Existing route rows styled; implementation assigned to parent | Existing openSystems routes unchanged. |

Purpose-specific controls retain their implementation: visual Home grid editor, widget selection/resize Android flows, actual page/dock/drag operations, PIN/phrase challenge, native Lens hold and slider, haptics test, folder previews and Android chooser. Full device rendering/physical Fold status acceptance remains unverified, as do cross-app permission prompts and all Android tests.

## Acceptance cases
- LauncherPremiumSettings111UiTest#coverSearchOpensExistingCategoryAndDoesNotChangePreferences
- LauncherPremiumSettings111UiTest#unfoldedGridDropdownSavesOnlyTheChosenDisplayAndLockStillBlocksEdit
- LauncherPremiumSettings111UiTest#protectedLayoutRetiresFoldSetupAndLeavesResetDockDisabled
- LauncherThemesStudioUiTest#innerPreviewAndDefaultRestoreKeepBothDisplaysIntact: only switch from chip selector to open and choose dropdown; original assertions unchanged.
- Existing NovaLauncher70UiTest settings checks remain discoverable using launcher-settings-menu and launcher-settings-category-{home,folders,layout}; existing Lens and widget preference tags, Companion start review and exit challenge tags preserved. No existing tests removed.
- Screenshot requests: launcher-111-settings-cover-menu, launcher-111-settings-cover-layout, launcher-111-settings-inner-layout, synthetic fixtures only, using existing captureNovaSystem and viewport rule. The PNGs do not yet exist until instrumentation succeeds.

Verification still needed: actual compiler, focused Android and full release security checks; no production release, signing, data changes or paid calls undertaken by this stream.
