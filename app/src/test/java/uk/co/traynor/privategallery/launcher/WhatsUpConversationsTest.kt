package uk.co.traynor.privategallery.launcher

import org.junit.Assert.assertEquals
import org.junit.Test
import uk.co.traynor.privategallery.core.guardian.GuardianConversationKey
import uk.co.traynor.privategallery.core.guardian.GuardianInboxRow
import uk.co.traynor.privategallery.core.guardian.GuardianInboxSection

class WhatsUpConversationsTest {
    private val main = GuardianConversationKey("com.whatsapp", 1, "synthetic")
    private val dual = main.copy(profile = 2L)

    private fun row(id: String, time: Long, section: GuardianInboxSection, thread: GuardianConversationKey?) =
        GuardianInboxRow(id, time, section, 0, senderName = "Synthetic sender", conversation = thread)

    @Test fun keepsSeparateAndroidProfilesAndUngroupedCapturesSortedWithStatusOnly() {
        val entries = whatsUpConversationEntries(listOf(
            row("old", 1, GuardianInboxSection.READY, main),
            row("other-profile", 3, GuardianInboxSection.PROTECTED, dual),
            row("new", 4, GuardianInboxSection.COOLING, main),
            row("no-thread", 2, GuardianInboxSection.HISTORY, null),
        ), showSenders = true)
        assertEquals(listOf("new", "other-profile", "no-thread"), entries.map { it.newestId })
        assertEquals(listOf(2, 1, 1), entries.map { it.count })
        assertEquals(listOf(main, dual, null), entries.map { it.thread })
        assertEquals(listOf("Cooling down · content hidden", "Protected · content hidden", "Archived capture"),
            entries.map { it.status })
    }

    @Test fun senderPreferenceHidesEveryRowTitleWithoutCombiningThreads() {
        val entries = whatsUpConversationEntries(listOf(
            row("main", 1, GuardianInboxSection.READY, main),
            row("pending", 2, GuardianInboxSection.PENDING, dual),
        ), showSenders = false)
        assertEquals(List(2) { "Captured conversation" }, entries.map { it.title })
        assertEquals("Awaiting analysis · content hidden", entries.first().status)
    }
}
