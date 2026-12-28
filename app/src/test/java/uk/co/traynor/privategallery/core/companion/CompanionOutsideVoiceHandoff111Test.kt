package uk.co.traynor.privategallery.core.companion

import org.junit.Assert.*
import org.junit.Test

class CompanionOutsideVoiceHandoff111Test {
    @Test fun exactOriginAndActivityStopRequiredForOneShotDraftReturn() {
        var now = 100L
        val handoff = CompanionVoiceHandoff({ now }, { "opaque-local-ticket" }, 40)
        val issued = requireNotNull(handoff.issue("allowed.app", 100_000L, "previous draft") { true })
        val owner = Any()
        val other = Any()
        assertNull(handoff.attach("wrong-token", owner))
        assertSame(issued, handoff.attach(issued.token, owner))
        assertNull(handoff.attach(issued.token, other))
        assertTrue(handoff.activityAllowed(issued, owner))
        assertFalse(handoff.activityAllowed(issued, other))
        assertFalse(handoff.finishRequested(issued, other, "forged"))
        assertTrue(handoff.finishRequested(issued, owner, "your transcript"))
        assertFalse(handoff.activityAllowed(issued, owner))
        assertNull(handoff.take(issued, "allowed.app"))
        handoff.activityStopped(issued, other)
        assertNull(handoff.take(issued, "allowed.app"))
        handoff.activityStopped(issued, owner)
        assertEquals(CompanionVoiceHandoff.Phase.READY, handoff.phase(issued))
        val result = requireNotNull(handoff.take(issued, "allowed.app"))
        assertEquals("previous draft\nyour transcript", result.draft)
        assertNull(handoff.take(issued, "allowed.app"))
        assertFalse(issued.toString().contains(issued.token))
        assertFalse(issued.toString().contains(issued.origin))
        assertFalse(result.toString().contains("transcript"))
        val wrongOrigin = requireNotNull(handoff.issue("allowed.app", 100_000L, "draft") { true })
        handoff.attach(wrongOrigin.token, owner)
        handoff.finishRequested(wrongOrigin, owner, "never exposed")
        handoff.activityStopped(wrongOrigin, owner)
        assertNull(handoff.take(wrongOrigin, "different.app"))
        assertNull(handoff.take(wrongOrigin, "allowed.app"))
    }

    @Test fun revocationAndUnexpectedDepartureAlwaysDiscardTranscript() {
        var allowed = true
        val handoff = CompanionVoiceHandoff({ 10L }, { "ticket" }, 80)
        val first = requireNotNull(handoff.issue("origin", 200L, "draft") { allowed })
        val owner = Any()
        handoff.attach(first.token, owner)
        assertTrue(handoff.finishRequested(first, owner, "speech"))
        handoff.activityStopped(first, owner)
        allowed = false
        assertNull(handoff.take(first, "origin"))
        allowed = true
        assertNull(handoff.take(first, "origin"))
        val second = requireNotNull(handoff.issue("origin", 200L, "") { allowed })
        handoff.attach(second.token, owner)
        handoff.activityStopped(second, owner)
        assertNull(handoff.phase(second))
        assertFalse(handoff.finishRequested(second, owner, "late callback"))
    }

    @Test fun timeoutNeverExtendsSessionAndCancellationKeepsOnlyOriginalDraft() {
        var now = 100L
        val handoff = CompanionVoiceHandoff({ now }, { "ticket" }, 10)
        val short = requireNotNull(handoff.issue("origin", 150L, "abc") { true })
        assertEquals(150L, short.deadline)
        now = 150L
        assertNull(handoff.attach(short.token, Any()))
        val limited = requireNotNull(handoff.issue("origin", 100_000L, "abc") { true })
        assertEquals(60_150L, limited.deadline)
        assertEquals(6, limited.voiceLimit)
        val owner = Any()
        handoff.attach(limited.token, owner)
        assertTrue(handoff.finishRequested(limited, owner, "123456789"))
        handoff.activityStopped(limited, owner)
        assertEquals("abc\n123456", handoff.take(limited, "origin")?.draft)
        val cancel = requireNotNull(handoff.issue("origin", 100_000L, "original") { true })
        handoff.attach(cancel.token, owner)
        assertTrue(handoff.finishRequested(cancel, owner, null))
        handoff.activityStopped(cancel, owner)
        assertEquals("original", handoff.take(cancel, "origin")?.draft)
        val expired = requireNotNull(handoff.issue("origin", 100_000L, "") { true })
        handoff.invalidate(expired)
        assertNull(handoff.attach(expired.token, owner))
    }
}
