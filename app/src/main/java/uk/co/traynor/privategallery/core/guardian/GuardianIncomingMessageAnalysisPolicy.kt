package uk.co.traynor.privategallery.core.guardian

/** Pure future-only admission; the grant timestamp is persisted with the scope.
 * A notification replay with an older message timestamp is never a new automatic send.
 * Equality cannot prove the message arrived after consent, so fail closed. */
internal fun incomingMessageWithinGrant(grantedWall: Long, arrivedWall: Long, messageWall: Long): Boolean =
    grantedWall > 0 && arrivedWall > grantedWall && messageWall > grantedWall

/** A queue entry is an ephemeral opportunity, not a durable retry.
 * Reject an elapsed clock reversal rather than accidentally extending a pending task. */
internal fun incomingMessageTaskFresh(offeredAt: Long, now: Long, maxAge: Long): Boolean =
    offeredAt >= 0 && now >= offeredAt && maxAge > 0 && now - offeredAt <= maxAge


/** Durable work contains only a bounded archive identity, never message text or credentials.
 * The current encrypted scope owns the list. No grant can inherit another grant's work. */
internal data class DeferredIncomingMessage(val conversationId: String, val captureId: String, val retentionDays: Int) {
    init {
        require(conversationId.isNotBlank() && conversationId.length <= 256)
        require(captureId.matches(Regex("[a-f0-9]{64}")))
        require(retentionDays in GuardianRetention89.choices)
    }
    override fun toString() = "DeferredIncomingMessage(redacted)"
}

internal const val MAX_DEFERRED_INCOMING_MESSAGES = 64

/** Never evict older pending work or accept duplicate capture identifiers. */
internal fun extendDeferredIncomingMessages(
    previous: List<DeferredIncomingMessage>, added: List<DeferredIncomingMessage>, capacity: Int,
): List<DeferredIncomingMessage> {
    require(capacity in 0..MAX_DEFERRED_INCOMING_MESSAGES)
    require(previous.size <= MAX_DEFERRED_INCOMING_MESSAGES)
    require(previous.map { it.captureId }.distinct().size == previous.size)
    val known = previous.mapTo(hashSetOf()) { it.captureId }
    return previous + added.filter { known.add(it.captureId) }.take((capacity - previous.size).coerceAtLeast(0))
}
