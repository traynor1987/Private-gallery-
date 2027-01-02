package uk.co.traynor.privategallery.core.update

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.security.MessageDigest

class ResumedUpdateTransferTest {
    @Test fun resumedBytesAndDigestIncludePrefixButSpeedDoesNot() {
        val prefix = byteArrayOf(1, 2, 3)
        val suffix = byteArrayOf(4, 5)
        val digest = MessageDigest.getInstance("SHA-256").apply { update(prefix) }
        val output = ByteArrayOutputStream().apply { write(prefix) }
        val observed = mutableListOf<Long>()
        assertEquals(5L, VerifiedUpdateTransfer.copy(ByteArrayInputStream(suffix), output,
            5, 10, digest, { false }, { bytes, total ->
                assertEquals(5L, total)
                observed += bytes
            }, 3, true))
        assertArrayEquals(prefix + suffix, output.toByteArray())
        assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(prefix + suffix), digest.digest())
        assertTrue(observed.all { it in 4L..5L })
        var time = 0L
        val meter = UpdateTransferMeter { time }
        meter.reset(3)
        time = 1_000_000_000L
        assertEquals(2L, meter.sample(5, 5)?.bytesPerSecond)
    }

    @Test fun pauseArrivingDuringBlockingReadRetainsOnlyPreviouslyWrittenPrefix() {
        val output = ByteArrayOutputStream().apply { write(byteArrayOf(1, 2)) }
        val digest = MessageDigest.getInstance("SHA-256").apply { update(byteArrayOf(1, 2)) }
        var paused = false
        val read = object : java.io.InputStream() {
            override fun read(): Int = error("Unexpected single-byte read")
            override fun read(bytes: ByteArray, off: Int, len: Int): Int {
                bytes[off] = 3
                paused = true
                return 1
            }
        }
        val observed = mutableListOf<Long>()
        try {
            VerifiedUpdateTransfer.copy(read, output, 5, 10, digest, { paused },
                { bytes, _ -> observed += bytes }, 2, true)
            fail("Paused transfer continued writing")
        } catch (_: java.io.InterruptedIOException) {}
        assertArrayEquals(byteArrayOf(1, 2), output.toByteArray())
        assertTrue(observed.isEmpty())
        assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(byteArrayOf(1, 2)), digest.digest())
    }

    @Test fun incompleteSuffixNeverReportsComplete() {
        val output = ByteArrayOutputStream().apply { write(byteArrayOf(1, 2)) }
        val digest = MessageDigest.getInstance("SHA-256").apply { update(byteArrayOf(1, 2)) }
        val observed = mutableListOf<Long>()
        try {
            VerifiedUpdateTransfer.copy(ByteArrayInputStream(byteArrayOf(3)), output,
                5, 10, digest, { false }, { bytes, _ -> observed += bytes }, 2, true)
            fail("Incomplete response accepted")
        } catch (_: EOFException) {}
        assertArrayEquals(byteArrayOf(1, 2, 3), output.toByteArray())
        assertEquals(listOf(3L), observed)
    }
}
