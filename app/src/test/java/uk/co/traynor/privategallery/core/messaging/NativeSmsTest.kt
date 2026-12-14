package uk.co.traynor.privategallery.core.messaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NativeSmsTest {
    @Test fun assemblesOnlyThePartsOfTheSameAddressInPlatformOrder() {
        val first = NativeSmsPart("+447700900001", "First ", 100L)
        val second = NativeSmsPart(first.sender, "and second.", 101L)

        assertEquals(IncomingNativeSms("+447700900001", "First and second.", 100L, 2),
            assembleIncomingSms(listOf(first, second), 2))
        assertNull(assembleIncomingSms(listOf(first, second.copy(sender = "+447700900002")), 2))
        assertNull(assembleIncomingSms(listOf(first, second.copy(body = null)), 2))
        assertNull(assembleIncomingSms(listOf(first.copy(sender = null)), 2))
        assertNull(assembleIncomingSms(emptyList(), null))
    }
}
