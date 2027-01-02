package uk.co.traynor.privategallery.core.companion;

import org.junit.Test;
import static org.junit.Assert.*;

public final class CompanionDomainIntent114Test {
    @Test public void naturalSingleDomainReadRequestsMatchExactly() {
        assertEquals(CompanionDomainIntent.Domain.REMINDERS, CompanionDomainIntent.match("can you summarise my reminders for tomorrow"));
        assertEquals(CompanionDomainIntent.Domain.TASKS, CompanionDomainIntent.match("what should i prioritise in my tasks today"));
        assertEquals(CompanionDomainIntent.Domain.CALENDAR, CompanionDomainIntent.match("help me plan my calendar tomorrow"));
        assertEquals(CompanionDomainIntent.Domain.NOTES, CompanionDomainIntent.match("give me an overview of my notes"));
        assertEquals(CompanionDomainIntent.Domain.GUARDIAN, CompanionDomainIntent.match("could you explain my guardian warnings"));
        assertEquals(CompanionDomainIntent.Domain.CALENDAR, CompanionDomainIntent.match("analyse my calendar"));
        assertEquals(CompanionDomainIntent.Domain.NOTES, CompanionDomainIntent.match("interpret my notes"));
    }
    @Test public void broadWriteAndUnrelatedRequestsDoNotMatch() {
        for (String question : new String[] {
            "remind me to buy milk", "what is a calendar", "send all my notes",
            "summarise my notes and calendar", "review protected notes", "review hidden space",
            "summarise my notes and send them to someone", "what should i reply",
            "what have i missed", "review my full conversation", "my calendar",
            "analyse guardian warnings past week", "show notes from yesterday"
        }) assertNull(CompanionDomainIntent.match(question));
    }
}
