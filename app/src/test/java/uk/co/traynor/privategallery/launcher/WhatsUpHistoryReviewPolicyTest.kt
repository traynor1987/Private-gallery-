package uk.co.traynor.privategallery.launcher

import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.guardian.*

class WhatsUpHistoryReviewPolicyTest {
    private fun row(id: String, account: String, reviewed: Boolean = false) =
        GuardianInboxRow(id, 10L, GuardianInboxSection.READY, 0L,
            assessment = GuardianAssessment.LOW_RISK,
            conversation = GuardianConversationKey(GUARDIAN_WHATSAPP, 0L, "person:$account"),
            captureAccount = account, partialCapture = false,
            localHistoryPatterns = if (reviewed) emptySet() else null)

    @Test fun verifiedHistoryScopeExcludesProtectedOrAmbiguousRowsAndCountsCached() {
        val first = row("first", "MAIN_WHATSAPP", true)
        val second = row("second", "DUAL_MESSENGER").copy(
            conversation = GuardianConversationKey(GUARDIAN_WHATSAPP, 7L, "person:dual"))
        val held = first.copy(id = "held", whatsUpHeld = true)
        val unknown = first.copy(id = "unknown", captureAccount = null)
        val partial = first.copy(id = "partial", partialCapture = true)
        val entries = whatsUpConversationEntries(listOf(first, second, held, unknown, partial), false)
        assertEquals(setOf("first", "second"), localHistoryTargets(entries, LocalHistoryScope.ALL, emptySet()).ids)
        assertEquals(1, localHistoryTargets(entries, LocalHistoryScope.ALL, emptySet()).cached)
        assertEquals(setOf("second"), localHistoryTargets(entries, LocalHistoryScope.SERVICES, setOf("DUAL_MESSENGER")).ids)
        val mainEntry = entries.single { it.messages.any { row -> row.id == "first" } }
        assertEquals(setOf("first"), localHistoryTargets(entries, LocalHistoryScope.CONVERSATIONS, setOf(mainEntry.stableId)).ids)
        assertTrue(localHistoryTargets(entries, LocalHistoryScope.CONVERSATIONS, emptySet()).ids.isEmpty())
        assertFalse(eligibleLocalHistoryReview(first.copy(assessment = GuardianAssessment.UPSETTING)))
        assertFalse(eligibleLocalHistoryReview(first.copy(partialCapture = null)))
    }
}