package uk.co.traynor.privategallery.launcher;

import java.util.List;

/** A convenience handoff only; the normal launcher performs all actual launch authorization. */
final class NovaLensSystemHandoffPolicy {
    private NovaLensSystemHandoffPolicy() {}

    static String select(boolean normalHomeAllowed, List<String> currentProfileSettings) {
        if (!normalHomeAllowed || currentProfileSettings == null) return null;
        String selected = null;
        for (String candidate : currentProfileSettings) {
            // Recognize only the actual canonical Android Settings main launcher component.
            // Profile suffixes, look-alike packages and settings subactivities are excluded.
            if (!"com.android.settings/.Settings".equals(candidate)
                    && !"com.android.settings/com.android.settings.Settings".equals(candidate)) continue;
            if (selected != null && !selected.equals(candidate)) return null;
            selected = candidate;
        }
        return selected;
    }
}
