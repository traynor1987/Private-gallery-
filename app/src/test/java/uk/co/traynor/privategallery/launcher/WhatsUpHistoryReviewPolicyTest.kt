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
            localHistoryPatterns = if (reviewed) emptySet() else null,
            localHistoryReviewSaved = reviewed)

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

    @Test fun explicitLocalHistoryConsentIncludesLegacyAndProtectedWithoutAutomaticAdmission() {
        val base = row("base", "MAIN_WHATSAPP")
        val history = (0 until 1700).map { index ->
            base.copy(id = "legacy-$index", partialCapture = null, captureAccount = null,
                assessment = GuardianAssessment.UPSETTING, section = GuardianInboxSection.PROTECTED,
                whatsUpHeld = true)
        }
        val entries = whatsUpConversationEntries(history + base, false)
        assertEquals(1, localHistoryTargets(entries, LocalHistoryScope.ALL, emptySet()).ids.size)
        assertEquals(1701, localHistoryTargets(entries, LocalHistoryScope.ALL, emptySet(), ownerExpanded = true).ids.size)
        assertTrue(history.none(::eligibleLocalHistoryReview))
        assertTrue(history.all(::eligibleOwnerLocalHistoryReview))
    }

    @Test fun durableInventoryResumesOnlyReadyAndExplainsExcluded() {
        val plan = HistoryReviewPlan(linkedMapOf("new" to HistoryCaptureStatus.READY,
            "saved" to HistoryCaptureStatus.SAVED, "uncertain" to HistoryCaptureStatus.CLAIMED,
            "secret" to HistoryCaptureStatus.SENSITIVE, "hidden" to HistoryCaptureStatus.CONCEALED,
            "receipt-only" to HistoryCaptureStatus.COMPLETED_UNAVAILABLE))
        assertEquals(listOf("new"), plan.pending)
        assertEquals(1, plan.counts[HistoryCaptureStatus.CLAIMED])
        assertEquals(6, plan.counts.values.sum())
        assertEquals(1, plan.counts[HistoryCaptureStatus.COMPLETED_UNAVAILABLE])
    }

    @Test fun isolatedUnconfirmedDoesNotStopEntireHistoryAndNeverRequeuesClaim() {
        val first = historyDispatchDecision(ScopedMessageDispatchOutcome.UNCONFIRMED, 0, false)
        assertTrue(first.advance)
        assertFalse(first.pause)
        val second = historyDispatchDecision(ScopedMessageDispatchOutcome.SAVED, first.consecutiveUnconfirmed, false)
        assertTrue(second.advance)
        assertFalse(second.pause)
        assertEquals(0, second.consecutiveUnconfirmed)
        val repeated = historyDispatchDecision(ScopedMessageDispatchOutcome.UNCONFIRMED, first.consecutiveUnconfirmed, false)
        assertTrue(repeated.advance)
        assertTrue(repeated.pause)
        val unavailable = historyDispatchDecision(ScopedMessageDispatchOutcome.UNAVAILABLE, 0, false)
        assertFalse(unavailable.advance)
        assertTrue(unavailable.pause)
        val halted = historyDispatchDecision(ScopedMessageDispatchOutcome.UNCONFIRMED, 0, true)
        assertTrue(halted.advance)
        assertTrue(halted.pause)
    }
    @Test fun legacyPatternOnlyIsNotCachedReviewCoverage() {
        val legacy = row("legacy", "MAIN_WHATSAPP").copy(localHistoryPatterns = emptySet())
        val targets = localHistoryTargets(whatsUpConversationEntries(listOf(legacy), false), LocalHistoryScope.ALL, emptySet())
        assertEquals(1, targets.ids.size)
        assertEquals(0, targets.cached)
    }
    @Test fun historicalRangeKeepsExactEligibleIdsAndNeverAddsUnconsentedRows() {
        val zone = java.time.ZoneId.of("Europe/London")
        val today = java.time.LocalDate.of(2026, 12, 27)
        fun at(daysAgo: Long) = today.minusDays(daysAgo).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val first = row("today", "MAIN_WHATSAPP").copy(time = at(0))
        val second = first.copy(id = "week", time = at(5))
        val older = first.copy(id = "older", time = at(29))
        val entries = whatsUpConversationEntries(listOf(first, second, older), false)
        val exact = HistoryReviewPlan(linkedMapOf("today" to HistoryCaptureStatus.OUTSIDE_SCOPE,
            "week" to HistoryCaptureStatus.READY, "older" to HistoryCaptureStatus.CLAIMED))
        val week = cloudHistoryRangePlan(exact, entries, NovaAnalysisRange.WEEK, today, zone, null, null)
        assertEquals(setOf("today", "week"), week.statusById.keys)
        assertEquals(listOf("week"), week.pending)
        assertEquals(listOf("week"), cloudHistoryRangePlan(exact, entries, NovaAnalysisRange.MONTH, today, zone, null, null).pending)
        assertTrue(cloudHistoryRangePlan(exact, entries, NovaAnalysisRange.TODAY, today, zone, null, null).pending.isEmpty())
    }

    @Test fun localRangeNeverAddsProtectedOrOtherServiceIds() {
        val zone = java.time.ZoneId.of("Europe/London")
        val today = java.time.LocalDate.of(2026, 12, 27)
        fun at(daysAgo: Long) = today.minusDays(daysAgo).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val first = row("today", "MAIN_WHATSAPP", true).copy(time = at(0))
        val old = first.copy(id = "old", time = at(9), localHistoryReviewSaved = false)
        val held = first.copy(id = "held", section = GuardianInboxSection.PROTECTED,
            whatsUpHeld = true, assessment = GuardianAssessment.UPSETTING, localHistoryReviewSaved = false)
        val other = row("other", "DUAL_MESSENGER").copy(time = at(0),
            conversation = GuardianConversationKey(GUARDIAN_WHATSAPP, 7L, "person:dual"))
        val entries = whatsUpConversationEntries(listOf(first, old, held, other), false)
        val selected = setOf("MAIN_WHATSAPP")
        val week = localHistoryTargets(entries, LocalHistoryScope.SERVICES, selected,
            range = NovaAnalysisRange.WEEK, today = today, zone = zone)
        assertEquals(setOf("today"), week.ids)
        assertEquals(1, week.cached)
        assertEquals(2, week.retained)
        val expanded = localHistoryTargets(entries, LocalHistoryScope.SERVICES, selected, ownerExpanded = true,
            range = NovaAnalysisRange.WEEK, today = today, zone = zone)
        assertEquals(setOf("today", "held"), expanded.ids)
        val customInvalid = localHistoryTargets(entries, LocalHistoryScope.SERVICES, selected,
            range = NovaAnalysisRange.CUSTOM, today = today, zone = zone,
            from = today, to = today.minusDays(1))
        assertTrue(customInvalid.ids.isEmpty())
    }


    @Test fun exactConversationRetainsOnlyItsOwnAccountAndNeverAdoptsAnUnrelatedQueue() {
        val main = row("main", "MAIN_WHATSAPP")
        val held = main.copy(id = "held", whatsUpHeld = true)
        // Same displayed identity in another account is still a different exact conversation.
        val dual = main.copy(id = "dual", captureAccount = "DUAL_MESSENGER",
            conversation = GuardianConversationKey(GUARDIAN_WHATSAPP, 7L, "person:MAIN_WHATSAPP"))
        val entries = whatsUpConversationEntries(listOf(main, held, dual), false)
        val selected = entries.single { it.messages.any { it.id == main.id } }
        val ids = exactHistoryCaptureIds(entries, selected.stableId)
        assertEquals(setOf("main", "held"), ids)
        val plan = HistoryReviewPlan(linkedMapOf("main" to HistoryCaptureStatus.READY,
            "held" to HistoryCaptureStatus.HELD, "dual" to HistoryCaptureStatus.READY))
        assertEquals(listOf("main"), exactHistoryPlan(plan, ids).pending)
        assertEquals(HistoryCaptureStatus.HELD, exactHistoryPlan(plan, ids).statusById["held"])
        assertTrue(exactHistoryQueueMatches(listOf("main"), ids))
        assertFalse(exactHistoryQueueMatches(listOf("main", "dual"), ids))
        assertFalse(exactHistoryQueueMatches(listOf("dual"), ids))
        assertFalse(exactHistoryQueueMatches(emptyList(), ids))
        assertTrue(exactHistoryCaptureIds(entries, "stale-conversation").isEmpty())
    }

}
