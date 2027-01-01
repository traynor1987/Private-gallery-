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
        val unassessed = GuardianInboxRow("one", System.currentTimeMillis() - 1000L, GuardianInboxSection.PENDING, 0L)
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
        compose.onNodeWithTag("whats-up-conversation-score").assertTextEquals("Score pending")
        compose.runOnIdle { checked.value = true }
        description("Insufficient AI evidence for recent trend")
        compose.runOnIdle { cloud.value = mapOf("one" to ConversationMessageEvidence(ConversationEvidenceKind.NEUTRAL)) }
        description("Recent seven-day score: 0 of −500 to +500", .5f)
        compose.onNodeWithTag("whats-up-conversation-score").assertTextEquals("0")
        compose.runOnIdle { cloud.value = mapOf("one" to ConversationMessageEvidence(ConversationEvidenceKind.EMPATHETIC)) }
        description("Recent seven-day score: -25 of −500 to +500", .475f)
        compose.onNodeWithTag("whats-up-conversation-score").assertTextEquals("-25")
        compose.runOnIdle { rows.value = rows.value + (1..24).map { unassessed.copy(id = "missing-$it") } }
        description("Insufficient AI evidence for recent trend")
        compose.onNodeWithText("Insufficient AI evidence").assertIsDisplayed()
        compose.runOnIdle { rows.value = listOf(unassessed) }
        compose.runOnIdle {
            rows.value = rows.value + unassessed.copy(id = "two")
            cloud.value = cloud.value + ("two" to concerningMessageEvidence(75))
        }
        description("Recent seven-day score: 50 of −500 to +500", .55f, 75L)
        compose.onNodeWithTag("whats-up-conversation-score").assertTextEquals("+50")
        compose.onNodeWithTag("whats-up-conversation-points").assertIsDisplayed()
        compose.runOnIdle {
            rows.value = rows.value + (1..1700).map { unassessed.copy(id = "normal-$it") }
            cloud.value = cloud.value + (1..1700).associate { "normal-$it" to ConversationMessageEvidence(ConversationEvidenceKind.NEUTRAL) }
        }
        description("Recent seven-day score: 50 of −500 to +500", .55f, 75L)
        compose.runOnIdle { checked.value = false }
        description("AI evidence unavailable or checking · local evidence only")
        compose.runOnIdle { checked.value = true }
        description("Recent seven-day score: 50 of −500 to +500", .55f, 75L)
    }
    @Test fun aggregateReaderRetriesTemporaryUnavailabilityAndDiscardsOnRevocation() {
        val row = GuardianInboxRow("one", System.currentTimeMillis() - 1000L, GuardianInboxSection.READY, 0L)
        val access = mutableStateOf(true)
        val calls = java.util.concurrent.atomic.AtomicInteger()
        compose.setContent {
            MaterialTheme {
                val evidence = rememberConversationMeterEvidence(setOf("one"), "thread", access.value,
                    allowed = { access.value }, load = { _, stillAllowed ->
                        check(stillAllowed())
                        if (calls.incrementAndGet() == 1) null else mapOf(
                            "one" to ConversationMessageEvidence(ConversationEvidenceKind.EMPATHETIC),
                            "different-thread" to concerningMessageEvidence(75),
                        )
                    })
                ConversationConcernMeter(listOf(row), evidence.orEmpty(), evidence != null)
            }
        }
        compose.waitUntil(5_000) { calls.get() >= 2 }
        compose.onNodeWithTag("whats-up-conversation-spectrum").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Recent seven-day score: -25 of −500 to +500"))
        compose.onNodeWithTag("whats-up-conversation-points").assertTextEquals("0 concern pts")
        compose.runOnIdle { access.value = false }
        compose.onNodeWithTag("whats-up-conversation-spectrum").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "AI evidence unavailable or checking · local evidence only"))
    }

}
