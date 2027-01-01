package uk.co.traynor.privategallery.core.companion

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.core.guardian.*
import uk.co.traynor.privategallery.launcher.capturedBadgeDisplayAllowed
import uk.co.traynor.privategallery.launcher.capturedLauncherUnreadCount
import uk.co.traynor.privategallery.launcher.whatsUpConversationEntries
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/** Synthetic encrypted archive, isolated preferences, no gateway or real notification listener. */
@RunWith(AndroidJUnit4::class)
class CompanionLocalUnread112Test {
    @Test fun consentAndFreshCountsMatchTheEncryptedUnreadProjectionWithoutLeakingText() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        // Keep the existing process-global Sanctuary store bound to its genuine app context.
        check(capturedBadgeDisplayAllowed(base)) { "Synthetic acceptance requires an unlocked ordinary Home device" }
        val id = UUID.randomUUID().toString()
        val root = File(base.cacheDir, "synthetic-112-local-unread-$id")
        check(root.mkdir())
        val preferenceNames = mutableSetOf<String>()
        val ctx = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val isolated = "synthetic-112-$id-${name}"
                preferenceNames.add(isolated)
                return base.getSharedPreferences(isolated, mode)
            }
        }
        try {
            check(capturedBadgeDisplayAllowed(ctx)) { "Synthetic acceptance requires an unlocked ordinary Home device" }
            // Enable the isolated capture preference only; never enable a real listener or send a request.
            assertTrue(ctx.getSharedPreferences("nova_guardian_capture", Context.MODE_PRIVATE)
                .edit().putBoolean("enabled", true).commit())
            var active = true
            val broker = CompanionLocalData(ctx) { active }
            assertFalse(broker.enabled(CompanionLocalData.Access.MESSAGES))
            assertTrue(broker.answer(CompanionLocalIntent.MESSAGES).contains("access is off"))
            active = false
            broker.set(CompanionLocalData.Access.MESSAGES, true)
            assertFalse(broker.enabled(CompanionLocalData.Access.MESSAGES))
            active = true
            broker.set(CompanionLocalData.Access.MESSAGES, true)
            assertTrue(broker.enabled(CompanionLocalData.Access.MESSAGES))
            assertTrue(broker.answer(CompanionLocalIntent.HISTORY).contains("access is off"))
            assertTrue(broker.answer(CompanionLocalIntent.GUARDIAN).contains("access is off"))
            broker.set(CompanionLocalData.Access.HISTORY, true)
            assertFalse(broker.enabled(CompanionLocalData.Access.LATEST_MESSAGE))
            assertTrue(broker.answer(CompanionLocalIntent.LATEST_MESSAGE).contains("access is off"))
            val store = GuardianCaptureStore(ctx)
            val now = guardianInboxClock(ctx)
            val days = GuardianCapture.retention(ctx)
            val profile = 0L
            val uniqueTexts = listOf("Synthetic private message alpha", "Synthetic private message beta")
            uniqueTexts.forEachIndexed { index, text ->
                assertTrue(store.append(GuardianCaptureEvent(profile, "shortcut:synthetic-112-$index",
                    now.wall, listOf(GuardianCaptureEntry(now.wall - index * 1000, "synthetic-$index", text)),
                    captureAccount = "MAIN_WHATSAPP"), days, now.wall, assess = false, clock = now).allDurable)
            }
            val rows = store.whatsUpRows(days, now)
            assertEquals(2, rows.size)
            assertEquals(2, capturedLauncherUnreadCount(rows, store.whatsUpConcealedConversations()) { false })
            fun checkAnswer(expected: Int) {
                val reply = broker.answer(CompanionLocalIntent.MESSAGES)
                assertTrue(reply, reply.contains("$expected eligible unread"))
                uniqueTexts.forEach { assertFalse(reply.contains(it)) }
                assertFalse(reply.contains("synthetic-0"))
            }
            checkAnswer(2)
            assertNull(store.companionLatestSafeMessage(days, now) { false })
            assertNull(store.companionIncomingSafePreview(rows.first().id, days, now) { false })
            assertNull(store.companionIncomingSafePreview("missing-synthetic-id", days, now) { true })
            broker.set(CompanionLocalData.Access.LATEST_MESSAGE, true)
            val latest = broker.answer(CompanionLocalIntent.LATEST_MESSAGE)
            uniqueTexts.forEach { assertFalse(latest.contains(it)) }
            broker.set(CompanionLocalData.Access.LATEST_MESSAGE, false)
            assertTrue(broker.answer(CompanionLocalIntent.LATEST_MESSAGE).contains("access is off"))
            assertTrue(broker.answer(CompanionLocalIntent.HISTORY).contains("2 eligible captured"))
            assertTrue(store.markWhatsUpRead(setOf(rows.first().id), days, now))
            checkAnswer(1)
            assertTrue(broker.answer(CompanionLocalIntent.HISTORY).contains("2 eligible captured"))
            val remaining = whatsUpConversationEntries(store.whatsUpRows(days, now), false).single { it.unreadCount == 1 }
            store.setWhatsUpConversationConcealed(remaining.stableId, remaining.sourceIds.toSet(), true)
            checkAnswer(0)
            assertTrue(broker.answer(CompanionLocalIntent.HISTORY).contains("1 eligible captured"))
            broker.set(CompanionLocalData.Access.GUARDIAN, true)
            assertTrue(broker.answer(CompanionLocalIntent.GUARDIAN).contains("unavailable"))
            val reopened = CompanionLocalData(ctx) { active }
            assertTrue(reopened.enabled(CompanionLocalData.Access.MESSAGES))
            assertTrue(reopened.answer(CompanionLocalIntent.MESSAGES).contains("0 eligible unread"))
            val todayStart = Instant.ofEpochMilli(now.wall).atZone(ZoneId.systemDefault()).toLocalDate()
                .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            listOf(now.wall, todayStart - 1_000).forEachIndexed { index, timestamp ->
                assertTrue(store.append(GuardianCaptureEvent(profile, "shortcut:synthetic-112-day-$index",
                    now.wall, listOf(GuardianCaptureEntry(timestamp, "synthetic-day-$index", "Synthetic date test $index")),
                    captureAccount = "MAIN_WHATSAPP"), days, now.wall, assess = false, clock = now).allDurable)
            }
            checkAnswer(2)
            val todayReply = reopened.answer(CompanionLocalIntent.MESSAGES_TODAY)
            assertTrue(todayReply, todayReply.contains("1 eligible unread capture today"))
            val missedToday = reopened.answer(CompanionLocalIntent.MISSED_TODAY)
            assertTrue(missedToday, missedToday.contains("1 eligible unread capture today"))
            assertTrue(missedToday.contains("not a day-specific history"))
            reopened.set(CompanionLocalData.Access.MESSAGES, false)
            assertTrue(broker.answer(CompanionLocalIntent.MESSAGES).contains("access is off"))
        } finally {
            preferenceNames.forEach { base.deleteSharedPreferences(it) }
            assertTrue(root.deleteRecursively())
        }
    }
}
