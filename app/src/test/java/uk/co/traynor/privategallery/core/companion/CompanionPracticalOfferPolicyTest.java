package uk.co.traynor.privategallery.core.companion;

import org.junit.Test;
import java.util.Set;
import static org.junit.Assert.*;

public class CompanionPracticalOfferPolicyTest {
    @Test public void verifiedLowerConcernPracticalIntentCanOfferWithoutAttention() {
        assertTrue(CompanionPracticalOfferPolicy.canOffer(CompanionIncomingAnalysis.LOWER, true, Set.of("SHOPPING")));
        assertTrue(CompanionPracticalOfferPolicy.canOffer(CompanionIncomingAnalysis.LOWER, true, Set.of("REMINDER")));
        assertFalse(CompanionIncomingAnalysis.LOWER.warning);
    }
    @Test public void greetingQuestionAndLinkAreNotReminders() {
        assertFalse(CompanionPracticalOfferPolicy.canOffer(CompanionIncomingAnalysis.LOWER, true, Set.of("GREETING","QUESTION","SHARED_LINK")));
        assertFalse(CompanionPracticalOfferPolicy.canOffer(CompanionIncomingAnalysis.LOWER, true, Set.of()));
    }
    @Test public void unverifiedOrUpsettingCannotOffer() {
        for (CompanionIncomingAnalysis state : CompanionIncomingAnalysis.values()) {
            if (state != CompanionIncomingAnalysis.LOWER)
                assertFalse(CompanionPracticalOfferPolicy.canOffer(state, true, Set.of("SHOPPING")));
        }
    }
    @Test public void protectedOrIneligibleCannotOffer() {
        assertFalse(CompanionPracticalOfferPolicy.canOffer(CompanionIncomingAnalysis.LOWER, false, Set.of("SHOPPING")));
        assertFalse(CompanionPracticalOfferPolicy.canOffer(CompanionIncomingAnalysis.LOWER, true, null));
    }
}
