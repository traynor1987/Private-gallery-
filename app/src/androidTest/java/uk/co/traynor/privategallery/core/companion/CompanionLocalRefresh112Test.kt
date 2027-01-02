package uk.co.traynor.privategallery.core.companion

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Uses only an isolated chat and consent fixture. Primary record data is never read,
 * no user capture is touched, and no provider request can be constructed. */
@RunWith(AndroidJUnit4::class)
class CompanionLocalRefresh112Test {
    @Test fun optedInRefreshRestoresIntentNotResultAndRechecksScope() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        // Bind process-global Sanctuary state to the genuine app before opening isolated fixtures.
        check(companionChatAuthority(base)) { "Synthetic acceptance requires an unlocked ordinary Home device" }
        val nonce = UUID.randomUUID().toString()
        val root = File(base.cacheDir, "synthetic-local-refresh-$nonce")
        check(root.mkdir())
        val prefsName = "synthetic_companion_scope_$nonce"
        val isolated = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                base.getSharedPreferences(if (name == "nova_companion_local_access") prefsName else name, mode)
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val chats = mutableListOf<CompanionChat>()
        val sidecar = File(root, "nova-launcher-local-refresh-v1.enc")
        suspend fun open() = withContext(Dispatchers.Main.immediate) {
            CompanionChat(isolated, scope) { true }.also {
                chats += it
                it.restoreRemembered()
            }
        }
        suspend fun ready(chat: CompanionChat) = withTimeout(15_000L) {
            chat.current.first { it.memoryReady && !it.memorySaving }
        }
        suspend fun query(chat: CompanionChat, text: String) : CompanionChat.State {
            withContext(Dispatchers.Main.immediate) { chat.send(text) }
            return withTimeout(15_000L) {
                chat.current.first { !it.busy && it.localResult?.question == text }.also {
                    assertNull(it.review)
                    assertTrue(it.exchanges.isEmpty())
                }
            }
        }
        try {
            val first = open()
            assertNull(ready(first).memoryId)
            assertTrue(query(first, "Any reminders?").localResult!!.answer.contains("access is off"))
            assertFalse(sidecar.exists())
            withContext(Dispatchers.Main.immediate) { first.enableMemory() }
            val thread = checkNotNull(ready(first).memoryId)
            assertTrue(query(first, "Any reminders?").localResult!!.answer.contains("access is off"))
            assertTrue(sidecar.isFile)
            assertFalse(sidecar.readBytes().decodeToString().contains("REMINDERS"))
            assertFalse(sidecar.readBytes().decodeToString().contains("access is off"))
            withContext(Dispatchers.Main.immediate) { first.retire() }
            val reopened = open()
            val restored = ready(reopened)
            assertEquals(thread, restored.memoryId)
            assertNull(restored.localResult)
            assertTrue(restored.exchanges.isEmpty())
            // New consent changes a genuine local response without reading records.
            withContext(Dispatchers.Main.immediate) {
                reopened.setLocalAccess(CompanionLocalData.Access.REMINDERS, true)
            }
            val fresh = query(reopened, "Now?")
            assertTrue(fresh.localResult!!.answer.contains("Unlock Nova Space"))
            assertEquals(CompanionLocalIntent.REMINDERS, fresh.localPrimaryIntent)
            // Revocation does not restore yesterday's answer or expose anything.
            withContext(Dispatchers.Main.immediate) {
                reopened.setLocalAccess(CompanionLocalData.Access.REMINDERS, false)
            }
            assertTrue(query(reopened, "Now?").localResult!!.answer.contains("access is off"))
            withContext(Dispatchers.Main.immediate) { reopened.newChat() }
            assertNotEquals(thread, ready(reopened).memoryId)
            assertFalse(sidecar.exists())
            withContext(Dispatchers.Main.immediate) { reopened.retire() }
            val clean = open()
            ready(clean)
            assertTrue(query(clean, "Now?").localResult!!.answer.contains("Tell me which local"))
            // 115: an explicitly qualified message request must retire an earlier
            // global refresh marker, including offline and across a fresh controller.
            var currentChat = clean
            for (qualified in listOf("Check my SMS messages", "Any new messages on Friends WhatsApp offline",
                    "Check my SMS messages on Friends WhatsApp")) {
                assertTrue(query(currentChat, "Check my messages offline").localResult!!.answer.contains("access is off"))
                assertTrue(sidecar.isFile)
                query(currentChat, qualified)
                assertFalse("Prior global refresh must be retired for $qualified", sidecar.exists())
                assertTrue(query(currentChat, "Now?").localResult!!.answer.contains("Tell me which local"))
                val retainedThread = ready(currentChat).memoryId
                withContext(Dispatchers.Main.immediate) { currentChat.retire() }
                currentChat = open()
                assertEquals(retainedThread, ready(currentChat).memoryId)
                assertTrue(query(currentChat, "Now?").localResult!!.answer.contains("Tell me which local"))
            }
            withContext(Dispatchers.Main.immediate) { currentChat.disableMemory() }
            assertNull(ready(currentChat).memoryId)
            assertFalse(sidecar.exists())
        } finally {
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                chats.forEach { it.retire() }
                scope.cancel()
            }
            base.deleteSharedPreferences(prefsName)
            check(root.deleteRecursively())
        }
    }
}
