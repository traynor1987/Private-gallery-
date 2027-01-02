package uk.co.traynor.privategallery.core.companion

import android.app.Notification
import android.app.Person
import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.core.guardian.*
import uk.co.traynor.privategallery.launcher.whatsUpConversationEntries

/**
 * Real Android MessagingStyle parser -> encrypted capture/index -> volatile marker policy.
 * All notification identities and messages are fictional. No live listener access, third-party
 * application identity spoofing, provider/credential reads or requests, or permission bypass.
 * Full listener UID checks, overlay window attachment and background delivery must be tested
 * on an owner-approved device with independent accounts.
 */
@RunWith(AndroidJUnit4::class)
class CompanionNotificationPipeline114Test {
    @Test fun notificationPayloadsPreserveFourSourceIdentitiesAndExactNonreplayedMarkers() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "synthetic-notification-pipeline-" + UUID.randomUUID())
        check(root.mkdir())
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
        }

        try {
            val now = guardianInboxClock(context)
            val days = GuardianCapture.retention(context)
            val owner = Person.Builder().setName("Fixture owner").setKey("fixture-owner").build()
            val contact = Person.Builder().setName("Fixture contact").setKey("fixture-sender").build()
            val texts = listOf(
                "See you tomorrow.",
                "Here is the link https://example.invalid/fixture",
                "Can you buy a loaf of bread?",
                "You are useless.",
                "I am going to hurt you."
            )
            val style = Notification.MessagingStyle(owner).setGroupConversation(false)
            texts.forEachIndexed { index, text -> style.addMessage(text, now.wall - 20 + index, contact) }
            style.addMessage("An outgoing owner reply", now.wall - 1, owner)
            val payload = Notification.Builder(context, "fixture")
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setShortcutId("same-shortcut")
                .setStyle(style).build()
            val profile = 10L
            val otherProfile = 11L
            val sms = "example.approved.sms"
            val events = listOf(
                checkNotNull(guardianMainNotificationEvent(payload, ProbeAccount.MAIN, GUARDIAN_WHATSAPP,
                    true, profile, "main-key", now.wall)),
                checkNotNull(guardianFriendsNotificationEvent(payload, otherProfile, now.wall, null, "friends-key")),
                checkNotNull(guardianMessengerNotificationEvent(payload, profile, now.wall, null)),
                checkNotNull(guardianPhoneMessageNotificationEvent(payload, profile, now.wall, sms, sms, null, "sms-key"))
            )
            assertEquals(listOf("MAIN_WHATSAPP", "DUAL_MESSENGER", GUARDIAN_MESSENGER_ACCOUNT,
                GUARDIAN_PHONE_MESSAGES_ACCOUNT), events.map { it.captureAccount })
            assertEquals(listOf(profile, otherProfile, profile, profile), events.map { it.profileSerial })
            assertTrue(events.all { event -> event.entries.map { it.text } == texts })

            // Secret, group summary, wrong UID/source are rejected at the production parser.
            assertNull(guardianMainNotificationEvent(payload, ProbeAccount.MAIN, GUARDIAN_WHATSAPP,
                false, profile, "wrong-uid", now.wall))
            assertNull(guardianPhoneMessageNotificationEvent(payload, profile, now.wall, sms,
                "example.other.sms", null, "wrong-package"))
            val originalVisibility = payload.visibility
            payload.visibility = Notification.VISIBILITY_SECRET
            assertNull(guardianFriendsNotificationEvent(payload, otherProfile, now.wall, null, "secret"))
            payload.visibility = originalVisibility

            val allIds = mutableSetOf<String>()
            val perAccount = linkedMapOf<String, Set<String>>()
            val slot = CompanionIncomingSignalPolicy()
            val lease = checkNotNull(slot.open(true))
            for ((index, event) in events.withIndex()) {
                val store = GuardianCaptureStore(context)
                val observation = 1_000L + index * 100L
                // Exercise the same delivery-origin gate used by GuardianCapture.record:
                // an active-notification read must not acquire even an otherwise live lease.
                val recovered = guardianLiveNotificationSignal(false) {
                    fail("Recovery must not acquire a Companion lease")
                    slot.capture(lease, observation, true)
                }
                assertNull(recovered)
                val live = checkNotNull(guardianLiveNotificationSignal(true) {
                    slot.capture(lease, observation, true)
                })
                val denied = store.append(event, days, now.wall, assess = false, clock = now) { false }
                assertFalse(denied.allDurable)
                assertTrue(denied.addedIds.isEmpty())
                val added = store.append(event, days, now.wall, assess = false, clock = now)
                assertTrue(added.allDurable)
                assertFalse(added.partial)
                assertEquals(texts.size, added.addedIds.size)
                assertTrue(allIds.intersect(added.addedIds).isEmpty())
                allIds += added.addedIds
                perAccount[checkNotNull(event.captureAccount)] = added.addedIds
                val reopened = GuardianCaptureStore(context)
                assertEquals(added.addedIds, reopened.notificationRows(event, days, now).map { it.id }.toSet())
                assertTrue(reopened.whatsUpRows(days, now).filter { it.id in added.addedIds }
                    .all { row -> row.captureAccount == event.captureAccount && row.conversation?.profile == event.profileSerial })

                assertFalse(slot.offerAwaitingAdmission(recovered, added.addedIds, observation + 1,
                    true, true, true))
                assertTrue(slot.candidates(lease, observation + 1, true).isEmpty())
                assertTrue(slot.offerAwaitingAdmission(live, added.addedIds, observation + 2,
                    true, true, true))
                assertTrue(slot.candidates(lease, observation + 2, true).isEmpty())
                slot.finishAdmission(live, observation + 3, true)
                val candidates = slot.candidates(lease, observation + 3, true)
                assertEquals(added.addedIds, candidates.map { it.sourceId() }.toSet())
                // An approved outside-app transition may retain pending exact candidates
                // without refreshing their deadlines. A rendered action cannot migrate.
                assertTrue(slot.retainUnpresented(lease, observation + 4, true))
                val rendered = candidates.first()
                assertTrue(slot.presented(lease, rendered, observation + 5, true))
                assertTrue(slot.retainUnpresented(lease, observation + 6, true))
                assertFalse(slot.matchesDisplayed(lease, rendered, observation + 6, true))
                assertFalse(slot.verifyQueued(lease, rendered, observation + 6, true, true))
                for (candidate in slot.candidates(lease, observation + 7, true))
                    assertTrue(slot.retireQuiet(lease, candidate, observation + 7, true))
                assertTrue(slot.candidates(lease, observation + 7, true).isEmpty())

                // A repeated Android bundle may be durable but offers no new ID.
                val duplicate = reopened.append(event, days, now.wall, assess = false, clock = now)
                assertTrue(duplicate.allDurable)
                assertTrue(duplicate.addedIds.isEmpty())
                assertFalse(slot.offerAll(slot.capture(lease, observation + 8, true), duplicate.addedIds,
                    observation + 8, true, true, true))
            }
            val rows = GuardianCaptureStore(context).whatsUpRows(days, now)
            assertEquals(allIds, rows.map { it.id }.toSet())
            val threads = whatsUpConversationEntries(rows, false)
            assertEquals(perAccount.keys, threads.mapNotNull { it.captureAccount }.toSet())
            assertTrue(threads.all { thread ->
                thread.sourceIds.all { it in perAccount.getValue(checkNotNull(thread.captureAccount)) }
            })
            assertTrue(threads.flatMap { it.sourceIds }.toSet() == allIds)
            slot.close(lease)
            assertNull(slot.capture(lease, 2_000L, true))
            val encrypted = File(root, GuardianCaptureStore.ARCHIVE_NAME).readBytes().decodeToString()
            assertTrue(texts.none { it in encrypted })
            assertFalse("fixture-sender" in encrypted)
        } finally {
            check(root.deleteRecursively())
        }
    }
}
