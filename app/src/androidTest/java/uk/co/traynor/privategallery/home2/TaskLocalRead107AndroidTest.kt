package uk.co.traynor.privategallery.home2

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.KeyStore
import java.time.LocalDate
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.backup.BackupPolicy
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.home2.TaskAssistantLocalReview.State.*

class TaskLocalRead107AndroidTest {
    private class Fixture : AutoCloseable {
        private val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "task-local-review-${UUID.randomUUID()}")
        val context = object : ContextWrapper(base) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "hidden").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
        private val key = ByteArray(32) { 27 }
        private val owner = Any()
        val access = EvidenceAccess.primary(context, owner, { owner }, { true }, { key.copyOf() }, Any())
        val space = SpaceContext(context, access)
        private val prefix = AndroidTaskLocalDurableConsent.PREFIX +
            AndroidTaskLocalDurableConsent.sha(space.storageScope().encodeToByteArray()) + "_"
        fun file() = root.walkTopDown().single { it.isFile && it.name ==
            "prefs-${AndroidTaskLocalDurableConsent.sha(AndroidTaskLocalDurableConsent.NAMESPACE.encodeToByteArray())}.enc" }
        override fun close() {
            space.close(); access.close(); key.fill(0)
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            store.aliases().toList().filter { it.startsWith(prefix) }.forEach(store::deleteEntry)
            root.deleteRecursively()
        }
    }

    @Test fun restrictiveMigrationExactReadReopenRevokeAndReplay() = Fixture().use { f ->
        val library = NovaTaskLibrary(f.space)
        assertNotNull(library.save(library.read(), listOf(
            NovaTask(UUID.randomUUID().toString(), "Fixture bread", due = LocalDate.of(2026,12,22)),
            NovaTask(UUID.randomUUID().toString(), "Fixture bread other"),
        )))
        val foreground = java.util.concurrent.atomic.AtomicBoolean(true)
        val legacy = f.space.taskAssistantDenialReview()
        val review = TaskAssistantLocalReview(f.space, legacy, foreground::get)
        val (initialResult, oldAsk) = try {
            assertEquals(LEGACY_DENY_REQUIRED, review.state())
            assertNull(review.readExact("Fixture bread", true, review.captureReadEpoch()) { true })
            assertFalse(review.resetToAsk(true) { true })
            assertFalse(review.recordLegacyDeny(false) { true })
            assertTrue(review.recordLegacyDeny(true) { true })
            assertEquals(MIGRATION_REQUIRED, review.state())
            assertFalse(review.resetToAsk(true) { true })
            assertTrue(review.migrateDeny(true) { true })
            assertEquals(DENY, review.state())
            assertFalse(review.resetToAsk(false) { true })
            assertNull(review.readExact("Fixture bread", true, review.captureReadEpoch()) { true })
            assertTrue(review.resetToAsk(true) { true })
            assertEquals(ASK, review.state())
            val previousAsk = f.file().readBytes()
            assertNull(review.readExact("Fixture bread", false, review.captureReadEpoch()) { true })
            val initial = checkNotNull(review.readExact("Fixture bread", true, review.captureReadEpoch()) { true })
            assertEquals(listOf("Fixture bread"), initial.rows.map { it.title })
            assertTrue(review.resultCurrent(initial))
            foreground.set(false)
            assertFalse(review.resultCurrent(initial))
            foreground.set(true)
            assertFalse(review.resultCurrent(initial))
            initial to previousAsk
        } finally { review.close(); legacy.close() }
        try {
            SpaceContext(f.context, f.access).use { fresh ->
                fresh.taskAssistantDenialReview().use { reopenedLegacy ->
                    TaskAssistantLocalReview(fresh, reopenedLegacy) { true }.use { reopened ->
                        assertEquals(ASK, reopened.state())
                        assertFalse(reopened.resultCurrent(initialResult))
                        assertNull(reopened.readExact("Fixture bread", false, reopened.captureReadEpoch()) { true })
                        val next = checkNotNull(reopened.readExact("Fixture bread", true, reopened.captureReadEpoch()) { true })
                        assertTrue(reopened.resultCurrent(next))
                        reopened.retireView()
                        assertFalse(reopened.resultCurrent(next))
                        assertTrue(reopened.revoke(true) { true })
                        assertEquals(DENY, reopened.state())
                        assertNull(reopened.readExact("Fixture bread", true, reopened.captureReadEpoch()) { true })
                        val denied = f.file().readBytes()
                        try {
                            f.file().writeBytes(oldAsk)
                            assertEquals(UNAVAILABLE, reopened.state())
                            assertFalse(reopened.resetToAsk(true) { true })
                            assertNull(reopened.readExact("Fixture bread", true, reopened.captureReadEpoch()) { true })
                            f.file().writeBytes(denied)
                        } finally { denied.fill(0) }
                    }
                }
            }
        } finally { oldAsk.fill(0) }
        assertEquals(2, library.read().tasks.size)
        assertFalse(BackupPolicy.allowed(AndroidTaskLocalDurableConsent.NAMESPACE, "primary"))
        assertFalse(BackupPolicy.allowed(AndroidTaskLocalDurableConsent.NAMESPACE, "hidden"))
        Unit
    }
}
