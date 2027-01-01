package uk.co.traynor.privategallery.core.companion

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Recreate the actual controller over an isolated encrypted archive. This deliberately
 * uses a local reminder command and never confirms the reminder or a provider request. */
@RunWith(AndroidJUnit4::class)
class CompanionContinuity111Test {
    @Test fun optInReopensOnlyCompletedDialogueWithoutRestoringActionAuthority() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "synthetic-companion-" + UUID.randomUUID())
        check(root.mkdir())
        val isolated = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val question = "Remind me to buy milk tomorrow at 12:30"
        val controllers = mutableListOf<CompanionChat>()
        suspend fun open(): CompanionChat = withContext(Dispatchers.Main.immediate) {
            CompanionChat(isolated, scope) { true }.also {
                controllers.add(it)
                it.restoreRemembered()
            }
        }
        suspend fun settled(chat: CompanionChat) = withTimeout(15000L) {
            chat.current.first { it.memoryReady && !it.memorySaving }.also {
                assertFalse(it.memoryError)
                assertNull(it.review)
            }
        }
        try {
            val home = open()
            assertNull(settled(home).memoryId)
            withContext(Dispatchers.Main.immediate) { home.enableMemory() }
            val thread = checkNotNull(settled(home).memoryId)
            withContext(Dispatchers.Main.immediate) {
                home.send(question)
                assertTrue(home.current.value.memorySaving)
                assertTrue("Uncommitted exchange must not be displayed", home.current.value.exchanges.isEmpty())
            }
            val sent = settled(home)
            assertEquals(question, sent.exchanges.single().question)
            assertFalse(sent.exchanges.single().cloud)
            assertNotNull(sent.reminder)
            val minimizeReady = CompletableDeferred<CompanionChat.State>()
            withContext(Dispatchers.Main.immediate) {
                home.send("Add it, please!")
                assertTrue(home.current.value.memorySaving)
                home.minimizeWhenSettled { minimizeReady.complete(home.current.value) }
                assertFalse("Explicit minimize must wait for encrypted commit", minimizeReady.isCompleted)
            }
            val confirmed = withTimeout(15000L) { minimizeReady.await() }
            assertFalse(confirmed.memorySaving)
            assertFalse(confirmed.memoryError)
            assertSame(sent.reminder, confirmed.reminder)
            assertEquals(2, confirmed.exchanges.size)
            assertFalse(confirmed.exchanges.last().cloud)
            assertTrue(confirmed.exchanges.last().answer.contains("Nothing has been saved"))
            val file = File(root,"nova-launcher-conversation-v1.enc")
            assertTrue(file.isFile)
            assertFalse(file.readBytes().decodeToString().contains("buy milk"))
            val blocked = open()
            assertTrue(blocked.current.value.anotherPanelOpen)
            assertTrue(blocked.current.value.exchanges.isEmpty())
            withContext(Dispatchers.Main.immediate) { blocked.retire(); home.retire() }
            val other = open()
            val restored = settled(other)
            assertEquals(thread, restored.memoryId)
            assertEquals(confirmed.exchanges, restored.exchanges)
            assertNull(restored.reminder)
            withContext(Dispatchers.Main.immediate) { other.newChat() }
            val fresh = settled(other)
            assertNotEquals(thread, fresh.memoryId)
            assertTrue(fresh.exchanges.isEmpty())
            withContext(Dispatchers.Main.immediate) { other.retire() }
            assertTrue(settled(open()).exchanges.isEmpty())
        } finally {
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                controllers.forEach { it.retire() }
                scope.cancel()
            }
            check(root.deleteRecursively())
        }
    }
}
