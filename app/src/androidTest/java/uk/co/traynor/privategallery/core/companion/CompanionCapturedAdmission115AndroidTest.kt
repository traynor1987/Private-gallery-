package uk.co.traynor.privategallery.core.companion

import android.app.Notification
import android.app.Person
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.os.Process
import android.os.UserManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderSelection
import uk.co.traynor.privategallery.core.brain.BrainResponse
import uk.co.traynor.privategallery.core.brain.NovaBrainConfiguration
import uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore
import uk.co.traynor.privategallery.core.guardian.*
import uk.co.traynor.privategallery.intelligence.IntelligenceRequestTransport

/** Actual owner-question controller negative admission on the existing offline CI
 * emulator. The encrypted capture is fictional, not an enrolled live notification.
 * No authority is fabricated, no provider is called, and no reflection seeds chat state.
 * A fail-closed raw wire observer proves even an injected recorder cannot bypass admission.
 * This does not claim positive verified-advisory admission or transport acceptance. */
@RunWith(AndroidJUnit4::class)
class CompanionCapturedAdmission115AndroidTest {
    @Test fun offlineNaturalQuestionCannotExposeCaptureAndRevocationRetiresDeniedResult() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val network = checkNotNull(base.getSystemService(ConnectivityManager::class.java))
        // Fail before creating a populated fixture if run outside the offline CI.
        assertNull("Requires the isolated offline emulator", network.activeNetwork)
        val prefix = "companion-admission115-" + UUID.randomUUID()
        val root = File(base.cacheDir, prefix).also { check(it.mkdir()) }
        val prefNames = ConcurrentHashMap.newKeySet<String>()
        val isolated = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val key = "$prefix-$name"
                prefNames.add(key)
                return base.getSharedPreferences(key, mode)
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        var controller: CompanionChat? = null
        val wireCalls = AtomicInteger()
        val deniedWire = object : IntelligenceRequestTransport {
            private fun unexpected(): BrainResponse {
                wireCalls.incrementAndGet()
                // No actual provider transport exists in this fixture.
                throw AssertionError("Offline controller unexpectedly reached the wire")
            }
            override fun get(configuration: NovaBrainConfiguration) = unexpected()
            override fun gatewayHealth(origin: String) = unexpected()
            override fun post(configuration: NovaBrainConfiguration, payload: ByteArray,
                              assertMaySend: () -> Unit) = unexpected()
        }
        try {
            // Real scoped provider configuration, deliberately non-routable domain
            // and a fictional token. No listener, capture or advisory authority.
            val selection = AssistantProviderSelection(isolated)
            assertTrue(selection.select(AssistantProvider.OPENAI_GATEWAY))
            val config = NovaBrainConfiguration("https://fixture.invalid", "not-a-real-token-fixture-".repeat(2))
            NovaBrainConnectionStore(isolated, AssistantProvider.OPENAI_GATEWAY).save(config)
            assertEquals(config, NovaBrainConnectionStore(isolated, AssistantProvider.OPENAI_GATEWAY).read())
            assertTrue(selection.choice().manualAccess.allowsReview())
            assertFalse(GuardianCapture.isEnabled(isolated))
            assertNull(GuardianCapture.messageContextPolicy(isolated))
            val store = GuardianCaptureStore(isolated)
            val days = GuardianCapture.retention(isolated)
            val serial = checkNotNull(base.getSystemService(UserManager::class.java))
                .getSerialNumberForUser(Process.myUserHandle())
            assertTrue(serial >= 0L)
            val now = guardianInboxClock(isolated)
            val owner = Person.Builder().setName("Fixture owner").setKey("fixture-owner").build()
            val leo = Person.Builder().setName("Synthetic Leo").setKey("fixture-leo").build()
            val privateText = "Can you buy the fictional teal apples?"
            val notification = Notification.Builder(isolated, "fixture")
                .setSmallIcon(android.R.drawable.ic_dialog_email).setCategory(Notification.CATEGORY_MESSAGE)
                .setShortcutId("fictional-leo-thread").setStyle(Notification.MessagingStyle(owner)
                    .setGroupConversation(false).addMessage(privateText, now.wall, leo)).build()
            val event = checkNotNull(guardianMainNotificationEvent(notification, ProbeAccount.MAIN,
                GUARDIAN_WHATSAPP, true, serial, "fixture-leo-notification", now.wall))
            assertEquals(listOf(privateText), event.entries.map { it.text })
            val added = store.append(event, days, now.wall, assess = false, clock = now)
            assertTrue(added.allDurable)
            assertEquals(1, added.addedIds.size)
            assertTrue(root.walkTopDown().any { it.isFile && it.extension == "enc" })
            val reopened = GuardianCaptureStore(isolated)
            assertEquals(added.addedIds, reopened.whatsUpRows(days, now).map { it.id }.toSet())

            val chat = withContext(Dispatchers.Main.immediate) {
                CompanionChat(isolated, scope, deniedWire) { true }.also {
                    controller = it
                    it.restoreRemembered()
                }
            }
            withTimeout(15000L) { chat.current.first { it.memoryReady && !it.memorySaving } }
            withContext(Dispatchers.Main.immediate) {
                assertTrue(chat.active())
                val access = CompanionLocalData.Access.LATEST_MESSAGE
                chat.setLocalAccess(access, true)
                assertTrue(chat.localAccessEnabled(access))
                assertNull(network.activeNetwork)
                val query = "What did Synthetic Leo ask me to buy on Main WhatsApp?"
                assertNotNull(CompanionMessageTarget.parse(query))
                chat.send(query)
                val denied = checkNotNull(chat.visibleLocalResult())
                assertTrue(denied.answer.contains("No targeted message context was sent."))
                assertFalse(denied.answer.contains(privateText))
                assertFalse(denied.cloud)
                assertNull(chat.visibleReview())
                assertNull(chat.current.value.review)
                assertTrue(chat.current.value.exchanges.isEmpty())
                assertFalse(chat.current.value.busy)
                assertEquals(0, wireCalls.get())

                chat.setLocalAccess(access, false)
                assertFalse(chat.localAccessEnabled(access))
                assertNull(chat.visibleLocalResult())
                assertNull(chat.current.value.localResult)
                assertNull(chat.visibleReview())
                chat.send("What did they say earlier?")
                val followUp = checkNotNull(chat.visibleLocalResult())
                assertTrue(followUp.answer.contains("No message context was sent."))
                assertFalse(followUp.answer.contains(privateText))
                assertFalse(followUp.cloud)
                assertNull(chat.current.value.review)
                assertTrue(chat.current.value.exchanges.isEmpty())
                assertFalse(chat.current.value.busy)
                assertEquals(0, wireCalls.get())
            }
        } finally {
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                controller?.retire()
                scope.cancel()
            }
            // Clear only isolated fixture records and prefs.
            root.deleteRecursively()
            for (name in prefNames) base.deleteSharedPreferences(name)
        }
    }
}
