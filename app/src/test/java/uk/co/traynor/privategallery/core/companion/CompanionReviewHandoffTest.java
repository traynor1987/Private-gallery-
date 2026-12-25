package uk.co.traynor.privategallery.core.companion;

import org.junit.Test;
import static org.junit.Assert.*;

public class CompanionReviewHandoffTest {
    @Test public void opaqueOneUseExactSourceAndWrongTokenCannotClaim() {
        CompanionReviewHandoff slots = new CompanionReviewHandoff();
        String token = slots.issue("synthetic-exact-source",100L);
        assertNotNull(token);
        assertFalse(token.contains("synthetic"));
        assertNull(slots.claim("wrong",101L,true));
        assertEquals("synthetic-exact-source",slots.claim(token,102L,true));
        assertNull(slots.claim(token,103L,true));
    }

    @Test public void deniesExpiryUnauthorizedAndClockRollback() {
        CompanionReviewHandoff slots = new CompanionReviewHandoff();
        String token = slots.issue("synthetic",500L);
        assertNull(slots.claim(token,500L+CompanionReviewHandoff.TTL_MS,true));
        token = slots.issue("synthetic",500L);
        assertNull(slots.claim(token,501L,false));
        assertNull(slots.claim(token,502L,true));
        token = slots.issue("synthetic",500L);
        assertNull(slots.claim(token,499L,true));
    }

    @Test public void newSourceReplacesPreviousAndRevokeDiscards() {
        CompanionReviewHandoff slots = new CompanionReviewHandoff();
        String old = slots.issue("first",100L);
        String fresh = slots.issue("second",101L);
        slots.discard(old);
        assertNull(slots.claim(old,102L,true));
        assertEquals("second",slots.claim(fresh,103L,true));
        fresh = slots.issue("third",104L);
        slots.revoke();
        assertNull(slots.claim(fresh,105L,true));
        fresh = slots.issue("fourth",106L);
        slots.discard(fresh);
        assertNull(slots.claim(fresh,107L,true));
    }
}
