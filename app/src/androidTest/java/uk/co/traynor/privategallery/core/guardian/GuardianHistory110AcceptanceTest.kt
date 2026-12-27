package uk.co.traynor.privategallery.core.guardian

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.launcher.ConversationEvidenceKind
import uk.co.traynor.privategallery.launcher.LocalHistoryScope
import uk.co.traynor.privategallery.launcher.conversationEvidenceTotals
import uk.co.traynor.privategallery.launcher.localHistoryTargets
import uk.co.traynor.privategallery.launcher.whatsUpConversationEntries

/** Entire retained local history, including captures beyond a 32-row page and legacy
 * account-less rows. Synthetic archive fixture only; never connects to a provider. */
@RunWith(AndroidJUnit4::class)
class GuardianHistory110AcceptanceTest {
    @Test fun explicitHistoryReviewPersistsAllBatchesAndKeepsHarmIndependentOfNormalMessages() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        val days = GuardianCapture.retention(context)
        val now = guardianInboxClock(context)
        store.clear()
        store.resetLearning()
        try {
            val normal = (0 until 65).map { index -> GuardianCaptureEntry(now.wall - 65_000L + index * 1000L,
                "fixture", "See you tomorrow.") }
            val cues = listOf(
                GuardianCaptureEntry(now.wall - 100_000L, "fixture", "I will hurt you."),
                GuardianCaptureEntry(now.wall - 99_000L, "fixture", "After everything I have done for you."),
                GuardianCaptureEntry(now.wall - 98_000L, "fixture", "Shut the fuck up."),
                GuardianCaptureEntry(now.wall - 97_000L, "fixture", "Could we discuss it after lunch?"),
            )
            // All rows begin unassessed. The second capture lacks account provenance,
            // so the explicit on-device expanded review, not automatic cloud, includes it.
            assertTrue(store.append(GuardianCaptureEvent(0L, "shortcut:build110-normal", now.wall,
                normal, captureAccount = "MAIN_WHATSAPP"), days, now.wall, assess = false, clock = now).allDurable)
            assertTrue(store.append(GuardianCaptureEvent(0L, "shortcut:build110-legacy", now.wall, cues),
                days, now.wall, assess = false, clock = now).allDurable)
            val raw = store.whatsUpRows(days, now)
            assertEquals(69, raw.size)
            val before = conversationEvidenceTotals(raw, emptyMap(), now.wall)
            assertEquals(0, before.reviewed)
            assertEquals(0L, before.all.points)
            val entries = whatsUpConversationEntries(raw, false)
            val targets = localHistoryTargets(entries, LocalHistoryScope.ALL, emptySet(), ownerExpanded = true)
            assertEquals(69, targets.ids.size)
            assertEquals(0, targets.cached)
            assertNull(store.reviewLocalHistoryBatch(targets.ids.take(32).toSet(), days, now, { false }, ownerExpanded = true))
            val batches = targets.ids.chunked(32)
            assertEquals(listOf(32, 32, 5), batches.map { it.size })
            for (batch in batches) {
                assertEquals(LocalHistoryReviewBatch(batch.size, 0, 0),
                    GuardianCaptureStore(context).reviewLocalHistoryBatch(batch.toSet(), days, now, { true }, ownerExpanded = true))
            }
            val reopened = GuardianCaptureStore(context)
            val after = reopened.whatsUpRows(days, now)
            assertEquals(raw.map { it.id }.toSet(), after.map { it.id }.toSet())
            assertEquals(raw.associate { it.id to (it.section to it.assessment) },
                after.associate { it.id to (it.section to it.assessment) })
            assertTrue(after.all { it.localHistoryReviewSaved })
            val totals = conversationEvidenceTotals(after, emptyMap(), now.wall)
            assertEquals(69, totals.reviewed)
            assertEquals(0, totals.cloudReviewed)
            assertEquals(65, totals.count(ConversationEvidenceKind.NEUTRAL))
            assertEquals(2, totals.count(ConversationEvidenceKind.HARMFUL))
            assertEquals(1, totals.count(ConversationEvidenceKind.CAUTION))
            assertEquals(1, totals.count(ConversationEvidenceKind.INCONCLUSIVE))
            assertEquals(150L, totals.all.points)
            assertEquals(3, totals.all.concerning)
            assertEquals(0, totals.count(ConversationEvidenceKind.UNASSESSED))
            for (batch in batches) {
                assertEquals(LocalHistoryReviewBatch(0, batch.size, 0),
                    reopened.reviewLocalHistoryBatch(batch.toSet(), days, now, { true }, ownerExpanded = true))
            }
            assertEquals(totals, conversationEvidenceTotals(reopened.whatsUpRows(days, now), emptyMap(), now.wall))
        } finally {
            store.clear()
            store.resetLearning()
        }
    }
}
