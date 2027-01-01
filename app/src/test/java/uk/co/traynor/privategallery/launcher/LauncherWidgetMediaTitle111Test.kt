package uk.co.traynor.privategallery.launcher

import org.junit.Assert.*
import org.junit.Test

class LauncherWidgetMediaTitle111Test {
    private val music = LAUNCHER_YOUTUBE_MUSIC_WIDGET_PACKAGE
    @Test fun actualProviderTitleAndArtistAreUsedWithoutUnrelatedMedia() {
        val session = LauncherWidgetSession(music, true, "Example song", "Example artist")
        val unrelated = LauncherWidgetSession("example.other", true, "Other", "Other artist")
        assertEquals("Example song · Example artist", selectLauncherWidgetTrack(music, listOf(session, unrelated))?.label)
        assertNull(selectLauncherWidgetTrack("example.other", listOf(session, unrelated)))
        assertNull(selectLauncherWidgetTrack(music, listOf(unrelated)))
    }

    @Test fun missingOrAmbiguousMetadataDoesNotInventTitles() {
        assertNull(selectLauncherWidgetTrack(music, listOf(LauncherWidgetSession(music, true, null, "Artist"))))
        assertNull(selectLauncherWidgetTrack(music, listOf(
            LauncherWidgetSession(music, true, "First", null),
            LauncherWidgetSession(music, true, "Second", "Artist"))))
        assertEquals("Title", selectLauncherWidgetTrack(music, listOf(
            LauncherWidgetSession(music, false, "Title\n", null)))?.label)
    }
    @Test fun blankPrimaryMetadataFallsBackAndIdenticalCastTrackIsNotAmbiguous() {
        assertEquals("Actual display title", firstWidgetMetadata(" ", "\n", "Actual display title"))
        assertNull(firstWidgetMetadata("", "\u202E"))
        val active = LauncherWidgetSession(music, true, "Song", "Artist")
        assertEquals("Song · Artist", selectLauncherWidgetTrack(music, listOf(active, active.copy()))?.label)
        assertNull(selectLauncherWidgetTrack(music, listOf(active, active.copy(title = null))))
    }

}
