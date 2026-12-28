package uk.co.traynor.privategallery.core.guardian

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Isolated encrypted journal. No real gateway, user capture, or account. */
@RunWith(AndroidJUnit4::class)
class OwnerHistoryJournal112Test {
    @Test fun journalSurvivesReopenWithoutTouchingReceiptLedger() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "synthetic-history-112-" + UUID.randomUUID())
        check(root.mkdir())
        val isolated = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
        }
        try {
            val item = "synthetic-exact-capture-id"
            val journal = OwnerHistoryJournal("synthetic-grant", listOf(item, "pending-other"), 3,
                saved = 1, includesProtected = true, inFlight = true)
            assertTrue(GuardianCaptureStore(isolated).writeOwnerHistoryJournal(journal) { true })
            assertEquals(journal, GuardianCaptureStore(isolated).readOwnerHistoryJournal { true })
            assertNull(GuardianCaptureStore(isolated).readOwnerHistoryJournal { false })
            assertFalse(GuardianCaptureStore(isolated).writeOwnerHistoryJournal(null) { false })
            assertEquals(journal, GuardianCaptureStore(isolated).readOwnerHistoryJournal { true })
            val encrypted = File(root, "nova-owner-history-journal-v1.enc")
            assertTrue(encrypted.exists())
            assertFalse(encrypted.readBytes().toString(Charsets.UTF_8).contains(item))
            assertFalse(File(root, "nova-message-analysis-ledger-v1.enc").exists())
            assertTrue(GuardianCaptureStore(isolated).writeOwnerHistoryJournal(null) { true })
            assertNull(GuardianCaptureStore(isolated).readOwnerHistoryJournal { true })
        } finally {
            check(root.deleteRecursively())
        }
    }
}
