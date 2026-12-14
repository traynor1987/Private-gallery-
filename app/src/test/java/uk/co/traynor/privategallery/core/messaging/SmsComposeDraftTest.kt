package uk.co.traynor.privategallery.core.messaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmsComposeDraftTest {
    @Test fun acceptsOneExplicitNumberAndPreservesMessageVerbatim() {
        val body = "Hi there.\nCould we talk tomorrow?"
        val draft = checkNotNull(SmsComposeDraft.prepare("+44 (7700) 900-001", body))
        assertEquals("+447700900001", draft.recipient)
        assertEquals(body, draft.message)
        assertEquals("12345", checkNotNull(SmsComposeDraft.prepare("12345", "Hello")).recipient)
    }

    @Test fun rejectsAdditionalRecipientsInvalidNumbersAndEmptyOrOversizedBodies() {
        for (address in listOf("123,456", "123;456", "123?body=private", "123\n456", "++1234", "  ", "9", "12#")) {
            assertNull(address, SmsComposeDraft.prepare(address, "Synthetic message"))
        }
        assertNull(SmsComposeDraft.prepare("12345", " \n "))
        assertNull(SmsComposeDraft.prepare("12345", "a".repeat(2_001)))
    }
}
