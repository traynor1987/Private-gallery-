# Build 106 Modern Workspace audit

The library reads the same built-in applications, core apps, saved shortcut records and folder layout as Legacy Home. Search uses the current authenticated space's in-memory catalogue. It searches app titles, descriptions, categories and folder membership. Shortcut options edit the existing records.

| Legacy inventory | Modern location |
| --- | --- |
| Gallery, Vault, Camera, Downloads, Collections, Favourites, Recently Deleted, Photo Editor and AI Edit | Gallery & media. Device Gallery and the encrypted gallery are also on the Space dashboard. |
| Notes, Tasks, Calendar, Files and Clipboard | Productivity. Hidden Files continues opening the encrypted Hidden file view. |
| Evidence Locker, Settings and Nova Backup | Privacy & security. Space Management also opens the same Settings menu. |
| Browser V1, Private Apps, Nova Store and Nova Chat Lite | Web & private apps. Browser V1 and Chat Lite carry Beta labels. |
| Saved Primary web apps | Web & private apps. Owners can also reach pinned and grouped shortcuts through Shortcuts & folders. |
| Hidden Browser, Tor Browser and Private Apps | Web & private apps, subject to the existing authenticated networking gates. Saved Hidden web apps remain under Private Apps in the isolated browser. |
| Nova Mind, Calm Now and Nova Sanctuary | Health & wellbeing. |
| Nova Calculator, Widget Centre, Nova Search, Wallpaper, Home settings, app recents, Quick panel and Nova events | Utilities. Home layout tools preserve pages, Dock, folders, widgets and wallpaper settings. |
| Nova Arcade, 2048, Sudoku and Snake | Games. |
| NovaOS Labs catalogue and its individual concepts | Labs in Primary. Concept entries use the existing catalogue. Health & Mind also has its working shortcut in Health & wellbeing. |

Primary sees its own Vault and Device Gallery. Hidden also offers its encrypted gallery, Favourite Photo and a Primary Gallery transfer view. Primary Gallery access from Hidden requests independent Primary authentication. Hidden-private browser data stays in the isolated browser and Primary web shortcuts cannot enter the Hidden library.

Device Gallery keeps Android's media and Photo Picker permissions. Device copies and moves use verified encrypted imports. A move offers Android deletion confirmation only for verified sources. In the authenticated Primary-to-Hidden transfer view, a verified Hidden copy allows the Primary original to enter Recently Deleted. Failed items retain originals. The existing Hidden restore, collection, import and export operations remain available from Gallery.

The dashboard cog and Space settings card open the complete Settings menu. Appearance uses each space's existing encrypted layout and tone preferences. System appearance and Legacy Home layout tools keep their separate established settings. Settings category links, permission controls, browser preferences, diagnostics challenges and updater actions retain their existing routes. Hidden Settings shows its own browser, backup, timeout and appearance controls. Primary VPN profiles, AI configuration, biometric status and recovery details stay in Primary Settings. The Modern tab bar replaces the app-owned Home, Back and Recents row where the workspace owns navigation. Android Back, secure dialogs, full-screen media controls and browser page controls keep their own roles. Panic Exit uses the existing immediate action.

## Nested settings audit

| Settings category | Controls and presentation |
| --- | --- |
| Appearance | Select Modern Workspace or Legacy Home with visual preview cards. System, Light and Dark use the same selection components. Home layout tools open from a card. |
| Privacy & Security | Retains PIN change, biometrics, recovery, auto-lock, Panic Exit settings, screen capture and protected settings. Hidden backup opens from a card. Timeout rows and authentication dialogs keep their existing controls. |
| Gallery & Vault | Retains storage information and directs owners to the controls in the gallery, vault and camera. |
| Browser | Retains search, history, browsing data and connection settings. Hidden uses its own browser panel and data. |
| VPN | Retains WireGuard toggles, profile import and the compact Use and Remove actions beside each eligible profile. Hidden opens its own connection controls. |
| Nova Brain and AI editing | Retains the provider and consent screens inside the Settings navigation. In Hidden Space these categories show an authentication-gated route to Primary Settings. |
| Updates & About | Retains installed version, updater actions and licences. The separately installed Test Edition shows its own update notice. |
| Debug / Acceptance | Retains the protected diagnostics challenge and existing diagnostics controls. |

The library inventory test checks every Legacy built-in and Labs concept, saved shortcuts, folder search and Hidden exclusions. The signed install journey exercises the library at compact and expanded Android widths, settings and back navigation, gallery access, scoped authentication and encrypted transfers with synthetic media. The expanded emulator width checks the layout adaptation used on inner displays.

## Verification

The signed Test Edition and the Production configuration signed with a disposable QA key both passed the Android 17 journey from a fresh install. The journey confirmed the recovery key, opened the workspace, exercised the compact and expanded layouts, saved appearance choices, restored an encrypted archive, and copied a synthetic photo and video from Device Gallery. After independent Primary authentication, it moved both items from Primary to Hidden, verified the encrypted Hidden copies byte for byte, and checked that the Primary originals were in Recently Deleted. It also checked that Panic Exit returned to the lock screen. Both emulator crash buffers were empty. [Signed Android verification](https://github.com/traynor1987/Private-gallery-/actions/runs/49957133583)

All 44 focused JVM checks passed. Full Production-configuration lint passed separately with an isolated QA key. The Test Edition lint report contained eight reviewed findings caused by its intentionally restricted manifest. The existing Test Edition lint checker accepted the hosted assemble and lint receipts together. The workflow now keeps both receipts and retains its disposable key through lint before deleting it.

The original signed installer crashed on workspace launch when Android rejected a persisted Recently Deleted cleanup job. The isolated package excludes the boot permission required by a persisted job. The corrected Test Edition schedules that job for the current boot. [Original crash reproduction](https://github.com/traynor1987/Private-gallery-/actions/runs/49928957553)

The signed Android checks ran on emulators. The Cover and inner layouts were checked at compact and expanded Android viewport widths.
