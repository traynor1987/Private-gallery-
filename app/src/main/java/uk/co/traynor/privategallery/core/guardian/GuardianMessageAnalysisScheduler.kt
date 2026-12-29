package uk.co.traynor.privategallery.core.guardian

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import android.os.UserManager
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.AssistantProviderSelection
import uk.co.traynor.privategallery.core.brain.NovaBrainConfiguration
import uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed
import uk.co.traynor.privategallery.intelligence.OwnerPreviewStore
import uk.co.traynor.privategallery.novaos2.LauncherEnvironment

/** Exact future-only deferred admission. The encrypted ledger owns pending opportunities;
 * unlocking does not widen consent. A durable receipt prevents duplicate paid requests. */
internal object GuardianMessageAnalysisScheduler {
    private val worker = Executors.newSingleThreadExecutor()
    private val draining = AtomicBoolean(false)
    private val requested = AtomicBoolean(false)

    /** Local metadata admission only. Never reads the gateway credential or calls transport.
     * Screen/device lock does not prevent already-authorized local capture. */
    fun mayDefer(context: Context): Boolean = runCatching {
        !BuildConfig.NOVAOS_TEST_EDITION && GuardianCapture.isEnabled(context) &&
            GuardianNotificationListener.hasConnectedAccess(context) &&
            context.getSystemService(UserManager::class.java)?.isUserUnlocked == true &&
            !SanctuaryLauncherPolicy.launcherProtectionActive(context) &&
            LauncherEnvironment.current(context) == LauncherEnvironment.NORMAL &&
            SanctuaryStore.get(context).current.value == null
    }.getOrDefault(false)

    /** The original remote transmission protections remain mandatory. */
    fun allowed(context: Context): Boolean = runCatching {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        mayDefer(context) && keyguard != null && !keyguard.isDeviceLocked && !keyguard.isKeyguardLocked &&
            context.getSystemService(PowerManager::class.java)?.isInteractive == true &&
            intelligencePrivateAllowed(context)
    }.getOrDefault(false)

    private fun deferredChoice(context: Context): AssistantProviderChoice? = runCatching {
        if (!mayDefer(context)) return null
        AssistantProviderSelection(context).choice().takeIf { choice ->
            choice.provider != AssistantProvider.LOCAL_ONLY && choice.manualAccess.allowsReview() &&
                !(choice.provider == AssistantProvider.NOVA_BRAIN && OwnerPreviewStore(context).isEnabled()) &&
                !choice.selectionRevision.isNullOrBlank() && !choice.connectionRevision.isNullOrBlank()
        }
    }.getOrNull()

    /** Never read the gateway credential while locked. */
    fun currentConnection(context: Context): Pair<NovaBrainConfiguration, AssistantProviderChoice>? =
        runCatching {
            if (!allowed(context)) return null
            val choice = deferredChoice(context) ?: return null
            val config = NovaBrainConnectionStore(context, choice.provider).read() ?: return null
            (config to choice).takeIf { allowed(context) && deferredChoice(context) == choice }
        }.getOrNull()

    /** Only newly written exact IDs; no scan of unapproved history or legacy queue. */
    fun offer(context: Context, store: GuardianCaptureStore, addedIds: Set<String>,
        stillCurrent: () -> Boolean) {
        if (addedIds.isEmpty() || !stillCurrent() || !mayDefer(context)) return
        val app = context.applicationContext
        val scope = runCatching { store.readMessageAnalysisScope() }.getOrNull() ?: return
        val choice = deferredChoice(app) ?: return
        fun authorized() = stillCurrent() && mayDefer(app) && deferredChoice(app) == choice
        val days = GuardianCapture.retention(app)
        for (ids in addedIds.chunked(32)) {
            if (!authorized()) break
            runCatching {
                store.deferIncomingMessageAnalysis(scope, choice, ids.toSet(), days, guardianInboxClock(app), ::authorized)
            }
        }
        resume(app)
    }

    /** One coalesced event-driven worker; no periodic scan or unbounded executor queue.
     * Encrypted pending work survives process death until a future unlock/reconnect. */
    fun resume(context: Context) {
        val app = context.applicationContext
        requested.set(true)
        if (!draining.compareAndSet(false, true)) return
        worker.execute {
            try {
                do {
                    requested.set(false)
                    runCatching { drain(app) }
                } while (requested.get())
            } finally {
                draining.set(false)
                if (requested.get()) resume(app)
            }
        }
    }

    private fun drain(app: Context) {
        if (!allowed(app)) return
        val store = GuardianCaptureStore(app)
        val scope = store.readMessageAnalysisScope() ?: return
        val connection = currentConnection(app) ?: return
        val choice = connection.second
        val days = GuardianCapture.retention(app)
        val generation = GuardianCapture.messageAnalysisCaptureGeneration()
        // The dispatcher/store independently verify the exact ledger scope on every body/claim/commit.
        fun authorized(): Boolean = allowed(app) && GuardianCapture.retention(app) == days &&
            GuardianCapture.messageAnalysisCaptureGeneration() == generation && currentConnection(app) == connection
        var consecutiveUnconfirmed = 0
        repeat(MAX_DEFERRED_INCOMING_MESSAGES) {
            if (!authorized()) return
            val candidate = store.takeDeferredIncomingMessageAnalysis(scope, choice, days,
                guardianInboxClock(app), ::authorized) ?: return
            if (!authorized()) return
            val result = GuardianMessageAnalysisDispatcher(store).dispatchDetailed(scope, candidate.conversationId,
                candidate.captureId, days, { guardianInboxClock(app) }, ::authorized,
                { currentConnection(app) })
            val outcome = result.outcome
            when (outcome) {
                ScopedMessageDispatchOutcome.SAVED, ScopedMessageDispatchOutcome.UNCONFIRMED -> {
                    if (!store.retireDeferredIncomingMessageAnalysis(scope, choice, candidate, ::authorized)) return
                    // Only an exact successful incoming dispatch may offer verified evidence.
                    // The adaptive lane reads settled metadata and cannot enqueue additional work.
                    if (outcome == ScopedMessageDispatchOutcome.SAVED)
                        runCatching { store.considerAiVerifiedSanctuary(scope, choice, candidate, days, ::authorized) }
                    consecutiveUnconfirmed = if (outcome == ScopedMessageDispatchOutcome.SAVED) 0 else consecutiveUnconfirmed + 1
                    if (result.pauseForProvider || consecutiveUnconfirmed >= 2) return
                }
                // A pre-reservation outage or changed authority leaves exact work pending.
                // Do not spin at a monetary limit or unavailable gateway.
                ScopedMessageDispatchOutcome.UNAVAILABLE -> {
                    uk.co.traynor.privategallery.core.companion.CompanionIncomingSignal.unavailable(candidate.captureId)
                    return
                }
                ScopedMessageDispatchOutcome.NOT_ELIGIBLE -> {
                    // A source can become stale between peek and exact dispatch. Do not
                    // strand every later conversation behind it; do not discard a still
                    // eligible item after an unexplained authority/connection failure.
                    if (!store.discardDeferredIncomingIfIneligible(scope, choice, candidate, days,
                            guardianInboxClock(app), ::authorized)) return
                }
            }
        }
        // This is a scheduling slice, not a quota: drain another slice only after progress.
        if (authorized()) requested.set(true)
    }
}

