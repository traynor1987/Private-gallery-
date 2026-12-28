package uk.co.traynor.privategallery.core.companion

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test

/** Process-local ownership only; never grants memory consent or dispatches a request. */
class CompanionConversationLease12Test {
    @Test fun secondSurfaceCannotSendUntilCurrentSurfaceRetires() {
        val lease = CompanionConversationLease()
        val home = Any()
        val outside = Any()
        assertTrue(lease.claim(home))
        assertTrue(lease.owns(home))
        assertFalse(lease.claim(outside))
        assertFalse(lease.owns(outside))
        lease.release(outside)
        assertTrue(lease.owns(home))
        assertTrue(lease.claim(home))
        lease.release(home)
        assertTrue(lease.claim(outside))
        assertFalse(lease.owns(home))
        // A late old window disposal must not revoke the current surface.
        lease.release(home)
        assertTrue(lease.owns(outside))
    }

    @Test fun simultaneousClaimsHaveExactlyOneOwner() {
        val lease = CompanionConversationLease()
        val start = CountDownLatch(1)
        val winners = AtomicInteger()
        val owners = List(8) { Any() }
        val contenders = owners.map { owner ->
            Thread {
                start.await()
                if (lease.claim(owner)) winners.incrementAndGet()
            }.apply { start() }
        }
        start.countDown()
        contenders.forEach { it.join(2000); assertFalse(it.isAlive) }
        assertEquals(1, winners.get())
        assertEquals(1, owners.count { lease.owns(it) })
    }
}
