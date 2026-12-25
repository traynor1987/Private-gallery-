package uk.co.traynor.privategallery.core.brain

import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class AutomaticMessageAnalysisLedgerTest {
    private val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "selected", "connected")
    private val scope = AutomaticMessageAnalysisScope(UUID.randomUUID().toString(), choice.provider,
        "selected", "connected", 1000L, setOf("conversation"), 2, 250L)
    private val key = "a".repeat(64)
    private val repost = "b".repeat(64)
    private val other = "c".repeat(64)
    private val request = UUID.randomUUID().toString()

    @Test fun unknownReceiptRetainsSpendAndBlocksBothExactAndRepostedSource() {
        val approved = requireNotNull(AutomaticMessageAnalysisLedger().grant(scope, 10L))
        val claimed = requireNotNull(approved.claim(scope, choice, "conversation", setOf(key, repost), request, 150L, 20L))
        assertFalse(claimed.receipts.single().completed)
        assertNull(claimed.claim(scope, choice, "conversation", setOf(key), UUID.randomUUID().toString(), 50L, 20L))
        assertNull(claimed.claim(scope, choice, "conversation", setOf(repost), UUID.randomUUID().toString(), 50L, 20L))
        assertNull(claimed.claim(scope, choice, "conversation", setOf(other), request, 50L, 20L))
        assertNull(claimed.claim(scope, choice, "conversation", setOf(other), UUID.randomUUID().toString(), 101L, 20L))
        val charged = requireNotNull(claimed.claim(scope, choice, "conversation", setOf(other),
            UUID.randomUUID().toString(), 100L, 20L))
        assertEquals(250L, charged.receipts.sumOf { it.reservedMicroUsd })
    }

    @Test fun consentRevisionExpiryAndRevocationBlockReservationWithoutErasingOlderReceipts() {
        val approved = requireNotNull(AutomaticMessageAnalysisLedger().grant(scope, 10L))
        fun tryClaim(ledger: AutomaticMessageAnalysisLedger, selected: AssistantProviderChoice = choice,
            conversation: String = "conversation", now: Long = 20L) =
            ledger.claim(scope, selected, conversation, setOf(key), request, 100L, now)
        assertNull(tryClaim(approved, selected = choice.copy(connectionRevision = "different")))
        assertNull(tryClaim(approved, selected = choice.copy(selectionRevision = "different")))
        assertNull(tryClaim(approved, conversation = "other"))
        assertNull(tryClaim(approved, now = 1000L))
        val claimed = requireNotNull(tryClaim(approved))
        val revoked = claimed.revoke()
        assertNull(revoked.scope)
        assertEquals(claimed.receipts, revoked.receipts)
        assertNull(tryClaim(revoked))
        assertNull(revoked.grant(scope, 20L))
        val newer = scope.copy(id = UUID.randomUUID().toString())
        val renewed = requireNotNull(revoked.grant(newer, 20L))
        assertNull(renewed.claim(newer, choice, "conversation", setOf(key),
            UUID.randomUUID().toString(), 100L, 20L))
    }

    private fun historicReceipt(i: Int) = AutomaticMessageReceipt(
        UUID(3L, 1L).toString(), setOf(i.toString(16).padStart(64, '0')),
        UUID(4L, i.toLong()).toString(), 100L, completed = i % 2 == 0)

    @Test fun enlargedReceiptArchivePreservesAllPriorUnknownAndCompletedKeys() {
        val historic = (1..256).map(::historicReceipt)
        val approved = requireNotNull(AutomaticMessageAnalysisLedger(receipts = historic).grant(scope, 10L))
        assertEquals(historic, approved.receipts)
        // Old completed and uncertain receipts both block re-use under a fresh scope.
        for (old in historic.take(2)) {
            assertNull(approved.claim(scope, choice, "conversation", old.sourceKeys,
                request, 100L, 20L))
        }
        val next = requireNotNull(approved.claim(scope, choice, "conversation", setOf(key),
            request, 100L, 20L))
        assertEquals(historic, next.receipts.dropLast(1))
        assertEquals(next.receipts, next.revoke().receipts)
        // Prior scopes don't consume this grant's budget; its own reservations do.
        assertNull(next.claim(scope, choice, "conversation", setOf(other),
            UUID.randomUUID().toString(), 151L, 20L))
    }

    @Test fun persistentScopeSurvivesOldLifetimeCountAndLegacyGrantLimits() {
        val historic = (1..8200).map(::historicReceipt)
        val permanent = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(),
            choice.provider, "selected", "connected", setOf("conversation"))
        var ledger = requireNotNull(AutomaticMessageAnalysisLedger(receipts = historic).grant(permanent, 10L))
        for (i in 1..60) {
            val unique = (10_000 + i).toString(16).padStart(64, '0')
            ledger = requireNotNull(ledger.claim(permanent, choice, "conversation", setOf(unique),
                UUID.randomUUID().toString(), 102_000L, 100_000_000L))
        }
        assertEquals(8260, ledger.receipts.size)
        assertEquals(historic, ledger.receipts.take(8200))
        assertNull(ledger.claim(permanent, choice, "conversation", historic.first().sourceKeys,
            UUID.randomUUID().toString(), 102_000L, 100_000_000L))
        assertNull(ledger.revoke().claim(permanent, choice, "conversation", setOf(other), request, 100L, 100_000_000L))
    }

}
