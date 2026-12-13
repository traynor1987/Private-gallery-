# NovaOS Build 104 interface inventory

**Status — source inventory, pending runtime and owner acceptance.** This maps Android entry points, screens, nested tools and state families in the Build 104 development tree. A route can depend on the active Space, policy, installed provider, permissions or build variant. A shared theme establishes inheritance only. It does not establish that a particular view changed, passed contrast checks or was seen on a Galaxy Z Fold.

Source names below are relative to `app/src/main/java/uk/co/traynor/privategallery/`. The manifest is `app/src/main/AndroidManifest.xml`. Test names refer to Android instrumentation classes unless stated otherwise.

## Entry points and appearance ownership

| Android entry or independent window | Owner and route | Appearance boundary |
| --- | --- | --- |
| App launch and Home role prompts | `LauncherActivity` handles the default Home reminder, exit protection, notification compatibility and workspace handoff | `PrivateGalleryTheme` surrounds app UI. Android owns role selection and device authentication. |
| System Home | `launcher/NovaLauncherActivity` → `NovaLauncherScreen`, setup, utilities and active environments | `LauncherStudioTheme` layers appearance, scheduled mode fallback, Nova / Rounded / Floating, accent and typeface over `PrivateGalleryTheme`. Wallpaper, app artwork, clock and dock treatments have their own colours. |
| Authenticated app | `MainActivity` → `PrivateGalleryApp`, `IntegratedHome`, private Intelligence, camera and Evidence hosts | `PrivateGalleryTheme` supplies Material 3 roles, typography and shapes. Space-specific native mode remains independent where selected. Several full-screen and secure windows have their own surfaces. |
| Authenticated workspace inside Main | `home2/IntegratedHome` → `NovaPreview` in `PreviewUi` with live Space data, separate backup and wallpaper hosts | Nested Material palette. Premium uses `novaColorScheme`, Classic preserves local aqua/violet light and dark palettes. Primary honours the shared mode override. Hidden keeps its Space mode. The word “Preview” here also occurs in production code. |
| Notification destinations | `launcher/GuardianInboxActivity` → Inbox, Safe Centre, diagnostics or What's Up | `GuardianTheme` uses the shared palette with a dark fallback and a Classic dark override. What's Up has its own `LauncherStudioTheme` branch, branding and conversation colours. |
| Separate protected browser activity | `core/browser/hidden/HiddenVpnBrowserActivity` | `PrivateGalleryTheme` with independent selected mode. Separate process, web renderer, native browser prompts and video need separate checks. |
| Blocking surface outside Activities | `core/sanctuary/SanctuaryBlockingOverlay` | Android View hierarchy, drawable backgrounds, text colours, buttons and Canvas countdown ring in a secure overlay. Compose theme inheritance stops here. |

`ui/NovaAppearance` exposes Nova Premium and Nova Classic, plus Follow system, Light and Dark. An unset mode retains the caller's existing choice. `ui/PrivateGalleryTheme` defines the palettes. Controls are in primary Home settings, native Appearance and eligible launcher Themes Studio. Check persistence independently of Home placement, widget bindings and per-Space preferences. App-owned status and navigation chrome also use `NovaChrome`, `NovaNavigation`, `NovaHomeStatusBarPolicy` and `ui/status`. Android draws system icons, IME, gesture indicators, external windows and starting windows.

## Launcher, modes and communication

| Route family and source | Owner-facing surfaces and independent checks |
| --- | --- |
| `NovaLauncherScreen` · setup, HOME, EDIT | Initial configuration, current/default Home, exit challenge, emergency route, status/header, clock, Sanctuary banner, wallpaper, page indicators, shortcut labels, dock, folders, long-press menu, edit grid, valid/invalid drop indicators, move between pages, lock layout, page and dock editing. Compare cover and inner layouts, separate/mirrored workspace layout and return from another app. |
| DRAWER, LIBRARY, library settings | App grid, search and suggestions, pinned categories, alphabetical list, categories and editor, smart folders, tracking controls, recent apps, shortcut menu, identity and profile badges, blocked and missing apps. Exercise both embedded pager and drawer entry with keyboard and Back. |
| `LauncherSettings` and studios | Home & Default Launcher, Home Screen & Layout, Gestures & Navigation, Appearance & Wallpapers, Folders & App Library, Sanctuary Integration, Advanced & Recovery. Include startup, role and exit controls, import/export/reset and diagnostics, Themes Studio previews, schedule, accents, presets, clock and wallpaper, Widget Studio, live widget handles, provider picker, binding, configuration, resize limits, stack, removal and unavailable provider. Provider RemoteViews are externally drawn. |
| SYSTEMS · `NovaSystemRegistry`, `NovaSystems` | Four registered features, Themes Studio, Control Centre, Working Mode and Desktop Mode. Verify feature visibility, permission gates, return to origin and settings versus active Home. |
| `NovaControlCentre` | Quick tiles, edit/reorder, per-display layout, pinned apps, media, safe notification status, internet, volume, flashlight, rotation, privacy, Sanctuary, theme, Working, Driving and Desktop actions where available. Android owns system panels. Check the separate workspace quick panel as well. |
| `NovaWorkingMode`, `NovaDrivingHome` | Shift session, tracker, work apps, vehicle and Bluetooth settings, foreground location, speed, age and uncertain limits, parked restrictions, navigation, courier and music shortcuts, compact media and exit. A driving shortcut opens an external app. Provider UI and data availability are independent. |
| `NovaDesktopMode`, `NovaDesktopHome` | Productivity, Development and Gaming, wallpaper, desktop icons, taskbar, pins, application menu, Nova apps, Files and Calculator panels, split ratio, placement, keyboard, mouse and external display handoff. Android owns external app windows and split-screen admission. |
| Guardian Home, settings and diagnostics | Dashboard, monitored contacts and per-profile rules, archive counts, personal impact learning, Call Shield, notification presentation, privacy, alert retention, compatibility, listener health, messages and recovery, Cloud Teacher, automatic cloud controls, history, Nova Brain connection and knowledge. Check restricted, unavailable, disabled and busy states. |
| Guardian Inbox and Nova Notification Centre | Authentication, Safe Notifications Centre, launcher gesture and notification links, Awaiting analysis, Ready to Read, Cooling Down, Protected, History, threads, message review, recheck, teach, reveal, review later, copy/share, evidence linking and retention. Android owns notifications, channels and lock-screen presentation. |
| `WhatsUpScreen`, `WhatsUpConversations` | Fingerprint or credential gate, Conversations and Overview, opening preference, last tab and notification routing, Main and Dual Messenger identities, total/new counters, archive search, thread detail, contact trust, single and bulk reveal/conceal, mandatory restriction explanations and relock. |
| `intelligence/IntelligenceScreen` | Public incoming swipe shell, active briefing, date/time and data readiness, Guardian and account status, private briefing gate, agenda, schedule, Ask Nova composer, Insights, local destinations, evidence references, cloud consent, connection checks, retry, new chat, save/load/delete chat history and feedback. Verify cover tabs, inner split, repeated swipe, state restoration, fold and refold, offline, paused and Sanctuary states. Check private workspace separately. |

## Authenticated workspace and native tools

| Route family and source | Owner-facing surfaces and independent checks |
| --- | --- |
| `MainActivity.Route` · SETUP, RECOVERY_KEY_SETUP, BIOMETRIC_SETUP, LOCK, RECOVER | First run, restore during setup, PIN creation, keypad, recovery setup and verification, enrolment, unlock, failure and retry, relock, lockout, credential change and protected confirmation. Android owns its biometric and keyguard prompts. Keep credential screens protected. |
| `IntegratedHome`, `PreviewUi`, `PreviewShellUi`, `PolishedShellUi` | Primary and Hidden workspace Home, drawer, page and dock, application and folder menus, identity editor, search and recent results, recents, quick panel, edge panel, navigation settings, haptics, Home preferences, layout reset, wallpaper selection/editor, Widget Centre and stack editor. Native workspace widgets differ from Android launcher AppWidgets. Check restricted and retired sessions separately. |
| Hidden Space | Dashboard, private search, Home, settings, independent appearance, private media, collections, files, documents, downloads, browser, private apps and icons, transfer, recent deletion, restore and protected dialogs. Check confidentiality, isolation and lifecycle using authorised synthetic fixtures. No private entry procedure is needed in this inventory. |
| `Route.GALLERY`, VAULT, FAVOURITE | Device gallery and access prompts, Primary Gallery and Vault, grid and selection, albums/collections, favourites, search/sort, media details, thumbnail errors, import, copy/move, restore, storage, transfer history, Recently Deleted, permanent delete, share/privacy review, protected documents and PDF previews. Check space-specific content and empty collections. |
| Viewers, capture and editing | Full-screen image/video, playback controls, progress, loading, failure, diagnostics, camera preview, focus and capture review, reading view, crop, tone, mask, undo/reset, create image, AI provider/model and prompt controls, source and consent review, external edit chooser, export and return recovery. Preserve original media colours and preview visibility. |
| `ui/EvidenceLockerHost`, `EvidenceLocker`, `EvidencePage` | Overview, incidents, timeline, date selection, collections, import and review, record forms, thumbnails, original and viewer, integrity, personal impact, Guardian and Sanctuary associations, learning, AI advisory and consent, report preview, export selection, share, security and sensitive confirmations. Generated PDF and source media are separate outputs. |
| Private Apps and Store | Library, drawer, installed and custom websites, detail, trust and add/remove review, icon picker/editor, session options, app-style immersive controls, overflow, screenshot review, audio, recents and return. Public Store handoff differs from authenticated Store. Hosted site content controls its own rendering. |
| `NovaCoreApp` | Notes library, draft, search and links, Tasks list and editor, Calendar agenda, events and reminders, Files and folder picker, Clipboard library, pins and retention. Check cross-app records, notification links and Android Calendar handoff. Files uses the Primary folder picker, Hidden files use a separate protected route. |
| `CalculatorUi`, `ArcadeUi`, `ArcadeGameplayUi`, `MindUi` | Calculator and history, Arcade library, 2048, Sudoku and Snake, saved games, difficulty, help, settings and scores. Check launcher utility sessions separately. Mind includes mood, journal, breathing, grounding, calming audio and check-ins. |
| Sanctuary | Gaming, Learning, Self Care, Work and Panic presets, duration and approval editors, session start, active countdown, approved app launcher, check-in/extension, breathing, history, challenges, recovery and end controls, permission, accessibility and Do Not Disturb guidance, active blocking overlay. Work preset and Working Mode are different routes. |
| `BackupHost`, `BackupDashboard` | Backup size and storage, scope, destination, schedule and automatic backup, progress, cancellation, archive verification, recovery, selective restore and failure. Check wallpaper editor and backup host windows independently of the Home palette. |
| `SettingsHome`, `core/ui/SettingsCategory` | Privacy & Security, Gallery & Vault, Browser, VPN, Nova Brain, AI editing, Appearance, Updates & About. Include auto-lock, biometrics, recovery, screenshot/privacy shield, black screen, screen pinning, Home startup, diagnostics, settings reset, connection/provider consent and owner preview controls when available. Debug / Acceptance is conditional. |
| Updater | Installed version and licences, automatic/manual check, last check, current, unavailable, failed and available states, release detail, download, integrity failure and Android installer handoff. Visual evidence alone cannot verify certificate, version, signature or production availability. |

## Browser ownership

| Surface | Boundary |
| --- | --- |
| Primary browser and private web apps | `NativeBrowserFacade` retains a Browser V1 label and route. `MainActivity.Route.BROWSER` delegates Primary to `BrowserV2ProductionDestination` and `BrowserV2Home`. Legacy `ui/PrivateBrowser.BrowserHome` still exists, with no direct production invocation found in the main source scan. Keep its tests distinct from V2 evidence. |
| Protected browser variants | `HiddenBrowserHome` and separate `HiddenVpnBrowserActivity` cover protected browsing presentations. Account separately for Tor Only, VPN + Tor and VPN Only, connection indicators, paused, unavailable, interrupted and closed sessions, protected dialogs and private app presentation. This is an interface boundary review only. |
| Shared app-controlled chrome | Check address/search, home, tabs, bookmarks, history, toolbar, normal/app-style modes, mobile/desktop, privacy, blocking, VPN status, diagnostics, permissions, authentication, script dialogs, pop-ups, uploads, Vault and system pickers, screenshots, downloads, player/full-screen, session restore and renderer failure. |
| Hosted surfaces | WebView page pixels, CSS, embedded controls, page-owned prompts and media vary by provider. Android and external apps own document selection, chooser, package installer, credentials, external editing, device settings and keyboard. Test transitions and readable surrounding chrome without claiming a site or system-wide recolour. |

## Roadmap and example screens

The [master plan](NOVAOS_2_0_MASTER_PLAN.md) and `home2/VisualFoundation.visualGroups` distinguish registered features from illustrative screens. Check the Primary design catalogue, drawer tiles, module tabs, example detail, Back and any explicit handoff to a real tool. Fictional examples provide no evidence of device data, live integrations or permissions.

- Core examples cover Nova Health, Notes, Files, Calendar, Tasks, Clipboard and Time.
- Privacy examples cover Keys, App Permissions, Privacy Dashboard, Spaces and Sanctuary.
- AI examples cover People, Nova AI and Nova AI Search. The Chat Lite Beta placeholder in `PreviewUi` does not establish a working chat service.
- System examples cover Desktop Mode, Control Centre 2.0, Themes Studio, Lock Screen Studio and PiP Controls.
- Utilities examples cover Contacts, Notifications, Media, Download Manager, Screen Recorder, Share Hub, Automations, App Usage, Update Centre and Browser Privacy.

Lock, Health, Privacy and Utilities have no standalone registration in `NovaSystemRegistry` at this review. Real Mind, launcher usage settings, notification review, media, sharing, update and core app routes have separate owners above. A matching title in the catalogue is insufficient evidence of a live module.

## Explicit colours and independent drawing

These are review locations for literal colours, custom palettes, overlays and generated graphics. They include intentional contrast masks and media backgrounds. A literal alone is neither a defect nor proof of readability.

| Source area | Review locations |
| --- | --- |
| Shared | `PrivateGalleryTheme`, `NovaChrome`, `MainActivity`, `NovaBlackScreenController`, `PrivacyWindowTracker`, `HiddenBrowserCaptureGuard`. Verify status-bar contrast, blackout, protected transition and window backgrounds. |
| Launcher | `LauncherStudioTheme`, `LauncherThemeClock`, `LauncherThemesStudio`, `LauncherSetup`, `LauncherSettings`, `LauncherLibrary`, `LauncherSharedDock`, `LauncherLiveWidgets`, `LauncherIconGestures`, `LauncherSmartFolderPresentation`, `LauncherAppDirectory`, `NovaLauncherActivity`, `NovaLauncherScreen`, `NovaDesktopHome`, `NovaDrivingHome`. Check white labels, wallpaper scrims, accents, drag indicators, road signs and icons. |
| Communication | `GuardianTheme`, `GuardianBrand`, `GuardianInboxActivity`, `GuardianMessageShare`, `GuardianSafeNotifications`, `WhatsUpBrand`, `WhatsUpScreen`, `IntelligenceScreen`. Check brand marks, risk colours, bubbles, muted text, shared images and notifications. |
| Workspace | `PreviewUi`, `PolishedShellUi`, `NovaLockEntry`, `HiddenSpaceDashboard`, `BackupDashboard`, `NovaMedia`, `MindUi`, `StoreUi`, `SanctuaryHome`, `SanctuaryBlockingOverlay`, `WallpaperUi`, `WidgetUi`, Arcade boards and visual design modules. |
| Browser and media | `BrowserModalSurfaces`, `BrowserV2Home`, `BrowserVideoFullscreen`, `HiddenVpnBrowserActivity`, `PrivateAppControls`, `CameraFocusOverlay`, `VaultCameraScreen`, `FullscreenMediaViewer`, `ViewerToolbar`, `PrivateVideoPlayer`, `PhotoEditor`, `EditorMaskCanvas`, `MediaOperationDialogs`, `ProtectedDocumentPage`. Check black video beds, masks, focus markers and overlays against both bright and dark content. |
| Other rendering | Platform dialogs and notifications, AppWidget RemoteViews, camera and video surfaces, image and PDF renderers, thumbnails, report output, external app artwork, wallpaper and exported assets. Review navigation, contrast and ownership separately from source pixels. |

## Evidence plan and limits

Existing test sources identify candidate checks. They establish no pass on this tree until executed and tied to the tested revision, device configuration, reports and captures. The Build 102 preview source-set name persists in later development. Only its actual contents and run inputs determine relevance.

The [Build 104 collector](../../scripts/collect_novaos_build104_preview.py) defines the focused run. Compare its required snapshot and functional methods and exact capture names against the receipt. Planned captures include both appearance selections, launcher, edit grid and widgets on cover and inner screens, Control Centre and systems, Driving and Desktop Home, Sanctuary selection and active session, Guardian dashboard and Inbox, Notification Centre, What's Up conversations, Overview, thread, reveal/conceal, trust and opening settings, and Ask Nova. Its behavioural checks include saved chat isolation, in-progress Intelligence gestures, notification routing and account separation. The broader test candidates below extend outside this focused selection.

| Area | Candidate focused evidence | Remaining gap |
| --- | --- | --- |
| Shared appearance | `NovaAppearance104Test` switches palette roles and checks persistence and launcher state. `SanctuaryAppearance104Test` exercises saved duration and active session. | A token assertion covers neither all nested themes nor all actual pixels. Capture settings, dependent routes and the separate blocking overlay in both modes. |
| Launcher and systems | `NovaOsBuild102PreviewTest`, `NovaLauncher103GridTest`, `NovaLauncherWidget103Test`, `LauncherHomeLibraryPager73UiTest`, `LauncherThemesStudioUiTest`, `ControlCentreAndroid17Test`, `WorkingModeUiTest`, `DesktopModeUiTest`, `WaveBNavigationTest`. | Confirm retained IDs, actual provider behaviour, transitions, real driving inputs, keyboard, mouse and external display on supported hardware. |
| Guardian and communication | `GuardianInbox77UiTest`, `GuardianFoldNotificationTest`, `WhatsUpLauncherTest`, `IntelligenceLauncherUiTest`, `IntelligenceWorkspaceTest`, `NovaBrain87UiTest`. | Check real notification entry, profile boundaries and resumed state. Mid-drag assertions and resized Compose viewports cannot measure physical hinge behaviour or cold-process frame timing. |
| Auth, workspace and utilities | `DiscreetPinUnlockTest`, `PinViewportTest`, `Home2IntegrationTest`, `HiddenSpaceDashboardUiTest`, `CalculatorUiTest`, `ArcadeUiTest`, `MindForegroundLifecycleTest`, `SanctuaryUiTest`, `BackupUi62Test`, `VisualFoundationTest`. | Exercise each real core app and protection boundary independently. No blanket coverage of every empty, denied, error, restored and populated state. |
| Browser and Private Apps | `BrowserV2HomeRenderTest`, `BrowserModalSurfaces1762Test`, `BrowserWebViewPresentationProbeTest`, `HiddenBrowser17LayoutTest`, `HiddenNativeBrowserDialogs1762Test`, `HiddenVpnHandoff1762Test`, `PrivateAppsUi178Test`, `PrivateAppPresentation48Test`. | Separate app chrome, renderer, provider and OS evidence. A fixture page cannot certify arbitrary websites or real network transitions. |
| Gallery, editing, Evidence, settings and update | `GalleryProfessional171Test`, `CollectionDialogs1762Test`, `VaultCameraUiTest`, `PhotoEditorUiTest`, `EvidenceLocker68UiTest`, `EvidenceViewer69UiTest`, `MainModalInventory1762Test`, `SettingsPolish1761Test`, `Updater86UiTest`. | Check large libraries, secure transitions, external providers and updater failure paths. Existing functional/security cases do not certify appearance. |

For each applicable route compare Premium and Classic, Light and Dark, Follow system changes and retained preferences. Exercise cover and inner widths, landscape, font scaling, IME, accessibility focus, gesture and keyboard navigation, process recreation and return from external UI. Include empty, initial loading, populated, refreshing, unavailable, stale, permission denied, error/retry, disabled, protected and relocked states. Include dialogs, sheets, menus, snackbars, prompts, progress, cancellation and destructive confirmation. Use synthetic data, keep secure capture rules intact and record protected checks through behavioural assertions. Distinguish emulator results from physical Fold findings and record untested combinations explicitly.


## Premium visual pass

The Premium appearance owns shared typography, component shapes, gradients, edge highlights and segmented controls. Classic follows the existing component treatments and keeps the same actions and data.

| Surface | Direct treatment in this pass |
| --- | --- |
| Guardian and Guardian Inbox | Illuminated shield, segmented destinations, Nova Brain learning entry, layered sections, coloured protection counts and privacy-aware sender avatars. |
| Nova Intelligence | Orbital mark, date and layered briefing header, optional on-device display name, briefing panels and a dedicated connection check in settings. The incoming swipe still renders the public shell without the private briefing. |
| What's Up | Branded cover header, segmented navigation, stronger conversation hierarchy and layered cards. Existing preview eligibility, lock-screen policy and counter rules remain in their original paths. |
| App drawer, library and launcher studios | Shared launcher-panel backdrop where the screens use the panel, layered settings and provider cards, and a system-appearance picker. Home wallpaper and native widget content still come from their existing sources. |
| Sanctuary, Desktop and authenticated workspace | Sanctuary view and mode tiles, Desktop taskbar, the workspace settings shell and Backup sections use shared surfaces. The driving surface retains the high-contrast presentation. |

The inventory also records custom drawing paths. A custom surface needs its own visual check even when its activity inherits the shared theme. Keep third-party content and OS-owned surfaces out of appearance assertions. Keep protected evidence within the existing screenshot policy.
