package uk.co.traynor.privategallery.core.permissions

import android.os.Looper
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.evidence.EvidenceCatalog

/**
 * Unwired owner-bound storage adapter. Reuses the actual Primary or Hidden vault
 * authority and short authenticated commit fence; never reads vault records or
 * connection credentials. No caller exists until a verified, stable profile /
 * account / provider resolver and explicit Deny review supply the exact identity.
 */
internal class CapabilityDenialPersistence(private val owner: EvidenceAccess) {
    private val space = when (owner.owner) {
        EvidenceCatalog.Owner.PRIMARY -> LocalCapabilityPolicy.Space.PRIMARY
        EvidenceCatalog.Owner.HIDDEN -> LocalCapabilityPolicy.Space.HIDDEN
    }
    private val store = CapabilityDenialStore(checkNotNull(owner.root.parentFile), space) {
        val lease = owner.leases.acquire()
        object : CapabilityDenialStore.Lease {
            override fun key(): ByteArray = lease.key().copyOf()
            override fun current(): Boolean = lease.current()
            override fun commit(action: CapabilityDenialStore.Commit) {
                lease.commit { action.run() }
            }
            override fun close() = lease.close()
        }
    }

    /** The identityCurrent callback must inspect only nonblocking, trusted captured facts. */
    fun status(
        identity: CapabilityDenialStore.Identity,
        identityCurrent: () -> Boolean,
    ): CapabilityDenialStore.Status {
        check(Looper.myLooper() !== Looper.getMainLooper()) { "Restriction storage must run off Main" }
        return store.status(identity) { owner.current() && identityCurrent() }
    }

    fun recordDeny(
        identity: CapabilityDenialStore.Identity,
        explicitDenyReview: Boolean,
        identityCurrent: () -> Boolean,
    ): CapabilityDenialStore.Status {
        check(Looper.myLooper() !== Looper.getMainLooper()) { "Restriction storage must run off Main" }
        return store.recordDeny(identity, explicitDenyReview) { owner.current() && identityCurrent() }
    }
}
