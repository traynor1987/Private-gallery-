package uk.co.traynor.privategallery.launcher

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.guardian.GuardianWhatsUpPause

class GuardianWhatsUpPauseControlsTest {
    @get:Rule val compose = createComposeRule()
    @Test fun armRequiresSecondTapAndFreshPermission() {
        var allowed = true
        var count = 0
        val state = mutableStateOf<GuardianWhatsUpPause.Snapshot?>(null)
        compose.setContent { MaterialTheme {
            GuardianWhatsUpPauseConsent(state.value, true, true, 30, { allowed },
                { _, _ -> count++; state.value = GuardianWhatsUpPause.Snapshot(42, Long.MAX_VALUE, false, 0); true },
                { state.value = null })
        } }
        compose.onNodeWithTag("guardian-whats-up-pause-arm").performClick()
        compose.runOnIdle { assertEquals(0, count); allowed = false }
        compose.onNodeWithTag("guardian-whats-up-pause-confirm").performClick()
        compose.runOnIdle { assertEquals(0, count); allowed = true }
        // Refresh UI following the revoked permission; a separate fixture below verifies active cancellation.
        compose.onNodeWithText("Could not arm. Verify current Guardian permission.").assertExists()
    }
    @Test fun activePauseCanBeCancelledAndDoesNotClaimAppBlocking() {
        var count = 0
        val state = mutableStateOf<GuardianWhatsUpPause.Snapshot?>(null)
        compose.setContent { MaterialTheme {
            GuardianWhatsUpPauseConsent(state.value, true, true, 30, { true },
                { _, _ -> count++; state.value = GuardianWhatsUpPause.Snapshot(42, Long.MAX_VALUE, true, 0); true },
                { state.value = null })
        } }
        compose.onNodeWithTag("guardian-whats-up-pause-arm").performClick()
        compose.onNodeWithTag("guardian-whats-up-pause-confirm").performClick()
        compose.runOnIdle { assertEquals(1, count) }
        compose.onNodeWithTag("guardian-whats-up-pause-status").assertTextEquals("Verified Main WhatsApp rows paused in What’s Up")
        compose.onNodeWithTag("guardian-whats-up-pause-cancel").performClick()
        compose.onNodeWithTag("guardian-whats-up-pause-arm").assertExists()
    }

    @Test fun launcherRestrictionNeverImplicitAndHasSeparateConsent() {
        val selected = mutableListOf<Boolean>()
        compose.setContent { MaterialTheme {
            GuardianWhatsUpPauseConsent(null, true, true, 30, { true },
                { choice, quiet -> assertEquals(false, quiet); selected.add(choice); true }, {})
        } }
        compose.onNodeWithTag("guardian-whats-up-pause-arm").performClick()
        compose.onNodeWithTag("guardian-nova-main-launch-opt-in").assertIsOff()
        compose.onNodeWithTag("guardian-whats-up-pause-confirm").performClick()
        compose.runOnIdle { assertEquals(listOf(false), selected) }
        compose.onNodeWithTag("guardian-whats-up-pause-arm").performClick()
        compose.onNodeWithTag("guardian-nova-main-launch-opt-in").performClick().assertIsOn()
        compose.onNodeWithTag("guardian-whats-up-pause-confirm").performClick()
        compose.runOnIdle { assertEquals(listOf(false, true), selected) }
    }

    @Test fun quietNovaNoticeConsentIsIndependentAndOffByDefault() {
        val selected = mutableListOf<Pair<Boolean, Boolean>>()
        compose.setContent { MaterialTheme {
            GuardianWhatsUpPauseConsent(null, true, true, 30, { true },
                { launch, quiet -> selected.add(launch to quiet); true }, {})
        } }
        compose.onNodeWithTag("guardian-whats-up-pause-arm").performClick()
        compose.onNodeWithTag("guardian-quiet-nova-notices-opt-in").assertIsOff()
        compose.onNodeWithTag("guardian-quiet-nova-notices-opt-in").performClick().assertIsOn()
        compose.onNodeWithTag("guardian-nova-main-launch-opt-in").assertIsOff()
        compose.onNodeWithTag("guardian-whats-up-pause-confirm").performClick()
        compose.runOnIdle { assertEquals(listOf(false to true), selected) }
    }
}
