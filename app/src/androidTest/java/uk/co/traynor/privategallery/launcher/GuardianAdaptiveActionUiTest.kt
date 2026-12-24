package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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

    // The production recommendation is a sequence of sibling controls in a
    // scrolling conversation column. An uncontained setContent root stacks
    // independent Text/Row/Button nodes on top of each other and misroutes taps.
    private fun setConversationContent(content: @Composable () -> Unit) {
        compose.setContent {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { content() }
        }
    }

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

    @Test fun dismissAndRestoreOnlyCurrentRecommendationWithoutDispatch() {
        val first=AdaptiveGuardianPolicy.Recommendation(source,AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY,15)
        val second=AdaptiveGuardianPolicy.Recommendation(source,AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY,30)
        val current=mutableStateOf(first)
        var calls=0
        setConversationContent { GuardianAdaptiveRecommendationCard(current.value,{true}) { _,_ -> calls++; null } }
        compose.onNodeWithTag("guardian-adaptive-dismiss").performClick()
        compose.onNodeWithTag("guardian-adaptive-review").assertDoesNotExist()
        compose.onNodeWithText("Suggestion dismissed for this view. Protection and automatic settings are unchanged.").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0,calls) }
        compose.onNodeWithTag("guardian-adaptive-restore").performClick()
        compose.onNodeWithTag("guardian-adaptive-review").assertIsDisplayed()
        compose.onNodeWithTag("guardian-adaptive-review").performClick()
        compose.onNodeWithTag("guardian-adaptive-dismiss").assertDoesNotExist()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("guardian-adaptive-dismiss").performClick()
        compose.runOnIdle { current.value=second; assertEquals(0,calls) }
        compose.onNodeWithTag("guardian-adaptive-review").assertIsDisplayed()
        compose.onNodeWithTag("guardian-adaptive-restore").assertDoesNotExist()
    }

    @Test fun existingMessageProtectionNeverOffersSecondCooldownButWiderManualReviewRemains() {
        val current = mutableStateOf(AdaptiveGuardianPolicy.Recommendation(source,
            AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY, 15))
        val active = mutableStateOf(true)
        var calls = 0
        compose.setContent {
            GuardianAdaptiveRecommendationCard(current.value, { true },
                priorMessageProtection = true, activeMessageCooldown = active.value) { _, _ -> calls++; null }
        }
        compose.onNodeWithText("This message already has a cooldown. Its timer will not be changed.").assertIsDisplayed()
        compose.onNodeWithTag("guardian-adaptive-review").assertDoesNotExist()
        compose.onNodeWithTag("guardian-adaptive-allow-once").assertDoesNotExist()
        compose.runOnIdle { active.value = false }
        compose.onNodeWithText("This message already has a protection decision. Nova will not change it.").assertIsDisplayed()
        compose.runOnIdle {
            current.value = AdaptiveGuardianPolicy.Recommendation(source,
                AdaptiveGuardianPolicy.Scope.MESSAGE_AND_MAIN_WHATSAPP, 60)
            assertEquals(0, calls)
        }
        compose.onNodeWithTag("guardian-adaptive-review").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, calls) }
    }

    @Test fun persistedDismissalRequiresSuccessfulWriteAndSurvivesRecomposition() {
        val recommendation = AdaptiveGuardianPolicy.Recommendation(source,
            AdaptiveGuardianPolicy.Scope.MESSAGE_ONLY, 15)
        val saved = mutableStateOf(false)
        val fail = mutableStateOf(true)
        var calls = 0
        compose.setContent {
            GuardianAdaptiveRecommendationCard(recommendation, { true },
                savedDismissal = saved.value, persistDismissal = { dismissed ->
                    calls++
                    if (fail.value) false else { saved.value = dismissed; true }
                }) { _, _ -> error("Presentation feedback must not dispatch") }
        }
        compose.onNodeWithTag("guardian-adaptive-dismiss").performClick()
        compose.onNodeWithText("Could not save this suggestion choice. Review it again.").assertIsDisplayed()
        compose.onNodeWithTag("guardian-adaptive-review").assertIsDisplayed()
        compose.runOnIdle { fail.value = false }
        compose.onNodeWithTag("guardian-adaptive-dismiss").performClick()
        compose.onNodeWithText("Suggestion dismissed for this message. Protection and automatic settings are unchanged.").assertIsDisplayed()
        compose.runOnIdle { assertEquals(true, saved.value); assertEquals(2, calls) }
        compose.onNodeWithTag("guardian-adaptive-restore").performClick()
        compose.onNodeWithTag("guardian-adaptive-review").assertIsDisplayed()
        compose.runOnIdle { assertEquals(false, saved.value); assertEquals(3, calls) }
    }

    @Test fun explanationShowsBasisOnlyWhenRequested() {
        val basis=mutableStateOf(uk.co.traynor.privategallery.core.guardian.GuardianTagEvidencePolicy.Basis.UNCERTAIN)
        compose.setContent { GuardianTagEvidenceUi(basis.value) }
        compose.onNodeWithTag("guardian-tag-evidence-basis").assertDoesNotExist()
        compose.onNodeWithTag("guardian-tag-evidence-toggle").performClick()
        compose.onNodeWithText("The local assessment is uncertain or has insufficient context.").assertIsDisplayed()
        compose.onNodeWithText("Local rule-based evidence, not a calibrated confidence score or guarantee of safety.").assertIsDisplayed()
        compose.runOnIdle { basis.value=uk.co.traynor.privategallery.core.guardian.GuardianTagEvidencePolicy.Basis.ACTIVE_PROTECTION }
        compose.onNodeWithTag("guardian-tag-evidence-basis").assertDoesNotExist()
    }
    @Test fun immediateMainPauseIsSeparateSecondTapAndCannotUseRevokedConsent() {
        val permitted = mutableStateOf(true)
        val calls = mutableListOf<AdaptiveGuardianActionPolicy.Action>()
        val recommendation = AdaptiveGuardianPolicy.Recommendation(source,
            AdaptiveGuardianPolicy.Scope.ADAPTIVE_SANCTUARY_REVIEW, 120)
        compose.setContent {
            GuardianAdaptiveActionUi(recommendation, { permitted.value }) { _, action -> calls += action; null }
        }
        compose.onNodeWithTag("guardian-adaptive-pause-main").performClick()
        compose.onNodeWithText("Pause once now").assertIsDisplayed()
        compose.onNodeWithText("Open NovaOS").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, calls.size); permitted.value = false }
        compose.onNodeWithTag("guardian-adaptive-allow-once").performClick()
        compose.onNodeWithText("Approval expired. Review again.").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, calls.size); permitted.value = true }
        compose.onNodeWithTag("guardian-adaptive-pause-main").performClick()
        compose.onNodeWithTag("guardian-adaptive-allow-once").performClick()
        compose.runOnIdle { assertEquals(listOf(AdaptiveGuardianActionPolicy.Action.PAUSE_VERIFIED_MAIN_ROWS), calls) }
    }

    // Historical test identity retained: Sanctuary handoff itself remains manual-controls only.
    @Test fun widerScopeCanOnlyRequestExistingControls() {
        val calls = mutableListOf<AdaptiveGuardianActionPolicy.Action>()
        val recommendation = AdaptiveGuardianPolicy.Recommendation(source,
            AdaptiveGuardianPolicy.Scope.MESSAGE_AND_MAIN_WHATSAPP, 60)
        setConversationContent {
            GuardianAdaptiveActionUi(recommendation, { true }) { _, action -> calls += action; null }
        }
        compose.onNodeWithTag("guardian-adaptive-review").performClick()
        compose.onNodeWithText("Allow once").assertDoesNotExist()
        compose.onNodeWithText("Open NovaOS").assertIsDisplayed()
        compose.onNodeWithTag("guardian-adaptive-allow-once").performClick()
        compose.runOnIdle { assertEquals(listOf(AdaptiveGuardianActionPolicy.Action.REVIEW_SANCTUARY_CONTROLS), calls) }
    }
}
