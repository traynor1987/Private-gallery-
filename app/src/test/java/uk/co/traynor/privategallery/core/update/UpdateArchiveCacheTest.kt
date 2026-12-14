package uk.co.traynor.privategallery.core.update

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateArchiveCacheTest {
    @Test
    fun retainsOneRecentRecoveryAndExcludesCurrentAndFuturePackages() {
        val old = UpdateArchive("nova-store-old.apk", 101, 1024)
        val recovery = UpdateArchive("nova-store-a.apk", 103, 4096)
        val duplicate = UpdateArchive("nova-store-b.apk", 103, 4096)
        val current = UpdateArchive("nova-store-current.apk", 104, 4096)
        val future = UpdateArchive("nova-store-future.apk", 105, 4096)
        val review = reviewUpdateArchives(listOf(future, duplicate, old, current, recovery), 104)

        assertEquals(recovery, review.recovery)
        assertEquals(listOf(duplicate, old), review.obsolete)
    }
}
