package uk.co.traynor.privategallery.launcher

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.guardian.GuardianInboxRow
import uk.co.traynor.privategallery.core.guardian.GuardianInboxSection

/** The spectrum updates from synthetic exact-result state, with no real message or paid call. */
class ConversationSpectrum110UiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun needleStatesExposeNoEvidenceEmpathyNeutralAndAccumulatedHarm() {
        val unassessed = GuardianInboxRow("one", 0L, GuardianInboxSection.PENDING, 0L)
        val rows = mutableStateOf(listOf(unassessed))
        val cloud = mutableStateOf(emptyMap<String, ConversationMessageEvidence>())
        val checked = mutableStateOf(false)
        compose.setContent { MaterialTheme { ConversationConcernMeter(rows.value, if (checked.value) cloud.value else emptyMap(), checked.value) } }
        for (name in listOf("Empathetic", "Neutral", "Harmful")) compose.onNodeWithText(name).assertIsDisplayed()
        fun description(value: String, expectedNeedle: Float? = null, points: Long = 0L) {
            val spectrum = compose.onNodeWithTag("whats-up-conversation-spectrum").assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, value))
            compose.waitForIdle()
            spectrum.assert(if (expectedNeedle == null) SemanticsMatcher.keyNotDefined(ConversationNeedlePosition)
                else SemanticsMatcher.expectValue(ConversationNeedlePosition, expectedNeedle))
            compose.onNodeWithTag("whats-up-conversation-points").assertIsDisplayed().assertTextEquals("$points concern pts")
        }
        description("AI evidence unavailable or checking · local evidence only")
        compose.onNodeWithText("AI assessment not verified").assertIsDisplayed()
        compose.runOnIdle { checked.value = true }
        description("Not analysed")
        compose.runOnIdle { cloud.value = mapOf("one" to ConversationMessageEvidence(ConversationEvidenceKind.NEUTRAL)) }
        description("Neutral analysed evidence, no concern points", .5f)
        compose.runOnIdle { cloud.value = mapOf("one" to ConversationMessageEvidence(ConversationEvidenceKind.EMPATHETIC)) }
        description("Explicit empathetic evidence, no concern points", .4f)
        compose.runOnIdle {
            rows.value = rows.value + unassessed.copy(id = "two")
            cloud.value = cloud.value + ("two" to concerningMessageEvidence(75))
        }
        description("75 accumulated concern points", .875f, 75L)
        compose.onNodeWithTag("whats-up-conversation-points").assertIsDisplayed()
        compose.runOnIdle {
            rows.value = rows.value + (1..1700).map { unassessed.copy(id = "normal-$it") }
            cloud.value = cloud.value + (1..1700).associate { "normal-$it" to ConversationMessageEvidence(ConversationEvidenceKind.NEUTRAL) }
        }
        description("75 accumulated concern points", .875f, 75L)
        compose.runOnIdle { checked.value = false }
        description("AI evidence unavailable or checking · local evidence only")
        compose.runOnIdle { checked.value = true }
        description("75 accumulated concern points", .875f, 75L)
    }
}
