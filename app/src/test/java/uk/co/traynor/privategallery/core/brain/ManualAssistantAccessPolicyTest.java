package uk.co.traynor.privategallery.core.brain;

import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;

public class ManualAssistantAccessPolicyTest {
    @Test public void onlyConfirmedAskIsEligibleForManualReview() {
        assertTrue(ManualAssistantAccessPolicy.decodeBound(null, null).allowsReview());
        var ask = ManualAssistantAccessPolicy.fresh(ManualAssistantAccessPolicy.Decision.ASK_EVERY_TIME);
        var deny = ManualAssistantAccessPolicy.fresh(ManualAssistantAccessPolicy.Decision.DENY);
        assertEquals(ask, ManualAssistantAccessPolicy.decodeBound(ManualAssistantAccessPolicy.encode(ask), ask.revision()));
        assertFalse(ManualAssistantAccessPolicy.decodeBound(ManualAssistantAccessPolicy.encode(deny), deny.revision()).allowsReview());
        assertFalse(ManualAssistantAccessPolicy.decodeBound(null, ask.revision()).allowsReview());
        assertFalse(ManualAssistantAccessPolicy.decodeBound(ManualAssistantAccessPolicy.encode(ask), deny.revision()).allowsReview());
    }

    @Test public void unsupportedAndMalformedRecordsFailClosed() {
        var ask = ManualAssistantAccessPolicy.fresh(ManualAssistantAccessPolicy.Decision.ASK_EVERY_TIME);
        for (String text : new String[] {"", "2:ASK_EVERY_TIME:" + ask.revision(),
                "1:ALWAYS:" + ask.revision(), "1:ASK_EVERY_TIME:" + ask.revision() + ":extra",
                "1:ASK_EVERY_TIME:1-1-1-1-1"}) {
            assertFalse(ManualAssistantAccessPolicy.decode(text.getBytes(StandardCharsets.US_ASCII)).allowsReview());
        }
        assertFalse(ManualAssistantAccessPolicy.decodeBound(ManualAssistantAccessPolicy.encode(ask), null).allowsReview());
    }

    @Test public void restoringAskNeverReusesEarlierReviewRevision() {
        var initial = ManualAssistantAccessPolicy.fresh(ManualAssistantAccessPolicy.Decision.ASK_EVERY_TIME);
        var later = ManualAssistantAccessPolicy.fresh(ManualAssistantAccessPolicy.Decision.ASK_EVERY_TIME);
        assertNotEquals(initial, later);
        assertFalse(ManualAssistantAccessPolicy.decodeBound(ManualAssistantAccessPolicy.encode(later), initial.revision()).allowsReview());
    }
}
