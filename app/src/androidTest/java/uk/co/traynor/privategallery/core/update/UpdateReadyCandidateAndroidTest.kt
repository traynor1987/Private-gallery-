package uk.co.traynor.privategallery.core.update

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.security.MessageDigest
import java.util.HexFormat

/** Exercise the actual API-37 private filesystem provider with fictional bytes.
 * This deliberately does not assert APK validity, production signer or READY. */
class UpdateReadyCandidateAndroidTest {
    @Test fun privateCandidateReopensOnlyAfterFreshBoundedDigest() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "synthetic-ready-").toFile()
        try {
            val candidate = UpdateReadyCandidate.create(root)
            val original = byteArrayOf(1,2,3,4,5)
            val digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original))
            Files.write(candidate.toPath(), original)
            val reopened = UpdateReadyCandidate.rehash(root, candidate.name, original.size.toLong(), digest) { false }
            assertEquals(candidate, reopened)
            Files.write(reopened.toPath(), byteArrayOf(1,2,3,4,6))
            try {
                UpdateReadyCandidate.rehash(root, candidate.name, original.size.toLong(), digest) { false }
                fail("Corrupt candidate was admitted")
            } catch (_: java.io.IOException) {}
            UpdateReadyCandidate.discard(root, candidate.name)
            assertFalse(candidate.exists())
        } finally { root.deleteRecursively() }
    }
}
