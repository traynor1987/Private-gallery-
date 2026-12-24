package uk.co.traynor.privategallery.core.guardian

import android.util.AtomicFile
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class GuardianGuardedAtomicWriteTest {
    @Test fun denialAtEveryGuardPreservesExactPreviousBytes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val base = File.createTempFile("guardian-atomic", ".bin", context.cacheDir)
        val original = byteArrayOf(1, 2, 3)
        val replacement = byteArrayOf(4, 5, 6, 7)
        val atomic = AtomicFile(base)
        try {
            for (denyAt in 1..3) {
                base.writeBytes(original)
                var checks = 0
                assertFalse(guardianGuardedAtomicWrite(atomic, replacement) { ++checks != denyAt })
                assertEquals(denyAt, checks)
                assertArrayEquals(original, atomic.openRead().use { it.readBytes() })
            }
            base.writeBytes(original)
            var checks = 0
            assertThrows(IllegalStateException::class.java) {
                guardianGuardedAtomicWrite(atomic, replacement) {
                    check(++checks != 3) { "revoked" }
                    true
                }
            }
            assertArrayEquals(original, atomic.openRead().use { it.readBytes() })
            checks = 0
            assertTrue(guardianGuardedAtomicWrite(atomic, replacement) { checks++; true })
            assertEquals(3, checks)
            assertArrayEquals(replacement, atomic.openRead().use { it.readBytes() })
        } finally {
            atomic.delete()
        }
    }
}
