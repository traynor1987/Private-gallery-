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
