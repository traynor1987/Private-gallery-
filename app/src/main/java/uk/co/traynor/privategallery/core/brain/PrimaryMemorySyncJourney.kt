package uk.co.traynor.privategallery.core.brain

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import uk.co.traynor.privategallery.core.home2.SpaceContext

/**
 * Authenticated, explicit single-memory sync journey. The production admission
 * remains closed; integration fixtures exercise this path without owner data.
 * No background work, automatic AI context, unrestricted restore or paid AI.
 */
internal class PrimaryMemorySyncJourney private constructor(
    private val space: SpaceContext,
    private val connection: () -> Connection?,
    private val transport: PrimaryMemorySyncTransport,
    private val keys: Keys,
) {
    internal data class Connection(val configuration: NovaBrainConfiguration, val choice: AssistantProviderChoice?) {
        override fun toString() = "MemoryConnection[redacted]"
    }
    internal interface Keys {
        fun create(stream: UUID): SecretKey?
        fun read(stream: UUID): SecretKey?
        fun retire(stream: UUID): Boolean
    }

    enum class Phase { NONE_OR_UNAVAILABLE, PENDING, ACKNOWLEDGED, REVOKED }
    private fun current(allowed: () -> Boolean) = space.spaceId == "primary" && space.current() && allowed()
    private fun outbox(allowed: () -> Boolean) = AndroidPrimaryMemoryOutboxWitness(space) { current(allowed) }.outbox()
    private fun authority(context: PrimaryMemoryDurableOutbox.ReviewContext) =
        PrimaryMemoryPolicy.Authority(context.owner(), PrimaryMemoryPolicy.Space.PRIMARY,
            context.cursor().generation(), UUID.randomUUID(), context.consent(), true)

    fun phase(allowed: () -> Boolean): Phase = runCatching {
        if (!current(allowed)) return@runCatching Phase.NONE_OR_UNAVAILABLE
        when (outbox(allowed).reviewContext(true)?.phase()) {
            PrimaryMemoryDurableOutbox.Phase.PENDING -> Phase.PENDING
            PrimaryMemoryDurableOutbox.Phase.ACKNOWLEDGED -> Phase.ACKNOWLEDGED
            PrimaryMemoryDurableOutbox.Phase.REVOKED -> Phase.REVOKED
            else -> Phase.NONE_OR_UNAVAILABLE
        }
    }.getOrDefault(Phase.NONE_OR_UNAVAILABLE)

    private fun matchesRoute(context: PrimaryMemoryDurableOutbox.ReviewContext, connection: Connection) =
        PrimaryMemoryRouteBinding.matches(context.cursor().stream(), connection.configuration.origin,
            connection.configuration.token, context.routeBinding())

    /** Owner-entered individual approved preference/task/summary. Never reads messages, notes or other stores.
     * A locally saved exact route is required; it does not need to be online.
     */
    fun queueFirst(kind: PrimaryMemoryPolicy.Kind, exactText: String, explicitlyReviewed: Boolean,
        allowed: () -> Boolean): Boolean = runCatching {
        if (!explicitlyReviewed || !current(allowed)) return@runCatching false
        val initial = connection() ?: return@runCatching false
        fun live() = current(allowed) && connection() == initial
        val out = outbox(::live)
        if (!live() || out.reviewContext(true) != null) return@runCatching false
        val stream = UUID.randomUUID()
        val route = PrimaryMemoryRouteBinding.digest(stream, initial.configuration.origin, initial.configuration.token)
            ?: return@runCatching false
        val auth = PrimaryMemoryPolicy.Authority(UUID.randomUUID(), PrimaryMemoryPolicy.Space.PRIMARY, 1L,
            UUID.randomUUID(), UUID.randomUUID(), true)
        // Stable snapshot record identifier is the random stream ID, not a contact/message identity.
        val entry = PrimaryMemoryPolicy.Entry(auth.owner(), auth.space(), 1L, stream, 1L, kind,
            PrimaryMemoryPolicy.Operation.UPSERT, exactText)
        val result = PrimaryMemoryPolicy.apply(PrimaryMemoryPolicy.empty(auth.owner()), auth, entry,
            PrimaryMemoryPolicy.Review(auth, entry, true))
        if (result.status() != PrimaryMemoryPolicy.Status.APPLIED || !live()) return@runCatching false
        val key = keys.create(stream) ?: return@runCatching false
        val cursor = PrimaryMemorySyncPolicy.Cursor(stream, 1L, 0L)
        val reviewed = PrimaryMemorySyncPolicy.Session(auth, cursor)
        try {
            if (!live() || !reviewed.stage(auth, result.state(), 1L,
                    PrimaryMemorySyncPolicy.Review(auth, result.state(), 1L, cursor, true), key))
                return@runCatching false
            live() && out.stage(auth, reviewed, 1L, true, route)
        } finally { reviewed.retire() }
    }.getOrDefault(false)

    /** Exact authenticated owner consent is re-minted from current independently witnessed local metadata. */
    fun send(explicitlyReviewed: Boolean, allowed: () -> Boolean): Boolean = runCatching {
        if (!explicitlyReviewed || !current(allowed)) return@runCatching false
        val initial = connection() ?: return@runCatching false
        fun live() = current(allowed) && connection() == initial
        val out = outbox(::live)
        val context = out.reviewContext(true)?.takeIf { it.phase() == PrimaryMemoryDurableOutbox.Phase.PENDING }
            ?: return@runCatching false
        if (!matchesRoute(context, initial) || !live()) return@runCatching false
        val auth = authority(context)
        val pending = out.pending(auth, context.localRevision(), true) ?: return@runCatching false
        val receipt = transport.upload(initial.configuration, pending, ::live) ?: return@runCatching false
        live() && out.acknowledge(auth, context.localRevision(), receipt, true)
    }.getOrDefault(false)

    /** Same-device explicit review, not automatic restore. No other records or remote unacknowledged writes admitted. */
    fun reviewText(explicitlyReviewed: Boolean, allowed: () -> Boolean): String? = runCatching {
        if (!explicitlyReviewed || !current(allowed)) return@runCatching null
        val out = outbox(allowed)
        val context = out.reviewContext(true) ?: return@runCatching null
        val auth = authority(context)
        val key = keys.read(context.cursor().stream()) ?: return@runCatching null
        var expectedConnection: Connection? = null
        val (sealed, receipt) = when (context.phase()) {
            PrimaryMemoryDurableOutbox.Phase.PENDING -> {
                val pending = out.pending(auth, context.localRevision(), true) ?: return@runCatching null
                pending to PrimaryMemorySyncPolicy.Receipt(pending.cursor(), pending.digest(), "active")
            }
            PrimaryMemoryDurableOutbox.Phase.ACKNOWLEDGED -> {
                val initial = connection() ?: return@runCatching null
                if (!matchesRoute(context, initial)) return@runCatching null
                expectedConnection = initial
                fun live() = current(allowed) && connection() == initial
                val remote = transport.read(initial.configuration, context, ::live) ?: return@runCatching null
                if (!live()) return@runCatching null
                remote
            }
            else -> return@runCatching null
        }
        val state = PrimaryMemorySyncPolicy.decodeSynthetic(sealed, receipt, auth, true, key) ?: return@runCatching null
        // Do not reveal a fetched/old envelope after concurrent revoke/replacement.
        if (!current(allowed) || out.reviewContext(true) != context ||
            (expectedConnection != null && connection() != expectedConnection)) return@runCatching null
        PrimaryMemoryPolicy.visibleEntry(state, auth, context.cursor().stream())?.value()
    }.getOrNull()

    /** Terminal local retirement is independent of online state; note remote deletion must still be reviewed. */
    fun revokeLocal(explicitlyReviewed: Boolean, allowed: () -> Boolean): Boolean = runCatching {
        if (!explicitlyReviewed || !current(allowed)) return@runCatching false
        val out = outbox(allowed)
        val context = out.reviewContext(true) ?: return@runCatching false
        val auth = authority(context)
        if (!out.revoke(auth, true)) return@runCatching false
        // If deletion fails the terminal witness still prevents reading or resending.
        // The UI reports incomplete local key retirement rather than claiming erasure.
        keys.retire(context.cursor().stream())
    }.getOrDefault(false)

    fun revokeRemote(explicitlyReviewed: Boolean, allowed: () -> Boolean): Boolean = runCatching {
        if (!explicitlyReviewed || !current(allowed)) return@runCatching false
        val initial = connection() ?: return@runCatching false
        fun live() = current(allowed) && connection() == initial
        val out = outbox(::live)
        val context = out.reviewContext(true)?.takeIf { it.phase() == PrimaryMemoryDurableOutbox.Phase.REVOKED }
            ?: return@runCatching false
        if (!matchesRoute(context, initial) || !live()) return@runCatching false
        val stream = out.revocationCandidate(authority(context), true) ?: return@runCatching false
        live() && transport.revoke(initial.configuration, stream, ::live) && live()
    }.getOrDefault(false)

    companion object {
        // Independent Android restart/rollback and live VPS acceptance remain unqualified.
        // Production admission requires a reviewed explicit source change; no owner-facing toggle bypass.
        private const val PRODUCTION_ADMITTED = false
        fun production(space: SpaceContext): PrimaryMemorySyncJourney? {
            if (!PRODUCTION_ADMITTED || space.spaceId != "primary" || !space.current()) return null
            val base = space.baseContext.applicationContext
            val selection = AssistantProviderSelection(base)
            val connectionStore = NovaBrainConnectionStore(base, AssistantProvider.NOVA_BRAIN)
            return PrimaryMemorySyncJourney(space, {
                val chosen = selection.choice()
                if (chosen.provider != AssistantProvider.NOVA_BRAIN || !chosen.manualAccess.allowsReview()) null
                else connectionStore.read()?.let { Connection(it, chosen) }
            }, PrimaryMemorySyncTransport(), AndroidMemoryJourneyKeys(space))
        }

        /** Disposable exact fixture only. Production composition uses the independent closed admission above. */
        internal fun syntheticFixture(space: SpaceContext, connection: () -> Connection?,
            transport: PrimaryMemorySyncTransport, keys: Keys): PrimaryMemorySyncJourney {
            require(space.current() && space.spaceId == "primary")
            return PrimaryMemorySyncJourney(space, connection, transport, keys)
        }
    }
}

/** Same-device non-exportable stream key; no cross-device recovery or hardware claim. */
private class AndroidMemoryJourneyKeys(private val space: SpaceContext) : PrimaryMemorySyncJourney.Keys {
    private val prefix = "nova_c02_stream_v1_" + MessageDigest.getInstance("SHA-256")
        .digest(space.storageScope().encodeToByteArray()).joinToString("") { "%02x".format(it) } + "_"
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun alias(stream: UUID) = prefix + stream
    override fun create(stream: UUID): SecretKey? = runCatching {
        var result: SecretKey? = null
        space.commitAuthorizedWrite {
            // No silent orphan cleanup or key reuse.
            check(store().aliases().toList().none { it.startsWith(prefix) })
            result = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(alias(stream), KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).build())
            }.generateKey()
        }
        result.takeIf { space.current() }
    }.getOrNull()
    override fun read(stream: UUID): SecretKey? = runCatching {
        if (!space.current()) null else (store().getKey(alias(stream), null) as? SecretKey).takeIf { space.current() }
    }.getOrNull()
    override fun retire(stream: UUID): Boolean = runCatching {
        space.commitAuthorizedWrite { store().deleteEntry(alias(stream)) }
        !store().containsAlias(alias(stream)) && space.current()
    }.getOrDefault(false)
}
