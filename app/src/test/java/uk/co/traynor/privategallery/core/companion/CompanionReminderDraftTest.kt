package uk.co.traynor.privategallery.core.companion

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class CompanionReminderDraftTest {
    private val now = Instant.parse("2026-06-01T10:00:00Z")
    private val zone = ZoneId.of("UTC")
    @Test fun typedAndContextualDraftsRequireExactFutureReview() {
        val typed = CompanionReminderDraft.fromOwnerText("Remind me to buy bread tomorrow at 12:00", now, zone)
        val expected = CompanionReminderDraft("buy bread", LocalDate.of(2026,6,2), LocalTime.NOON)
        assertEquals(expected, typed)
        assertEquals(expected, CompanionReminderDraft.fromOwnerText("Can you buy bread tomorrow at 12:00?", now, zone))
        assertEquals(expected, CompanionReminderDraft.confirmed("buy bread","2026-06-02","12:00",now,zone))
        assertNull(CompanionReminderDraft.confirmed("buy bread","2026-06-01","09:00",now,zone))
        assertNull(CompanionReminderDraft.confirmed("buy bread","2026-06-02","",now,zone))
        assertNull(CompanionReminderDraft.fromOwnerText("Remind me to buy bread today at 09:00",now,zone))
        assertNull(CompanionReminderDraft.fromOwnerText("Remind me to buy bread and then call Dad",now,zone))
        assertFalse(expected.toString().contains("bread"))
    }
}
