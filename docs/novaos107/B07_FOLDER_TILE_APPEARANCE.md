# Build 107 B07 — Home folder tile appearance journey

This successor to the 2 × 2 / 3 × 3 density work adds the complete local Home tile style journey:

- Launcher Settings → Folders: independent Home folder shape (match app/home mask, rounded, circle, squircle), finish (match theme, translucent glass, opaque solid), and custom six-digit RGB colour or theme colour. Apply colour is explicit. Existing opened-folder opaque toggle remains independent.
- Themes Studio: the same controls edit the draft; the same mask/finish/colour model renders its live folder preview. Existing Apply commits the draft.
- Actual regular and collapsed smart Home folder tiles use the shared visual, fit member previews to the chosen outer mask, and preserve member order, launch/tap routing, profile badges and existing access decisions. App artwork and workspace tile styling remain unchanged. Solid empty-folder glyph contrast uses luminance.
- The style is global to Home folders, not per-folder. It is saved in existing local launcher state and retained by the standalone Theme preset. Existing Build106-compatible portable layout/backup format deliberately omits these optional fields. The Settings and Themes editor disclose that portable restores require reselecting the style. A standalone Theme preset containing the new keys requires the new reader.
- Malformed optional fields recover individually for local state; malformed strict preset fields fail rather than silently applying corrupt settings.

Evidence: local Java host checks cover strict bounded RGB parsing; focused JVM codec tests verify exact local/preset roundtrip, legacy portable byte equality, independent defaults, and invalid field handling. Android Compose fixtures exercise the real settings and real regular/smart Home tiles, click routing and live draft preview on inner viewport. These Android/JVM tests are authored, not claimed executed until exact successor CI. Physical Fold 6 cover/inner visual comparison and restart/apply acceptance remain owner/device testing; full B07 and B06 aggregate notification badge certification is not claimed.
