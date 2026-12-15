package uk.co.traynor.privategallery.core.messaging

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmsComposeHandoffTest {
    @Test fun intentContainsOnlyTheReviewedDraftAndTargetsTheApprovedApp() {
        val draft = checkNotNull(SmsComposeDraft.prepare("+447700900001", "Fictional SMS draft"))
        val intent = smsComposeIntent(draft, SmsComposeTarget("example.default.messages", "Test messages"))

        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertEquals("smsto", intent.data?.scheme)
        assertEquals("+447700900001", intent.data?.schemeSpecificPart)
        assertEquals("example.default.messages", intent.`package`)
        assertEquals(setOf("sms_body"), intent.extras?.keySet())
        assertEquals("Fictional SMS draft", intent.getStringExtra("sms_body"))
        assertEquals(0, intent.flags)
        assertNull(intent.clipData)
    }
}
