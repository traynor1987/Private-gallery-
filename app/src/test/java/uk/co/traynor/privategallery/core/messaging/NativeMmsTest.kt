package uk.co.traynor.privategallery.core.messaging

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeMmsTest {
    @Test fun writesTheMmsSendRequestHeadersAndTheExactReviewedUtf8Text() {
        val pdu = encodeNativeMmsSendRequest("nova-1", listOf("+447700900001"), "Hi", emptyList(), 1024)
        val expected = hex("""
            8c 80 98 6e 6f 76 61 2d 31 00 8d 92 89 01 81
            97 2b 34 34 37 37 30 30 39 30 30 30 30 31 2f 54 59 50 45 3d 50 4c 4d 4e 00
            84 a3 01 1b 02 0d 74 65 78 74 2f 70 6c 61 69 6e 00 81 ea
            8e 6d 65 73 73 61 67 65 2e 74 78 74 00 48 69
        """)
        assertArrayEquals(expected, pdu)
        assertThrows(IllegalArgumentException::class.java) {
            encodeNativeMmsSendRequest("nova-1", listOf("+447700900001"), "Hi", emptyList(), pdu.size - 1)
        }
        assertArrayEquals("${'£'}".encodeToByteArray(), encodeNativeMmsSendRequest(
            "nova-2", listOf("+447700900001"), "${'£'}", emptyList(), 1024,
        ).takeLast(2).toByteArray())
    }

    @Test fun writesTheSelectedImageAndRejectsMislabeledOrUnaddressedDrafts() {
        val jpg = hex("ff d8 ff e0 00 10 ff d9")
        val recipients = listOf("+447700900001", "+447700900002")
        val pdu = encodeNativeMmsSendRequest("nova-image", recipients, "", listOf(NativeMmsImage(NativeMmsImageType.JPEG, jpg)), 1024)
        assertArrayEquals(jpg, pdu.takeLast(jpg.size).toByteArray())
        val headers = pdu.decodeToString()
        for (number in recipients) assertTrue(headers.contains("$number/TYPE=PLMN"))
        assertTrue(headers.contains("image/jpeg"))
        assertTrue(headers.contains("image-1.jpg"))
        assertThrows(IllegalArgumentException::class.java) {
            encodeNativeMmsSendRequest("nova-image", recipients, "", listOf(NativeMmsImage(NativeMmsImageType.PNG, jpg)), 1024)
        }
        assertThrows(IllegalArgumentException::class.java) {
            encodeNativeMmsSendRequest("nova-image", emptyList(), "Hi", emptyList(), 1024)
        }
    }

    @Test fun parsesOnlyACompleteCarrierNotificationWithAnEligibleLocation() {
        val fixture = notice("http://mmsc.example/number")
        val parsed = checkNotNull(NativeMmsNotice.parse(fixture))
        assertEquals("fixture-1", parsed.transactionId)
        assertEquals("mmsc.example", parsed.contentLocation.host)
        assertEquals(300L, parsed.messageBytes)
        assertEquals(600L, parsed.availableSeconds)
        assertTrue(parsed.isCurrent(5_000, 604_999))
        assertFalse(parsed.isCurrent(5_000, 605_000))
        assertFalse(parsed.isCurrent(5_000, 4_999))
        assertFalse(parsed.toString().contains("mmsc.example"))

        assertNull(NativeMmsNotice.parse(fixture.copyOf(fixture.size - 1)))
        assertNull(NativeMmsNotice.parse(fixture + hex("8e 01 01")))
        assertNull(NativeMmsNotice.parse(fixture + hex("84 80")))
        assertNull(NativeMmsNotice.parse(notice("file:///private/image.jpg")))
        assertNull(NativeMmsNotice.parse(notice("http://customer@mmsc.example/path")))
        assertNull(NativeMmsNotice.parse(notice("http://mmsc.example/path#unreviewed")))
        assertNull(NativeMmsNotice.parse(fixture.copyOf().apply { this[1] = 0x84.toByte() }))
    }

    @Test fun paginatesInProviderSecondsAndKeepsUnknownSimSeparate() {
        val (selection, args) = NativeMmsHistoryScope(7L, 123).selection(NativeMmsCursor(990, 11))
        assertTrue(selection.contains("thread_id = ? AND sub_id = ? AND m_type IN (128,130,132)"))
        assertTrue(selection.endsWith("(date < ? OR (date = ? AND _id < ?))"))
        assertArrayEquals(arrayOf("7", "123", "990", "990", "11"), args)
        val (unknown, unknownArgs) = NativeMmsHistoryScope(7L, null).selection()
        assertTrue(unknown.contains("(sub_id IS NULL OR sub_id < 0 OR sub_id = ?)"))
        assertArrayEquals(arrayOf("7", Int.MAX_VALUE.toString()), unknownArgs)

        val newer = NativeMmsRecord(NativeMmsCursor(990, 12), 1, NativeMmsKind.RETRIEVED, 100L)
        val older = newer.copy(key = NativeMmsCursor(990, 11))
        assertEquals(NativeMmsPage(listOf(newer), newer.key), nativeMmsPage(listOf(newer, older), 1))
        assertNull(nativeMmsPage(listOf(newer), 1).next)
    }

    private fun notice(location: String): ByteArray =
        hex("8c 82 98") + "fixture-1".encodeToByteArray() +
            hex("00 8d 92 8a 80 8e 02 01 2c 88 04 81 02 02 58 83") +
            location.encodeToByteArray() + byteArrayOf(0)

    private fun hex(text: String): ByteArray =
        text.trim().split(Regex("\\s+")).map { it.toInt(16).toByte() }.toByteArray()
}
