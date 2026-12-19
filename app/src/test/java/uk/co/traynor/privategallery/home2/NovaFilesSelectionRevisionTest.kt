package uk.co.traynor.privategallery.home2

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NovaFilesSelectionRevisionTest {
    @Test fun changedProviderObservedIdentityOrMetadataRetiresSelection() {
        val selected = NovaFile("opaque-id", "report.txt", "text/plain", 41L, 500L, 3)
        assertTrue(selected.matchesSelection(selected.copy()))
        listOf(selected.copy(id = "other"), selected.copy(name = "new.txt"),
            selected.copy(mimeType = "application/pdf"), selected.copy(bytes = 42L),
            selected.copy(modified = 501L), selected.copy(flags = 1),
            selected.copy(bytes = null), selected.copy(modified = null)).forEach {
            assertFalse(selected.matchesSelection(it))
        }
    }

    @Test fun unknownMetadataCannotBeInventedOrTreatedAsKnownRevision() {
        val selected = NovaFile("id", "untimed", "text/plain", null, null, 0)
        assertTrue(selected.matchesSelection(selected.copy()))
        assertFalse(selected.matchesSelection(selected.copy(bytes = 0L)))
        assertFalse(selected.matchesSelection(selected.copy(modified = 0L)))
    }
}
