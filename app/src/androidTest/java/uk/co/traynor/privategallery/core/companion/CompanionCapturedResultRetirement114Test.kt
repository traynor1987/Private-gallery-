package uk.co.traynor.privategallery.core.companion

import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.intelligence.IntelligenceExchange
import uk.co.traynor.privategallery.core.companion.CompanionCloudConsentPolicy.Mode

/** Exercise the real controller at the post-response boundary with fictional text.
 * No captured record, network request, real user information or provider token is used. */
@RunWith(AndroidJUnit4::class)
class CompanionCapturedResultRetirement114Test {
    @Test fun revokingGeneralCloudConsentRetiresCapturedResultImmediately() = runBlocking {
        withController { chat ->
            val response = IntelligenceExchange("Fictional request", "Fictional message-derived answer")
            seedPostResponse(chat, response, captured = true)
            assertSame(response, chat.current.value.localResult)
            chat.changeCloudConsent(Mode.REVOKED)
            assertNull("Revocation must retire the captured result, not merely prevent later requests",
                chat.current.value.localResult)
            assertNull(chat.visibleLocalResult())
        }
    }

    @Test fun revokingCloudConsentDoesNotRetireAnIndependentLocalResult() = runBlocking {
        withController { chat ->
            val response = IntelligenceExchange("Local-only question", "Local-only answer")
            seedPostResponse(chat, response, captured = false)
            assertSame(response, chat.visibleLocalResult())
            chat.changeCloudConsent(Mode.REVOKED)
            assertSame(response, chat.visibleLocalResult())
        }
    }

    // The response boundary is seeded rather than using real credentials or a paid provider.
    // The assertions exercise actual public controller state, consent action and rendering gate.
    private fun seedPostResponse(chat: CompanionChat, answer: IntelligenceExchange, captured: Boolean) {
        val type = CompanionChat::class.java
        val stateField = type.getDeclaredField("state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = stateField.get(chat) as MutableStateFlow<CompanionChat.State>
        val deadline = type.getDeclaredField("contextResultDeadline").apply { isAccessible = true }
        deadline.setLong(chat, if (captured) SystemClock.elapsedRealtime() + 120_000L else 0L)
        state.value = state.value.copy(localResult = answer)
    }

    private suspend fun withController(block: (CompanionChat) -> Unit) {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val prefix = "companion-retirement114-" + UUID.randomUUID()
        val root = File(base.cacheDir, prefix).also { check(it.mkdir()) }
        val isolated = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
            override fun getSharedPreferences(name: String, mode: Int) =
                base.getSharedPreferences("$prefix-$name", mode)
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        var controller: CompanionChat? = null
        try {
            val chat = withContext(Dispatchers.Main.immediate) {
                CompanionChat(isolated, scope) { true }.also {
                    controller = it
                    it.restoreRemembered()
                }
            }
            withTimeout(15000L) { chat.current.first { it.memoryReady && !it.memorySaving } }
            withContext(Dispatchers.Main.immediate) {
                assertTrue(chat.active())
                block(chat)
            }
        } finally {
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                controller?.retire()
                scope.cancel()
            }
            val store = CompanionCloudConsentStore(isolated)
            store.replace(store.read(), Mode.REVOKED, null)
            root.deleteRecursively()
            for (key in CompanionConsentScope.values())
                base.deleteSharedPreferences("$prefix-${key.preferencesName}")
            base.deleteSharedPreferences("$prefix-nova_companion_local_access")
        }
    }
}
