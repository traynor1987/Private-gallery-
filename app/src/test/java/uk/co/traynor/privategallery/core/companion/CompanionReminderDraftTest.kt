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
    @Test fun ownerSchedulingFollowupsKeepExactDraftAndNeverInferAnAmbiguousTime() {
        val draft = CompanionReminderDraft("buy bread", null, null)
        val tomorrow = CompanionReminderDraft.withOwnerSchedule(draft, "Tomorrow", now, zone)
        assertEquals(CompanionReminderDraft("buy bread", LocalDate.of(2026,6,2), null), tomorrow)
        val finished = CompanionReminderDraft("buy bread", LocalDate.of(2026,6,2), LocalTime.of(10,30))
        assertEquals(finished, CompanionReminderDraft.withOwnerSchedule(draft, "tomorrow at 10:30am", now, zone))
        assertEquals(finished, CompanionReminderDraft.withOwnerSchedule(tomorrow!!, "at 10:30", now, zone))
        assertEquals(finished, CompanionReminderDraft.withOwnerSchedule(draft, "2026-06-02 at 10:30", now, zone))
        assertEquals(CompanionReminderDraft("buy bread", null, LocalTime.of(14,0)),
            CompanionReminderDraft.withOwnerSchedule(draft, "at 2pm", now, zone))
        assertNull(CompanionReminderDraft.withOwnerSchedule(draft,"tomorrow at 10",now,zone))
        assertNull(CompanionReminderDraft.withOwnerSchedule(draft,"today at 9am",now,zone))
        assertNull(CompanionReminderDraft.withOwnerSchedule(draft,"yesterday at 10am",now,zone))
        assertNull(CompanionReminderDraft.withOwnerSchedule(draft,"tomorrow at 10 then delete everything",now,zone))
        assertNull(CompanionReminderDraft.withOwnerSchedule(draft,"yes",now,zone))
        assertEquals("buy bread", draft.title)
    }
}
