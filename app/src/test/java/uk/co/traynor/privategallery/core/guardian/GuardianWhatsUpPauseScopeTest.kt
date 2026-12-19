package uk.co.traynor.privategallery.core.guardian

import org.junit.Assert.*
import org.junit.Test

class GuardianWhatsUpPauseScopeTest {
    private fun row(profile: Long, account: String?, app: String = "com.whatsapp") =
        GuardianInboxRow("fixture", 0, GuardianInboxSection.READY, 0,
            conversation = GuardianConversationKey(app, profile, "person-key:fixture"), captureAccount = account)

    @Test fun onlyExactVerifiedMainRowsArePausedUntilExpiry() {
        val state = GuardianWhatsUpPause.Snapshot(42, 1000, true, 0)
        assertTrue(state.blocks(row(42, "MAIN_WHATSAPP"), 999))
        assertFalse(state.blocks(row(42, "MAIN_WHATSAPP"), 1000))
        assertFalse(state.blocks(row(43, "DUAL_MESSENGER"), 999))
        assertFalse(state.blocks(row(43, "MAIN_WHATSAPP"), 999))
        assertFalse(state.blocks(row(42, null), 999))
        assertFalse(state.blocks(row(42, "MAIN_WHATSAPP", "com.facebook.orca"), 999))
        assertFalse(state.copy(active = false).blocks(row(42, "MAIN_WHATSAPP"), 999))
    }
}
