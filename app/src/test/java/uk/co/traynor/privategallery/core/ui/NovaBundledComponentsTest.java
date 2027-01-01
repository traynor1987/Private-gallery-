package uk.co.traynor.privategallery.core.ui;

import org.junit.Test;
import java.util.HashSet;
import java.util.Set;
import static org.junit.Assert.*;

public class NovaBundledComponentsTest {
    @Test public void catalogContainsRequiredStableEntriesAndOnlyBundledStatus() {
        Set<String> ids = new HashSet<>();
        for (NovaBundledComponents.NovaBundledComponent item : NovaBundledComponents.entries) {
            assertTrue(ids.add(item.id));
            assertTrue(item.id.matches("[a-z]+(?:-[a-z]+)*"));
            assertFalse(item.title.isBlank());
            assertFalse(item.purpose.isBlank());
            assertEquals("Bundled", item.status);
            assertFalse(item.title.toLowerCase(java.util.Locale.ROOT).contains("hidden"));
            assertFalse(item.purpose.toLowerCase(java.util.Locale.ROOT).contains("hidden"));
        }
        assertTrue(ids.containsAll(Set.of("core", "whats-up", "companion", "guardian",
                "sanctuary", "photo-search", "notes", "tasks", "calendar", "backup", "update-centre")));
    }

    @Test public void everyComponentUsesActualInstalledPackageMetadata() {
        for (NovaBundledComponents.NovaBundledComponent item : NovaBundledComponents.entries) {
            assertEquals("NovaOS 2.6.11 · Build 114", item.versionLabel("2.6.11", 114));
            assertEquals("NovaOS 2.6.12 · Build 115", item.versionLabel("2.6.12", 115));
            assertEquals("Build 115", item.versionLabel(null, 115));
            assertEquals("NovaOS 2.6.12 · Build unavailable", item.versionLabel("2.6.12", 0));
            assertEquals("Version unavailable", item.versionLabel(null, 0));
        }
    }

    @Test public void onlyExactInstalledReleaseProvidesSharedChangelog() {
        assertEquals("System improvements", NovaBundledComponents.releaseNotesForInstalled(
                "2.6.11", 114, "2.6.11", 114L, "System improvements"));
        assertNull(NovaBundledComponents.releaseNotesForInstalled(
                "2.6.11", 114, "2.6.12", 115L, "System improvements"));
        assertNull(NovaBundledComponents.releaseNotesForInstalled(
                "2.6.11", 114, "2.6.11", 115L, "System improvements"));
        assertNull(NovaBundledComponents.releaseNotesForInstalled(
                "2.6.11", 114, "2.6.11", null, "System improvements"));
        assertNull(NovaBundledComponents.releaseNotesForInstalled(
                "2.6.11", 114, "2.6.11", 114L, ""));
    }

    @Test public void internalAccessNotesAreNotRepublishedOnComponentPages() {
        for (String notes : ListWith.internalAccessNotes()) {
            assertNull(NovaBundledComponents.releaseNotesForInstalled(
                    "2.6.11", 114, "2.6.11", 114L, notes));
            assertNull(NovaBundledComponents.publicReleaseNotes(notes));
        }
    }

    private static class ListWith {
        static String[] internalAccessNotes() {
            return new String[]{"Hidden Space", "Secret entry", "Concealed interface",
                    "Version tap", "Installed taps", "Tap sequence"};
        }
    }
}
