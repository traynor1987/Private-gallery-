package uk.co.traynor.privategallery.core.brain

import java.util.UUID

private val analysisSourceKey = Regex("[a-f0-9]{64}")

/** Durable admission state, deliberately independent of message deletion and network retry.
 * A receipt with no verified result is an UNKNOWN outcome, not work awaiting another POST.
 * Bounded storage fails closed instead of evicting receipts and reopening spent capacity. */
internal data class AutomaticMessageReceipt(
    val scopeId: String,
    val sourceKeys: Set<String>,
    val requestId: String,
    val reservedMicroUsd: Long,
    val completed: Boolean = false,
) {
    init {
        require(UUID.fromString(scopeId).toString() == scopeId)
        require(UUID.fromString(requestId).toString() == requestId)
        require(reservedMicroUsd in 1L..100_000_000L && sourceKeys.size in 1..2 &&
            sourceKeys.all { it.matches(analysisSourceKey) })
    }
    override fun toString() = "AutomaticMessageReceipt(redacted)"
}

internal data class AutomaticMessageAnalysisLedger(
    val scope: AutomaticMessageAnalysisScope? = null,
    val receipts: List<AutomaticMessageReceipt> = emptyList(),
) {
    init {
        require(receipts.size <= MAX_RECEIPTS)
        val requests = HashSet<String>(receipts.size)
        val keys = HashSet<String>(receipts.size * 2)
        require(receipts.all { receipt -> requests.add(receipt.requestId) && receipt.sourceKeys.all(keys::add) })
    }

    /** New consent does not erase earlier reservations. An expired or revoked scope is
     * replaced only by distinct explicit consent, never by reusing its spent scope ID. */
    fun grant(newScope: AutomaticMessageAnalysisScope, now: Long): AutomaticMessageAnalysisLedger? {
        if (now <= 0 || newScope.expiresAtMillis <= now || newScope.id == scope?.id ||
            receipts.any { it.scopeId == newScope.id } || receipts.size >= MAX_RECEIPTS) return null
        return copy(scope = newScope)
    }

    fun revoke() = copy(scope = null)

    fun claim(
        expected: AutomaticMessageAnalysisScope, choice: AssistantProviderChoice,
        conversationId: String, sourceKeys: Set<String>, requestId: String,
        amount: Long, now: Long,
    ): AutomaticMessageAnalysisLedger? {
        if (scope != expected || !expected.allows(choice, conversationId, now) ||
            amount <= 0 || receipts.size >= MAX_RECEIPTS ||
            receipts.any { it.requestId == requestId || it.sourceKeys.any(sourceKeys::contains) }) return null
        val previous = receipts.filter { it.scopeId == expected.id }
        if (previous.size >= expected.maxRequests) return null
        val spent = previous.sumOf { it.reservedMicroUsd }
        if (spent > expected.maxReservationMicroUsd || amount > expected.maxReservationMicroUsd - spent) return null
        val receipt = runCatching {
            AutomaticMessageReceipt(expected.id, sourceKeys.toSet(), requestId, amount)
        }.getOrNull() ?: return null
        return copy(receipts = receipts + receipt)
    }

    fun complete(expected: AutomaticMessageAnalysisScope, requestId: String): AutomaticMessageAnalysisLedger? {
        if (scope != expected || receipts.none { it.scopeId == expected.id && it.requestId == requestId && !it.completed })
            return null
        return copy(receipts = receipts.map { if (it.requestId == requestId) it.copy(completed = true) else it })
    }

    override fun toString() = "AutomaticMessageAnalysisLedger(redacted)"

    // Bound independent of other metadata archives; never evict a completed or uncertain source key.
    // Encrypted archive also retains its independent hard byte cap. A future paged exact index
    // can extend capacity without forgetting prior reservations or replay identities.
    companion object { const val MAX_RECEIPTS = 8191 }
}
