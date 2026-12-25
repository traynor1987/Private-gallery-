package uk.co.traynor.privategallery.core.guardian

import org.junit.Assert.assertEquals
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

    private fun message(i: Int, days: Int = 7) =
        DeferredIncomingMessage("conversation", i.toString(16).padStart(64, '0'), days)

    @Test fun deferredQueueKeepsEarlierWorkAndRejectsDuplicateIdentifiers() {
        val first = listOf(message(1), message(2))
        assertEquals(first + message(3), extendDeferredIncomingMessages(first,
            listOf(message(2), message(3), message(3), message(4)), 3))
        assertEquals(first, extendDeferredIncomingMessages(first, listOf(message(2)), 10))
        assertEquals(first, extendDeferredIncomingMessages(first, listOf(message(3)), 1))
    }

    @Test fun durableQueueIsBoundedAndCanRepresentExactRetirement() {
        val full = extendDeferredIncomingMessages(emptyList(),
            (1..100).map { message(it) }, MAX_DEFERRED_INCOMING_MESSAGES)
        assertEquals(MAX_DEFERRED_INCOMING_MESSAGES, full.size)
        assertEquals((1..64).map { message(it) }, full)
        val afterOneTake = full.drop(1)
        assertEquals(afterOneTake + message(100),
            extendDeferredIncomingMessages(afterOneTake, listOf(message(100)), MAX_DEFERRED_INCOMING_MESSAGES))
        assertEquals(emptyList<DeferredIncomingMessage>(),
            extendDeferredIncomingMessages(emptyList(), listOf(message(1)), 0))
    }

    @Test fun persistentGrantCanQueueBeyondSchedulerSliceAndPreserveExactOrder() {
        val previous = (1..96).map { message(it) }
        val extended = extendDeferredIncomingMessages(previous,
            (90..150).map { message(it) }, Int.MAX_VALUE)
        assertEquals((1..150).map { message(it) }, extended)
        assertEquals(previous, extended.take(previous.size))
    }

    @Test fun malformedDeferredIdentifiersAndOutOfPolicyRetentionFailClosed() {
        assertTrue(runCatching { DeferredIncomingMessage("conversation", "content", 7) }.isFailure)
        assertTrue(runCatching { DeferredIncomingMessage("", message(1).captureId, 7) }.isFailure)
        assertTrue(runCatching { message(1, -1) }.isFailure)
        assertTrue(runCatching {
            extendDeferredIncomingMessages(listOf(message(1), message(1)), emptyList(), 3)
        }.isFailure)
    }
}
