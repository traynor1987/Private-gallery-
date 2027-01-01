package uk.co.traynor.privategallery.core.ui;

import java.util.List;
import java.util.Locale;

/**
 * Primary Updates & About presentation data. Explicit allowlist of components in the
 * same NovaOS APK, not an inventory of Android packages or authenticated spaces.
 *
 * Source basis: NovaSystemRegistry, NovaCoreApp, LauncherBuiltIn, LauncherUtility,
 * NovaUtilities, MainActivity's public settings and gallery, and the corresponding
 * compiled feature hosts. Do not infer activation or permission from inclusion.
 *
 * No separately released component version manifest exists in this APK. A component
 * label must always use actual installed package metadata supplied by the caller.
 */
public final class NovaBundledComponents {
    private NovaBundledComponents() {}

    public static final class NovaBundledComponent {
        public final String id;
        public final String title;
        public final String purpose;
        /** Packaging status only; does not imply a configured, running or verified feature. */
        public final String status = "Bundled";

        private NovaBundledComponent(String id, String title, String purpose) {
            this.id = id;
            this.title = title;
            this.purpose = purpose;
        }

        public String versionLabel(String installedVersion, long installedBuild) {
            String clean = installedVersion == null ? "" : installedVersion.trim();
            boolean validVersion = !clean.isEmpty() && clean.length() <= 80
                    && clean.codePoints().noneMatch(Character::isISOControl);
            if (installedBuild > 0) {
                return validVersion
                        ? "NovaOS " + clean + " · Build " + installedBuild
                        : "Build " + installedBuild;
            }
            return validVersion ? "NovaOS " + clean + " · Build unavailable" : "Version unavailable";
        }
    }

    private static NovaBundledComponent item(String id, String title, String purpose) {
        return new NovaBundledComponent(id, title, purpose);
    }

    /** Only known bundled entries. The catalog never queries device packages or account data. */
    public static final List<NovaBundledComponent> entries = List.of(
            item("core", "NovaOS Core", "System framework, local settings and application services."),
            item("whats-up", "What’s Up", "Unified conversation review from authorised message captures."),
            item("companion", "Nova Companion", "Personal assistant with local and authorised AI tools; setup may be required."),
            item("guardian", "Nova Guardian", "Message protection, behaviour insights and review; permissions apply."),
            item("sanctuary", "Nova Sanctuary", "Focus modes, wellbeing controls and app restrictions."),
            item("photo-search", "Nova Photo Search", "On-device photo intelligence and permitted image review; model and device requirements apply."),
            item("launcher", "Nova Home", "Home screen, app library, shortcuts and widgets."),
            item("gallery", "Nova Gallery", "Organise, review and manage permitted photos and videos."),
            item("photo-editor", "Nova Photo Editor", "Edit images with supported local and separately authorised tools."),
            item("camera", "Nova Camera", "Capture photos and videos using supported device cameras."),
            item("browser", "Nova Browser", "In-app browsing, downloads and browser controls."),
            item("vpn", "VPN", "Optional WireGuard profiles and in-app browser connection controls."),
            item("intelligence", "Nova Intelligence", "AI briefings and assistant tools with provider and consent settings."),
            item("backup", "Nova Backup", "Encrypted backup and restore tools."),
            item("update-centre", "Nova Update Centre", "Check, verify and install NovaOS updates; manage retained packages."),
            item("notifications", "Notification Centre", "Android notifications and authorised message review."),
            item("control-centre", "Control Centre", "Device controls and supported system settings."),
            item("themes", "Themes Studio", "Preview and customise Home appearance for both displays."),
            item("lock-studio", "Lock Screen Studio", "Preview styles and choose a supported Android lock wallpaper."),
            item("desktop", "Desktop Mode", "Arrange app shortcuts and workspace panels."),
            item("working", "Working Mode", "Shift tracking and the driving dashboard; permissions apply."),
            item("health", "Nova Health & Mind", "Check-ins and health records with optional Health Connect."),
            item("privacy", "Privacy Dashboard", "Review permission, protection and consent status."),
            item("permissions", "Permissions & Access", "Review Android grants and integration controls."),
            item("discover", "Discover NovaOS", "Tutorials, roadmap and version information."),
            item("utilities", "Nova Utilities", "Open bundled productivity and system tools."),
            item("notes", "Nova Notes", "Notebooks, checklists and notes."),
            item("tasks", "Nova Tasks", "Due dates, priorities and reminders."),
            item("calendar", "Nova Calendar", "Local events and schedules."),
            item("files", "Nova Files", "Find and organise permitted documents."),
            item("clipboard", "Nova Clipboard", "Save and reuse explicitly selected snippets."),
            item("contacts", "Nova Contacts", "Search and dial permitted device contacts."),
            item("share-hub", "Nova Share Hub", "Review, save and share selected text."),
            item("app-usage", "Nova App Usage", "Review observed screen time when usage access permits."),
            item("storage-intelligence", "Nova Storage Intelligence", "Review storage and local cleanup suggestions."),
            item("calculator", "Nova Calculator", "Bundled calculator utility."),
            item("arcade", "Nova Arcade", "Bundled games utility."),
            item("store", "Nova Store", "Public app and package discovery with existing install controls.")
    );

    /**
     * ReleaseMetadata describes the APK, never individual components.
     * Only an exact installed-version/build match may be presented, under a shared
     * NovaOS-release heading. A different latest release must never supply the
     * installed component's changelog. New component pages do not republish notes
     * that refer to internal access workflows; the existing updater is unchanged.
     */
    public static String releaseNotesForInstalled(
            String installedVersion, long installedBuild,
            String releaseVersion, Long releaseBuild, String releaseNotes) {
        if (installedVersion == null || installedVersion.isBlank() || installedBuild <= 0
                || releaseVersion == null || !installedVersion.equals(releaseVersion)
                || releaseBuild == null || releaseBuild != installedBuild) {
            return null;
        }
        return publicReleaseNotes(releaseNotes);
    }

    /** Presentation only; the verified update metadata remains unchanged. */
    public static String publicReleaseNotes(String releaseNotes) {
        if (releaseNotes == null || releaseNotes.isBlank() || releaseNotes.length() > 32_000) return null;
        String safe = releaseNotes.trim();
        String normalized = safe.toLowerCase(Locale.ROOT);
        if (normalized.contains("hidden") || normalized.contains("concealed")
                || normalized.contains("secret") || normalized.contains("tap sequence")
                || normalized.contains("version tap") || normalized.contains("installed taps")) {
            return null;
        }
        if (safe.codePoints().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t')) {
            return null;
        }
        return safe;
    }
}
