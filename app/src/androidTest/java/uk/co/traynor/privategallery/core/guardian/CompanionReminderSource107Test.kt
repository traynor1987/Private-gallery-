package uk.co.traynor.privategallery.core.guardian

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompanionReminderSource107Test {
    @Test fun exactLowRiskSourceRetiresOnConcealmentOwnerWarningOrHold() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = GuardianCaptureStore(context)
        val now = guardianInboxClock(context)
        val message = "Can you collect my parcel tomorrow?"
        var thread: String? = null
        store.clear()
        store.resetLearning()
        try {
            assertTrue(store.teach(message, GuardianAssessment.LOW_RISK))
            assertTrue(store.append(GuardianCaptureEvent(0, "shortcut:companion-source-fixture", now.wall,
                listOf(GuardianCaptureEntry(now.wall, "synthetic", message)), captureAccount = "MAIN_WHATSAPP"),
                7, now.wall, clock = now).allDurable)
            val row = store.whatsUpRows(7, now).single()
            val exactThread = uk.co.traynor.privategallery.launcher.whatsUpConversationEntries(
                listOf(row), false).single().stableId
            thread = exactThread
            assertTrue(row.companionReminderEligible())
            fun suggest(body: String = message, allowed: Boolean = true) =
                store.companionReminderSuggestion(row.id, body, exactThread, 7, now) { allowed }
            assertNull(suggest(allowed = false))
            // This fixture has no live source permission/consent; a metadata or title
            // review from the new notification route must fail closed.
            assertTrue(store.companionNotificationReviewRows(7, now) { false }.isEmpty())
            assertTrue(store.companionNotificationReviewRows(7, now) { true }.isEmpty())
            assertNull(store.companionNotificationReviewSuggestion(row.id, 7, now) { false })
            assertNull(store.companionNotificationReviewSuggestion(row.id, 7, now) { true })
            assertNull(suggest(body = "Can you collect my parcel?"))
            assertEquals("collect my parcel tomorrow", suggest()?.excerpt())
            // A locally visible fixture is not sufficient authority for automatic analysis.
            assertNull(store.companionReminderSuggestion(row.id, message, exactThread, 7, now, automatic = true) { true })
            assertFalse(store.automaticCompanionReminderSourceCurrent(row.id, exactThread, 7, now) { true })
            assertFalse(store.automaticCompanionReminderSourceCurrent(row.id, exactThread, 7, now) { false })
            // A durable read marker is necessary but cannot grant source consent.
            assertTrue(store.markWhatsUpRead(setOf(row.id), 7, now))
            assertTrue(store.whatsUpRows(7, now).single().whatsUpRead)
            assertNull(store.companionReminderSuggestion(row.id, message, exactThread, 7, now, automatic = true) { true })
            assertFalse(store.automaticCompanionReminderSourceCurrent(row.id, exactThread, 7, now) { true })
            store.setWhatsUpConversationConcealed(exactThread, setOf(row.id), true)
            assertNull(suggest())
            store.setWhatsUpConversationConcealed(exactThread, setOf(row.id), false)
            assertNotNull(suggest())
            assertTrue(store.prepareInboxReview(row.id, 7, now) != null)
            assertTrue(store.labelConversationMessage(row.id, GuardianAssessment.UPSETTING, 7, now))
            assertNull(suggest())
            assertTrue(store.labelConversationMessage(row.id, null, 7, now))
            assertTrue(store.reviewInboxMessage(row.id, GuardianInboxAction.HOLD, 7, now))
            assertNull(suggest())
        } finally {
            thread?.let { exactThread ->
                val ids = store.whatsUpConcealedConversations()[exactThread].orEmpty()
                if (ids.isNotEmpty()) store.setWhatsUpConversationConcealed(exactThread, ids, false)
            }
            store.clear()
            store.resetLearning()
        }
    }

    @Test fun metadataGateRejectsUnknownPartialPreviouslyProtectedAndHistory() {
        val row = GuardianInboxRow("synthetic", 0, GuardianInboxSection.READY, 0,
            GuardianAssessment.LOW_RISK, originalAssessment = GuardianAssessment.LOW_RISK,
            partialCapture = false, localModelVersion = 2, patterns = emptySet(),
            assessmentReason = GuardianAssessmentReason.ROUTINE)
        assertTrue(row.companionReminderEligible())
        // Exact persisted row, not an optimistic display badge or another merged copy.
        val unread = row.copy(whatsUpRead = false)
        val read = row.copy(whatsUpRead = true)
        assertFalse(listOf(unread).companionAutomaticSourceReady(row.id))
        assertFalse(listOf(unread, read.copy(id = "other-copy")).companionAutomaticSourceReady(row.id))
        assertTrue(listOf(read).companionAutomaticSourceReady(row.id))
        assertFalse(listOf(read, unread).companionAutomaticSourceReady(row.id))
        assertFalse(listOf(read.copy(whatsUpHeld = true)).companionAutomaticSourceReady(row.id))
        assertFalse(row.copy(assessment = GuardianAssessment.UNCERTAIN).companionReminderEligible())
        assertFalse(row.copy(originalAssessment = GuardianAssessment.UPSETTING).companionReminderEligible())
        assertFalse(row.copy(ownerLabel = GuardianAssessment.UNCERTAIN).companionReminderEligible())
        assertFalse(row.copy(partialCapture = true).companionReminderEligible())
        assertFalse(row.copy(partialCapture = null).companionReminderEligible())
        assertFalse(row.copy(localModelVersion = 1).companionReminderEligible())
        assertFalse(row.copy(localModelVersion = null).companionReminderEligible())
        assertFalse(row.copy(patterns = null).companionReminderEligible())
        assertFalse(row.copy(assessmentReason = null).companionReminderEligible())
        assertFalse(row.copy(assessmentReason = GuardianAssessmentReason.INSUFFICIENT_CONTEXT).companionReminderEligible())
        assertFalse(row.copy(whatsUpHeld = true).companionReminderEligible())
        assertFalse(row.copy(section = GuardianInboxSection.HISTORY).companionReminderEligible())
    }
}
