package uk.co.traynor.privategallery.core.update

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.InterruptedIOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.*
import org.junit.Test

class UpdateTransferStopTest {
    @Test fun interruptedWhileReadWasBlockedDoesNotWriteAnotherChunk() {
        val stopped=AtomicBoolean(false)
        val source=object: InputStream() {
            override fun read(): Int = error("Unexpected single-byte read")
            override fun read(buffer: ByteArray): Int {
                buffer[0]=42
                stopped.set(true)
                return 1
            }
        }
        val output=ByteArrayOutputStream()
        try {
            VerifiedUpdateTransfer.copy(source,output,1,10,MessageDigest.getInstance("SHA-256"),
                stopped::get,{ _,_ -> fail("Stopped transfer published progress") })
            fail("Expected interruption")
        } catch (_: InterruptedIOException) {}
        assertEquals(0,output.size())
    }
}
