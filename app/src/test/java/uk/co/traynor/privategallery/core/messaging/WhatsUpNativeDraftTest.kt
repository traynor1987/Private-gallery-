package uk.co.traynor.privategallery.core.messaging

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.co.traynor.privategallery.launcher.WhatsUpNativeDraft

class WhatsUpNativeDraftTest {
    @Test fun smsReviewBindsTheNormalizedRecipientMessageAndSim() {
        val draft = checkNotNull(WhatsUpNativeDraft.prepare("+44 (7700) 900-001", "Fictional message", 7, emptyList()))
        draft.use {
            assertEquals("+447700900001", it.recipient)
            assertEquals("Fictional message", it.message)
            assertEquals(7, it.subscriptionId)
            assertFalse(it.isMms)
            assertTrue(it.images.isEmpty())
        }
        assertFalse(draft.isOpen())
        assertNull(WhatsUpNativeDraft.prepare("+447700900001", "Message", null, emptyList()))
        assertNull(WhatsUpNativeDraft.prepare("+447700900001", "Message", -1, emptyList()))
        assertNull(WhatsUpNativeDraft.prepare("+447700900001", "Message", Int.MAX_VALUE, emptyList()))
        assertNull(WhatsUpNativeDraft.prepare("+447700900001;123", "Message", 7, emptyList()))
        assertNull(WhatsUpNativeDraft.prepare("+447700900001", " ".repeat(8), 7, emptyList()))
    }

    @Test fun aReviewedAttachmentCannotChangeThroughThePickerOrTransportArray() {
        val original = "GIF89a".encodeToByteArray()
        val pickerBuffer = original.copyOf()
        val draft = checkNotNull(
            WhatsUpNativeDraft.prepare("+447700900001", "", 8, listOf(NativeMmsImage(NativeMmsImageType.GIF, pickerBuffer))),
        )
        draft.use {
            pickerBuffer.fill(0)
            assertTrue(it.isMms)
            assertArrayEquals(original, it.images.single().bytes)
            it.images.single().bytes.fill(0)
            assertArrayEquals(original, it.images.single().bytes)
        }
        assertThrows(IllegalStateException::class.java) { draft.images }
        assertNull(WhatsUpNativeDraft.prepare("+447700900001", "Message", 8,
            listOf(NativeMmsImage(NativeMmsImageType.JPEG, original))))
        assertNull(WhatsUpNativeDraft.prepare("+447700900001", "", 8,
            List(9) { NativeMmsImage(NativeMmsImageType.GIF, original) }))
    }
}
