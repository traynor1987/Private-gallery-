package uk.co.traynor.privategallery.core.brain

import android.content.Context
import java.util.Base64
import java.util.UUID
import uk.co.traynor.privategallery.core.home2.SpaceContext

/**
 * Unwired, synthetic-only local memory storage foundation. The originating Primary
 * SpaceContext owns the encryption key, file, AAD and durable commit/retirement checks.
 * Authority claims still require a real authenticated dispatcher before production use.
 */
internal class PrimaryMemoryLocalStore(private val space: SpaceContext) {
    init { require(space.spaceId == "primary" && space.current()) }
    private val scope = space.storageScope()
    private val prefs = space.getSharedPreferences(NAMESPACE, Context.MODE_PRIVATE)

    internal data class Snapshot(val revision: Long, val state: PrimaryMemoryPolicy.State)
    internal data class Outcome(val status: PrimaryMemoryPolicy.Status, val revision: Long)

    /** No implicit creation, restore or opt-in. Explicit synthetic fixture authorization only. */
    fun initialize(current: PrimaryMemoryPolicy.Authority, confirmed: Boolean): Snapshot? = guarded {
        val existing = prefs.all
        // Inspect already-occupied authenticated storage before returning denial, including revoked data.
        if (existing.isNotEmpty()) {
            observeStored(existing)
            return@guarded null
        }
        if (!confirmed || !ANCHOR.canInitialize(scope) || current.generation() != 1L || !current.optedIn()) return@guarded null
        val state = PrimaryMemoryPolicy.empty(current.owner())
        if (PrimaryMemoryPolicy.retainedCount(state, current) != 0) return@guarded null
        if (!persist(state, current.consentRevision(), 1L, true)) null else Snapshot(1L, state)
    }

    fun read(current: PrimaryMemoryPolicy.Authority): Snapshot? = guarded { load(current) }

    fun apply(
        current: PrimaryMemoryPolicy.Authority,
        expectedRevision: Long,
        request: PrimaryMemoryPolicy.Entry,
        review: PrimaryMemoryPolicy.Review,
    ): Outcome? = guarded {
        val previous = load(current) ?: return@guarded null
        if (previous.revision != expectedRevision) return@guarded null
        commitResult(previous, current, PrimaryMemoryPolicy.apply(previous.state, current, request, review))
    }

    fun reset(current: PrimaryMemoryPolicy.Authority, expectedRevision: Long,
        review: PrimaryMemoryPolicy.ResetReview): Outcome? = guarded {
        val previous = load(current) ?: return@guarded null
        if (previous.revision != expectedRevision) return@guarded null
        commitResult(previous, current, PrimaryMemoryPolicy.reset(previous.state, current, review))
    }

    /** Retire consent locally and retain encrypted data; no implicit re-enable or remote delete. */
    fun revoke(current: PrimaryMemoryPolicy.Authority, expectedRevision: Long, confirmed: Boolean): Boolean =
        guarded {
            val previous = load(current) ?: return@guarded null
            if (!confirmed || previous.revision != expectedRevision || previous.revision == Long.MAX_VALUE) return@guarded null
            persist(previous.state, current.consentRevision(), previous.revision + 1L, false).takeIf { it }
        } == true

    private fun commitResult(previous: Snapshot, current: PrimaryMemoryPolicy.Authority,
        result: PrimaryMemoryPolicy.Result): Outcome? {
        if (result.status() != PrimaryMemoryPolicy.Status.APPLIED) return Outcome(result.status(), previous.revision)
        if (previous.revision == Long.MAX_VALUE) return null
        val next = previous.revision + 1L
        return if (persist(result.state(), current.consentRevision(), next, true)) Outcome(result.status(), next) else null
    }

    private fun load(current: PrimaryMemoryPolicy.Authority): Snapshot? {
        // Observe authenticated storage even when the supplied authority is disabled, stale or wrong.
        // No record, status or inventory is revealed to that caller.
        return observeStored(prefs.all, current)
    }

    private fun observeStored(values: Map<String, *>, current: PrimaryMemoryPolicy.Authority? = null): Snapshot? {
        if (values.isEmpty()) return null
        try {
            if (values.keys != KEYS) return null
            val enabled = values[ENABLED] as? Boolean ?: return null
            val revision = values[REVISION] as? Long ?: return null
            if (revision <= 0L) return null
            val consentText = values[CONSENT] as? String ?: return null
            val consent = UUID.fromString(consentText)
            if (consent.toString() != consentText) return null
            val raw = values[PAYLOAD] as? String ?: return null
            if (raw.length > MAX_BASE64_CHARS) return null
            val bytes = Base64.getDecoder().decode(raw)
            try {
                if (Base64.getEncoder().encodeToString(bytes) != raw) return null
                if (!ANCHOR.observe(scope, revision, consent, enabled, bytes)) return null
                // Never materialize memory records for a denied/readiness-only observation.
                if (current == null || !enabled || !current.optedIn()
                    || current.space() != PrimaryMemoryPolicy.Space.PRIMARY || consent != current.consentRevision()) return null
                val state = PrimaryMemoryPolicy.decodeStorage(bytes)
                if (PrimaryMemoryPolicy.retainedCount(state, current) < 0) return null
                return Snapshot(revision, state)
            } finally { bytes.fill(0) }
        } finally {
            // An occupied malformed first observation must not become eligible for initialization
            // just because the invalid file disappears. Preserve a prior valid watermark.
            ANCHOR.markPresent(scope)
        }
    }

    private fun persist(state: PrimaryMemoryPolicy.State, consent: UUID, revision: Long, enabled: Boolean): Boolean {
        if (!space.current() || revision <= 0L) return false
        val bytes = PrimaryMemoryPolicy.encodeStorage(state)
        try {
            // Reserve first: even an ambiguous commit/retirement cannot make old consent readable again.
            if (!ANCHOR.reserve(scope, revision - 1L, revision, consent, enabled, bytes)) return false
            return prefs.edit().putLong(REVISION, revision).putString(CONSENT, consent.toString())
                .putBoolean(ENABLED, enabled).putString(PAYLOAD, Base64.getEncoder().encodeToString(bytes))
                .commit() && space.current()
        } finally { bytes.fill(0) }
    }

    // All callers of this private namespace share the lock across re-opened contexts.
    // SpaceContext itself serializes encryption/lease publication. Do not acquire its
    // outer commit lock around a preferences commit (would invert the lock ordering).
    private fun <T : Any> guarded(action: () -> T?): T? = synchronized(LOCK) {
        if (!space.current()) return@synchronized null
        try { action().takeIf { space.current() } }
        catch (_: Exception) { null }
    }

    companion object {
        internal const val NAMESPACE = "nova-primary-memory-local-v1"
        private const val REVISION = "revision"
        private const val CONSENT = "consent"
        private const val ENABLED = "enabled"
        private const val PAYLOAD = "snapshot"
        private val KEYS = setOf(REVISION, CONSENT, ENABLED, PAYLOAD)
        private val MAX_BASE64_CHARS = ((PrimaryMemoryPolicy.MAX_SNAPSHOT_BYTES + 2) / 3) * 4
        // Never evict a live watermark. A normal app process uses one Primary scope.
        private val ANCHOR = PrimaryMemoryRuntimeAnchor(32)
        private val LOCK = Any()
    }
}
