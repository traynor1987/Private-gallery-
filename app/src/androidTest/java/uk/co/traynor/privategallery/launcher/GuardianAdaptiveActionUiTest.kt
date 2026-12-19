package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.guardian.AdaptiveGuardianActionPolicy
import uk.co.traynor.privategallery.core.guardian.AdaptiveGuardianPolicy

class GuardianAdaptiveActionUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val source = AdaptiveGuardianPolicy.Source("a".repeat(64), "com.whatsapp", "MAIN_WHATSAPP",
        42L, "person-key:fixture")

    @Test fun exactMessageNeedsSecondTapAndRevocationPreventsHandoff() {
        val allowed = mutableStateOf(true)
        val calls = mutableListOf<AdaptiveGuardianActionPolicy.Action>()
        val recommendation = AdaptiveGuardianPolicy.Recommendation(source, AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY, 15)
        compose.setContent {
            GuardianAdaptiveActionUi(recommendation, { allowed.value }) { permit, action ->
                assertEquals(source, permit.source())
                calls += action
                "Fixture result"
            }
        }
        compose.onNodeWithTag("guardian-adaptive-review").performClick()
        compose.runOnIdle { assertEquals(0, calls.size); allowed.value = false }
        compose.onNodeWithTag("guardian-adaptive-allow-once").performClick()
        compose.onNodeWithText("Approval expired. Review again.").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, calls.size); allowed.value = true }
        compose.onNodeWithTag("guardian-adaptive-review").performClick()
        compose.onNodeWithTag("guardian-adaptive-allow-once").performClick()
        compose.onNodeWithText("Fixture result").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(AdaptiveGuardianActionPolicy.Action.HOLD_EXACT_MESSAGE), calls) }
    }

    @Test fun widerScopeCanOnlyRequestExistingControls() {
        val calls = mutableListOf<AdaptiveGuardianActionPolicy.Action>()
        val recommendation = AdaptiveGuardianPolicy.Recommendation(source,
            AdaptiveGuardianPolicy.Scope.MESSAGE_AND_MAIN_WHATSAPP, 60)
        compose.setContent {
            GuardianAdaptiveActionUi(recommendation, { true }) { _, action -> calls += action; null }
        }
        compose.onNodeWithTag("guardian-adaptive-review").performClick()
        compose.onNodeWithText("Allow once").assertDoesNotExist()
        compose.onNodeWithText("Open NovaOS").assertIsDisplayed()
        compose.onNodeWithTag("guardian-adaptive-allow-once").performClick()
        compose.runOnIdle { assertEquals(listOf(AdaptiveGuardianActionPolicy.Action.REVIEW_SANCTUARY_CONTROLS), calls) }
    }
}
