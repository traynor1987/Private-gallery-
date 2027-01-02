package uk.co.traynor.privategallery.core.companion;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;
public final class CompanionContextBindingTest {
    @Test public void newUnrelatedArrivalCannotReplaceReviewedReceipt() {
        var earlier = CompanionContextBinding.capture("bread-receipt", "DUAL_MESSENGER", "friends-thread",
            List.of("earlier-receipt", "bread-receipt"), List.of("At the shop", "Buy bread"));
        var same = CompanionContextBinding.capture("bread-receipt", "DUAL_MESSENGER", "friends-thread",
            List.of("earlier-receipt", "bread-receipt"), List.of("At the shop", "Buy bread"));
        var newest = CompanionContextBinding.capture("later-receipt", "DEVICE_MESSAGES", "other-thread",
            List.of("later-receipt"), List.of("An unrelated request"));
        assertTrue(earlier.matches(same));
        assertFalse(earlier.matches(newest));
    }
    @Test public void changedBodyOrderOrScopeCannotReuseReview() {
        var original = CompanionContextBinding.capture("bread", "DUAL_MESSENGER", "friends-thread",
            List.of("context", "bread"), List.of("Earlier context", "Please buy bread"));
        assertFalse(original.matches(CompanionContextBinding.capture("bread", "DUAL_MESSENGER", "friends-thread",
            List.of("context", "bread"), List.of("Earlier context", "Please buy milk"))));
        assertFalse(original.matches(CompanionContextBinding.capture("bread", "DUAL_MESSENGER", "friends-thread",
            List.of("other", "bread"), List.of("Earlier context", "Please buy bread"))));
        assertFalse(original.matches(CompanionContextBinding.capture("bread", "MAIN_WHATSAPP", "friends-thread",
            List.of("context", "bread"), List.of("Earlier context", "Please buy bread"))));
        assertFalse(original.matches(CompanionContextBinding.capture("bread", "DUAL_MESSENGER", "different-thread",
            List.of("context", "bread"), List.of("Earlier context", "Please buy bread"))));
        assertFalse(original.matches(CompanionContextBinding.capture("bread", "DUAL_MESSENGER", "friends-thread",
            List.of("bread"), List.of("Please buy bread"))));
        assertFalse(original.matches(null));
        assertFalse(original.toString().contains("bread"));
    }
}
