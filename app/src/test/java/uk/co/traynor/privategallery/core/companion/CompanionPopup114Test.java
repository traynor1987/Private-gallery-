package uk.co.traynor.privategallery.core.companion;
import org.junit.Test;
import java.util.Set;
import static org.junit.Assert.*;
public class CompanionPopup114Test {
    @Test public void ordinaryPreviewRequiresOwnerConsentAndLowerConcern() {
        var normal = CompanionPopupDetails.preview("Leo\u202e", "Hi, what are you doing?", false);
        assertEquals("Leo messaged you: Hi, what are you doing?", normal.body(CompanionIncomingAnalysis.LOWER,true,false));
        assertEquals("New message · review privately", normal.body(CompanionIncomingAnalysis.LOWER,false,false));
        assertEquals("Potentially harmful message. Review when ready.", normal.body(CompanionIncomingAnalysis.HARMFUL,true,false));
    }
    @Test public void explicitLinkActionNeverForUnverifiedOrClippedText() {
        var link = CompanionPopupDetails.preview("Leo", "See https://example.com/page", true);
        assertEquals("Review link privately", link.action(CompanionIncomingAnalysis.LOWER,true,false));
        assertEquals("View", link.action(CompanionIncomingAnalysis.LOWER,false,false));
        assertEquals("View", link.action(CompanionIncomingAnalysis.EXCLUDED,true,false));
        assertEquals("View", CompanionPopupDetails.preview("Leo","https://example.com",false).action(CompanionIncomingAnalysis.LOWER,true,false));
    }
    @Test public void excludedLinksOnlySignalLocalIntentWhenOptedIn() {
        var local = CompanionPopupDetails.excludedLocalLink();
        assertEquals("Link received · not analysed by AI. Review privately.",local.body(CompanionIncomingAnalysis.EXCLUDED,true,false));
        assertEquals("Review link privately",local.action(CompanionIncomingAnalysis.EXCLUDED,true,false));
        assertEquals(CompanionIncomingAnalysis.EXCLUDED.label,local.body(CompanionIncomingAnalysis.EXCLUDED,false,false));
        assertEquals("View",local.action(CompanionIncomingAnalysis.EXCLUDED,false,false));
        assertEquals("View",local.action(CompanionIncomingAnalysis.UNAVAILABLE,true,false));
        assertEquals("View",local.action(CompanionIncomingAnalysis.LOWER,true,false));
    }
    @Test public void verifiedConcernExplainsBehaviourWithoutBodyAndSevereOffersReview() {
        var warning = CompanionPopupDetails.warning(CompanionIncomingAnalysis.HARMFUL,Set.of("INSULT","THREAT","arbitrary private text"),true);
        assertEquals("Potentially harmful message · possible verbal abuse and threats. Review privately.",warning.body(CompanionIncomingAnalysis.HARMFUL,false,false));
        assertTrue(warning.offerSanctuary(CompanionIncomingAnalysis.HARMFUL));
        assertFalse(warning.offerSanctuary(CompanionIncomingAnalysis.LOWER));
        assertEquals("New message · review privately", warning.body(CompanionIncomingAnalysis.LOWER,true,false));
    }
    @Test public void reminderRequiresExistingVerifiedExactPracticalGate() {
        var normal = CompanionPopupDetails.preview("Leo", "Can you buy milk?", false);
        assertEquals("Set reminder", normal.action(CompanionIncomingAnalysis.LOWER,true,true));
        assertEquals("View",normal.action(CompanionIncomingAnalysis.LOWER,true,false));
        assertEquals("Review safely",normal.action(CompanionIncomingAnalysis.CAUTION,true,true));
        assertTrue(normal.body(CompanionIncomingAnalysis.LOWER,true,true).endsWith("Add a reminder?"));
    }
}
