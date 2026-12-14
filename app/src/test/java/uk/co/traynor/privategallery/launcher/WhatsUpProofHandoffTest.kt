package uk.co.traynor.privategallery.launcher

import org.junit.Assert.assertEquals
import org.junit.Test
import uk.co.traynor.privategallery.launcher.WhatsUpProofHandoff.Outcome

class WhatsUpProofHandoffTest {
    @Test fun successfulProofWaitsForStableForegroundAndCommitsOnce() {
        val handoff = WhatsUpProofHandoff()
        handoff.offer(100)
        assertEquals(Outcome.WAITING, handoff.advance(110, allowed = true, foreground = false))
        assertEquals(Outcome.WAITING, handoff.advance(132, allowed = true, foreground = true))
        assertEquals(Outcome.WAITING, handoff.advance(140, allowed = true, foreground = false))
        assertEquals(Outcome.WAITING, handoff.advance(195, allowed = true, foreground = true))
        assertEquals(Outcome.ACCEPTED, handoff.advance(245, allowed = true, foreground = true))
        assertEquals(Outcome.IDLE, handoff.advance(246, allowed = true, foreground = true))
    }

    @Test fun cancellationExpiryAndSanctuaryDoNotCreateAnUnlock() {
        val handoff = WhatsUpProofHandoff()
        assertEquals(Outcome.IDLE, handoff.advance(10, allowed = true, foreground = true))
        handoff.offer(20)
        handoff.clear()
        assertEquals(Outcome.IDLE, handoff.advance(50, allowed = true, foreground = true))
        handoff.offer(100)
        assertEquals(Outcome.DISCARDED, handoff.advance(3_100, allowed = true, foreground = true))
        handoff.offer(4_000)
        assertEquals(Outcome.DISCARDED, handoff.advance(4_050, allowed = false, foreground = true))
        assertEquals(Outcome.IDLE, handoff.advance(4_100, allowed = true, foreground = true))
    }
}
