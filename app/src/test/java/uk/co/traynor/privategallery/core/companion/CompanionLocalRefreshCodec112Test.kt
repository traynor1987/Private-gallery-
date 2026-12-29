package uk.co.traynor.privategallery.core.companion

import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class CompanionLocalRefreshCodec112Test {
    @Test fun everyRecognisedIntentIsBoundToExactThread() {
        val thread = UUID.randomUUID().toString()
        for (intent in CompanionLocalIntent.entries) {
            val bytes = CompanionLocalRefreshCodec.encode(thread, intent)
            assertEquals(intent, CompanionLocalRefreshCodec.decode(bytes, thread))
            assertNull(CompanionLocalRefreshCodec.decode(bytes, UUID.randomUUID().toString()))
            assertNull(CompanionLocalRefreshCodec.decode(bytes + ":additional".encodeToByteArray(), thread))
            assertTrue(bytes.size <= 100)
        }
    }

    @Test fun corruptedOrUnrecognisedRecordCannotBecomeAuthority() {
        val thread = UUID.randomUUID().toString()
        assertNull(CompanionLocalRefreshCodec.decode("1:$thread:PRIVATE_CONTENT".encodeToByteArray(), thread))
        assertNull(CompanionLocalRefreshCodec.decode("2:$thread:MESSAGES".encodeToByteArray(), thread))
        assertNull(CompanionLocalRefreshCodec.decode("1:$thread:messages".encodeToByteArray(), thread))
        assertNull(CompanionLocalRefreshCodec.decode(ByteArray(101), thread))
        assertNull(CompanionLocalRefreshCodec.decode(byteArrayOf(-1), thread))
    }
}
