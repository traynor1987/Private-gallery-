package uk.co.traynor.privategallery.core.permissions

import java.util.concurrent.atomic.AtomicBoolean
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.evidence.EvidenceCatalog

/** A single owner-screen review of the fixed built-in Tasks integration. No grant or data read. */
internal class TaskAssistantDenialReview(
    private val owner: EvidenceAccess,
    private val workspaceCurrent: () -> Boolean,
) : AutoCloseable {
    private val active = AtomicBoolean(true)
    private val identity = BuiltInTaskReadDenial.identity(when (owner.owner) {
        EvidenceCatalog.Owner.PRIMARY -> LocalCapabilityPolicy.Space.PRIMARY
        EvidenceCatalog.Owner.HIDDEN -> LocalCapabilityPolicy.Space.HIDDEN
    })

    private fun current(): Boolean = active.get() && workspaceCurrent() && owner.current()

    // Persistence is constructed and used only on the caller's I/O dispatcher.
    fun status(): CapabilityDenialStore.Status {
        if (!current()) return CapabilityDenialStore.Status.UNAVAILABLE_DENY
        return runCatching {
            CapabilityDenialPersistence(owner).status(identity, ::current)
        }.getOrDefault(CapabilityDenialStore.Status.UNAVAILABLE_DENY)
    }

    /** Called only from the explicit Record Deny confirmation. */
    fun recordExplicitDeny(): CapabilityDenialStore.Status {
        check(current())
        return CapabilityDenialPersistence(owner).recordDeny(identity, true, ::current)
    }

    fun publishIfCurrent(action: () -> Unit) {
        owner.publishIfCurrent { if (current()) action() }
    }

    override fun close() {
        // Dialog disposal and the final atomic promotion share the originating authentication gate.
        owner.withRetirementBoundary { active.set(false) }
    }
}
