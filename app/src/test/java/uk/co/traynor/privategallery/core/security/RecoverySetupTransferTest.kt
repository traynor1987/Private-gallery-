package uk.co.traynor.privategallery.core.security

import org.junit.Assert.*
import org.junit.Test
import javax.crypto.AEADBadTagException

class RecoverySetupTransferTest {
    private val original = "Az-_" + "b".repeat(39)

    @Test
    fun retainedDisplayRequiresTheSameSetupAndVaultKey() {
        val transfer = RecoverySetupTransfer()
        val vaultKey = ByteArray(32) { it.toByte() }
        val wrongKey = ByteArray(32)
        try {
            transfer.rememberKey("pending-envelope-one", original.toCharArray(), vaultKey)
            assertNull(transfer.revealKey("different-envelope", vaultKey))
            assertThrows(AEADBadTagException::class.java) {
                transfer.revealKey("pending-envelope-one", wrongKey)
            }
            val revealed = checkNotNull(transfer.revealKey("pending-envelope-one", vaultKey))
            try {
                assertArrayEquals(original.toCharArray(), revealed)
            } finally {
                revealed.fill('\u0000')
            }
            transfer.clear()
            assertNull(transfer.revealKey("pending-envelope-one", vaultKey))
        } finally {
            transfer.clear()
            vaultKey.fill(0)
            wrongKey.fill(0)
        }
    }

    @Test
    fun importNormalisesOnlyPresentationFormattingAndBoundsInput() {
        val formatted = "\uFEFF  " + original.chunked(5).joinToString("\r\n\t") + "=\n"
        assertEquals(original, RecoverySetupInput.read(formatted.byteInputStream()))
        assertEquals(original, RecoverySetupInput.parse(original))
        assertNull(RecoverySetupInput.parse(original.removePrefix("Az-")))
        assertNull(RecoverySetupInput.parse(original + "=="))
        assertNull(RecoverySetupInput.parse(original.replace('-', '+')))
        assertNull(RecoverySetupInput.read((" ".repeat(1024) + original).byteInputStream()))
    }
}
