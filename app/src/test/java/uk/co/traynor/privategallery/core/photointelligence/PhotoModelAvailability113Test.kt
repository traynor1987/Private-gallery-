package uk.co.traynor.privategallery.core.photointelligence

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.HexFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PhotoModelAvailability113Test {
    @Test fun distinguishesMissingCorruptAndUnreadableAssetsWithoutPrivateDetails() {
        val bytes = byteArrayOf(1, 2, 3)
        val sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
        fun rejected(reason: PhotoModelUnavailable.Reason, read: () -> Unit) {
            try {
                read()
                fail("Unverified model accepted")
            } catch (e: PhotoModelUnavailable) {
                assertEquals(reason, e.reason())
                assertNull(e.cause)
                assertTrue(e.message!!.endsWith("Originals unchanged."))
                assertTrue(!e.message!!.contains("/private/owner"))
            }
        }
        rejected(PhotoModelUnavailable.Reason.MISSING) {
            PhotoModelAssets.readVerified(null, 3, 3, sha)
        }
        rejected(PhotoModelUnavailable.Reason.INTEGRITY) {
            PhotoModelAssets.readVerified(ByteArrayInputStream(bytes), 4, 4, sha)
        }
        rejected(PhotoModelUnavailable.Reason.INTEGRITY) {
            PhotoModelAssets.readVerified(ByteArrayInputStream(byteArrayOf(1, 2, 4)), 3, 3, sha)
        }
        rejected(PhotoModelUnavailable.Reason.UNREADABLE) {
            PhotoModelAssets.readVerified(object : InputStream() {
                override fun read(): Int = throw IOException("/private/owner/fixture")
            }, 3, 3, sha)
        }
        assertTrue(PhotoModelAssets.readVerified(ByteArrayInputStream(bytes), 3, 3, sha).contentEquals(bytes))
    }
}
