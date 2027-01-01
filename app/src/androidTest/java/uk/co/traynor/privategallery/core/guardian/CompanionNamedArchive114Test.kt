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
import uk.co.traynor.privategallery.core.companion.CompanionMessageTarget
import uk.co.traynor.privategallery.launcher.whatsUpConversationEntries

/** Uses actual encrypted capture persistence and the production target selector over
 * the same redacted projection used by GuardianCaptureStore. No listener, provider
 * configuration, fake capture authority, or network operation is created. */
@RunWith(AndroidJUnit4::class)
class CompanionNamedArchive114Test {
    @Test fun encryptedArchiveTargetsExactPrivateNameWithoutExposingProjectionOrSubstitutingNewerThread() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "synthetic-114-named-" + UUID.randomUUID())
        check(root.mkdir())
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
        }
        try {
            val now = guardianInboxClock(context)
            val days = GuardianCapture.retention(context)
            val archive = GuardianCaptureStore(context)
            fun add(profile: Long, account: String, shortcut: String, name: String?, time: Long, text: String) {
                val captured = archive.append(GuardianCaptureEvent(profile, "shortcut:$shortcut", now.wall,
                    listOf(GuardianCaptureEntry(time, "synthetic-$shortcut", text, displayName = name)),
                    captureAccount = account), days, now.wall, assess = false, clock = now)
                assertTrue(captured.allDurable)
            }
            add(0L, "MAIN_WHATSAPP", "main-leo", "Synthetic Leo", now.wall - 3000, "Synthetic wrong account")
            add(11L, "DUAL_MESSENGER", "friends-leo", "Synthetic Leo (2 new messages)",
                now.wall - 2000, "Synthetic shopping request")
            add(11L, "DUAL_MESSENGER", "friends-bob", "Synthetic Bob", now.wall - 1000, "Synthetic newer unrelated")
            add(11L, "DUAL_MESSENGER", "unnamed", null, now.wall, "Synthetic no name")
            fun projection() = whatsUpConversationEntries(GuardianCaptureStore(context).whatsUpRows(days, now),
                showSenders = false)
            fun target(question: String) = checkNotNull(CompanionMessageTarget.parse(question))
            val query = target("What did Synthetic Leo ask me to buy on Friends WhatsApp?")
            val redacted = projection()
            assertEquals(4, redacted.size)
            assertTrue(redacted.all { it.title == "Captured conversation" && it.avatarInitials == null && it.avatarPhone == null })
            // Regression witness: the previous selector compared target names to
            // the deliberately generic presentation title and always missed Leo.
            assertTrue(query.shortlist(redacted, { it.captureAccount }, { it.title }).isEmpty())
            val selected = companionContextTargetThreads(redacted, query).single()
            assertEquals("DUAL_MESSENGER", selected.captureAccount)
            assertEquals("shortcut:friends-leo", selected.messages.single().conversation?.conversation)
            assertEquals("Captured conversation", selected.title)
            assertNull(selected.preview)
            assertNull(selected.avatarInitials)
            assertNull(selected.avatarPhone)
            assertEquals(listOf(selected), companionContextTargetThreads(listOf(selected), query))
            assertTrue(companionContextTargetThreads(redacted,
                target("What did Synthetic Leo ask me to buy?")).isEmpty())
            assertTrue(companionContextTargetThreads(redacted,
                target("Analyse conversation with Captured conversation on Friends WhatsApp")).isEmpty())
            assertEquals(3, companionContextTargetThreads(redacted,
                target("Analyse latest Friends WhatsApp conversation")).size)
            // A second matching retained grouping in the exact source must make
            // the named lookup ambiguous, even if that grouping is concealed.
            add(11L, "DUAL_MESSENGER", "friends-leo-duplicate", "Synthetic Leo",
                now.wall - 500, "Synthetic ambiguous same-source contact")
            val duplicate = projection().single {
                it.messages.singleOrNull()?.conversation?.conversation == "shortcut:friends-leo-duplicate"
            }
            assertTrue(duplicate.stableId in archive.setWhatsUpConversationConcealed(duplicate.stableId, duplicate.sourceIds, true))
            val withConcealedDuplicate = projection()
            assertTrue(companionContextTargetThreads(withConcealedDuplicate, query).isEmpty())
            assertTrue(root.walkTopDown().any { it.isFile && it.extension == "enc" })
            assertTrue(root.walkTopDown().filter { it.isFile && it.extension == "enc" }.none {
                it.readBytes().decodeToString().contains("Synthetic shopping request")
            })
        } finally {
            assertTrue(root.deleteRecursively())
        }
    }
}
