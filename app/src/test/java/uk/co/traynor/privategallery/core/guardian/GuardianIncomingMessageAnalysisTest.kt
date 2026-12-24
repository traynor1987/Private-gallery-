package uk.co.traynor.privategallery.core.guardian

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardianIncomingMessageAnalysisTest {
    @Test fun grantDoesNotImplicitlySendHistoricalOrReplayedNotifications() {
        assertTrue(incomingMessageWithinGrant(100, 102, 101))
        assertFalse(incomingMessageWithinGrant(100, 101, 99))
        assertFalse(incomingMessageWithinGrant(100, 99, 101))
        assertFalse(incomingMessageWithinGrant(100, 100, 101))
        assertFalse(incomingMessageWithinGrant(100, 101, 100))
        assertFalse(incomingMessageWithinGrant(0, 102, 101))
    }

    @Test fun queuedOpportunityExpiresAndClockReversalFailsClosed() {
        assertTrue(incomingMessageTaskFresh(100, 100, 120))
        assertTrue(incomingMessageTaskFresh(100, 220, 120))
        assertFalse(incomingMessageTaskFresh(100, 221, 120))
        assertFalse(incomingMessageTaskFresh(100, 99, 120))
        assertFalse(incomingMessageTaskFresh(-1, 0, 120))
        assertFalse(incomingMessageTaskFresh(100, 100, 0))
    }
}
