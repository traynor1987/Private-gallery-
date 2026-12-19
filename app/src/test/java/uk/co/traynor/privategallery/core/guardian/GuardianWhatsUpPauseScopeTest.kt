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

    @Test fun launcherGateRequiresSeparateOptInAndVerifiedPersonalTarget() {
        val displayOnly = GuardianWhatsUpPause.Snapshot(42, 1000, true, 0)
        assertFalse(displayOnly.blocksNovaLaunch(42, "com.whatsapp", true, now = 999))
        val launch = displayOnly.copy(restrictNovaLaunch = true)
        assertTrue(launch.blocksNovaLaunch(42, "com.whatsapp", true, now = 999))
        assertFalse(launch.blocksNovaLaunch(42, "com.whatsapp", false, now = 999))
        assertFalse(launch.blocksNovaLaunch(43, "com.whatsapp", true, now = 999))
        assertFalse(launch.blocksNovaLaunch(42, "com.whatsapp.w4b", true, now = 999))
        assertFalse(launch.blocksNovaLaunch(42, "com.android.dialer", true, now = 999))
        assertFalse(launch.blocksNovaLaunch(42, "com.whatsapp", true, now = 1000))
        assertFalse(launch.copy(active = false).blocksNovaLaunch(42, "com.whatsapp", true, now = 999))
    }

    @Test fun quietNovaNoticeRequiresSeparateOptInAndExactMainRow() {
        val displayOnly = GuardianWhatsUpPause.Snapshot(42, 1000, true, 0)
        assertFalse(displayOnly.quietNotice(row(42, "MAIN_WHATSAPP"), 999))
        val quiet = displayOnly.copy(quietNovaNotices = true)
        assertTrue(quiet.quietNotice(row(42, "MAIN_WHATSAPP"), 999))
        assertFalse(quiet.quietNotice(row(43, "DUAL_MESSENGER"), 999))
        assertFalse(quiet.quietNotice(row(42, null), 999))
        assertFalse(quiet.quietNotice(row(43, "MAIN_WHATSAPP"), 999))
        assertFalse(quiet.quietNotice(row(42, "MAIN_WHATSAPP", "com.facebook.orca"), 999))
        assertFalse(quiet.quietNotice(row(42, "MAIN_WHATSAPP"), 1000))
        assertFalse(quiet.copy(active = false).quietNotice(row(42, "MAIN_WHATSAPP"), 999))
    }
}
