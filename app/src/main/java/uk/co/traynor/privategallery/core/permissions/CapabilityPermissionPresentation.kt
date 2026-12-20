package uk.co.traynor.privategallery.core.permissions

import android.os.SystemClock
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.evidence.EvidenceCatalog

/**
 * Isolated preparation only. Binds one review-only presentation to the existing
 * authenticated Primary or Hidden EvidenceAccess lease, without reading its key,
 * sources or store. The host must close on navigation/account/provider changes.
 *
 * Scope resolver is intentionally not implemented: a future trusted host must supply
 * a fresh, memory-only identity/status snapshot, not a UI field or display label.
 * It must not perform IO, cleanup or acquire other locks at this short UI fence.
 */
internal class CapabilityPermissionPresentation(
    private val owner: EvidenceAccess,
    currentScope: () -> CapabilityPermissionReview.Snapshot?,
) : AutoCloseable {
    private val review = CapabilityPermissionReview(
        when (owner.owner) {
            EvidenceCatalog.Owner.PRIMARY -> LocalCapabilityPolicy.Space.PRIMARY
            EvidenceCatalog.Owner.HIDDEN -> LocalCapabilityPolicy.Space.HIDDEN
        },
        { owner.current() },
        { currentScope() },
        SystemClock.elapsedRealtime(),
    )

    fun open(
        requestedScope: LocalCapabilityPolicy.Scope,
        choice: LocalCapabilityPolicy.Choice,
        durationMillis: Long,
    ): CapabilityPermissionReview.Review? {
        var opened: CapabilityPermissionReview.Review? = null
        if (!owner.publishIfCurrent {
            opened = review.open(requestedScope, choice, durationMillis, SystemClock.elapsedRealtime())
        }) review.close()
        return opened
    }

    /** A UI click can only validate one reviewed challenge, never create a rule. */
    fun confirm(
        challenge: CapabilityPermissionReview.Review,
        explicitClick: Boolean,
    ): CapabilityPermissionReview.Result {
        var result = CapabilityPermissionReview.Result.REFUSED
        if (!owner.publishIfCurrent {
            result = review.confirm(challenge, explicitClick, SystemClock.elapsedRealtime())
        }) review.close()
        return result
    }

    fun cancel() = review.cancel()
    override fun close() = review.close()
}
