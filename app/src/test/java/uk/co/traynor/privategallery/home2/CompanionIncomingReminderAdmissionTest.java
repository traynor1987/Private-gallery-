package uk.co.traynor.privategallery.home2;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class CompanionIncomingReminderAdmissionTest {
    @Test public void missingAuthorityNeverReadsSuggestion() {
        AtomicInteger reads = new AtomicInteger();
        assertNull(CompanionIncomingReminderAdmission.read(() -> false, () -> true,
                () -> reads.incrementAndGet()));
        assertEquals(0, reads.get());
    }

    @Test public void ordinaryOrProtectedSourceNeverReadsSuggestion() {
        AtomicInteger reads = new AtomicInteger();
        assertNull(CompanionIncomingReminderAdmission.read(() -> true, () -> false,
                () -> reads.incrementAndGet()));
        assertEquals(0, reads.get());
    }

    @Test public void authorityLostDuringReadDiscardsSuggestion() {
        AtomicBoolean auth = new AtomicBoolean(true);
        assertNull(CompanionIncomingReminderAdmission.read(auth::get, () -> true, () -> {
            auth.set(false);
            return "Pick up milk";
        }));
    }

    @Test public void practicalEligibilityLostDuringReadDiscardsSuggestion() {
        AtomicBoolean available = new AtomicBoolean(true);
        assertNull(CompanionIncomingReminderAdmission.read(() -> true, available::get, () -> {
            available.set(false);
            return "Pick up milk";
        }));
    }

    @Test public void currentPracticalSuggestionSurvivesGate() {
        assertEquals("Pick up milk", CompanionIncomingReminderAdmission.read(
                () -> true, () -> true, () -> "Pick up milk"));
    }
}
