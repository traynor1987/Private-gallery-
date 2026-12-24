package uk.co.traynor.privategallery.core.guardian

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserManager
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.AssistantProviderSelection
import uk.co.traynor.privategallery.core.brain.NovaBrainConfiguration
import uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed
import uk.co.traynor.privategallery.intelligence.OwnerPreviewStore
import uk.co.traynor.privategallery.novaos2.LauncherEnvironment

/**
 * Incoming-only automatic lane. Capture/notification threads never perform network I/O.
 * Pending work contains exact encrypted-store keys and scope identity, never message text.
 * No periodic scan, persisted upload queue, network retry, or implicit history approval.
 * If a process dies, a queue fills, an owner setting changes, or a capture isn't eligible,
 * the original encrypted message remains available for explicit owner-reviewed history.
 */
internal object GuardianMessageAnalysisScheduler {
    private const val MAX_PENDING = 32
    private const val MAX_QUEUE_AGE = 120_000L
    private val worker = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(MAX_PENDING), ThreadPoolExecutor.AbortPolicy())

    /** Fail closed for test, hidden/locked/sanctuary modes and withdrawn listener access.
     * This condition is separate from the persisted remote-message consent and source checks. */
    fun allowed(context: Context): Boolean = runCatching {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        !BuildConfig.NOVAOS_TEST_EDITION && GuardianCapture.isEnabled(context) &&
            GuardianNotificationListener.hasConnectedAccess(context) &&
            keyguard != null && !keyguard.isDeviceLocked && !keyguard.isKeyguardLocked &&
            context.getSystemService(UserManager::class.java)?.isUserUnlocked == true &&
            context.getSystemService(PowerManager::class.java)?.isInteractive == true &&
            intelligencePrivateAllowed(context) &&
            LauncherEnvironment.current(context) == LauncherEnvironment.NORMAL &&
            SanctuaryStore.get(context).current.value == null
    }.getOrDefault(false)

    /** Never connect to a changed or missing credential. Paid authority is still checked
     * before the message body is read, reserved and written by the dispatcher/client. */
    fun currentConnection(context: Context): Pair<NovaBrainConfiguration, AssistantProviderChoice>? =
        runCatching {
            if (!allowed(context)) return null
            val selection = AssistantProviderSelection(context)
            val choice = selection.choice()
            if (choice.provider == AssistantProvider.LOCAL_ONLY || !choice.manualAccess.allowsReview() ||
                choice.provider == AssistantProvider.NOVA_BRAIN && OwnerPreviewStore(context).isEnabled() ||
                choice.selectionRevision.isNullOrBlank() || choice.connectionRevision.isNullOrBlank()) return null
            val config = NovaBrainConnectionStore(context, choice.provider).read() ?: return null
            (config to choice).takeIf { allowed(context) && selection.choice() == choice }
        }.getOrNull()

    /** Offer only newly written exact IDs, never duplicates or old rows discovered by a scan.
     * Read the scope at offer time as well as dispatch; a new grant cannot revive queued work. */
    fun offer(context: Context, store: GuardianCaptureStore, addedIds: Set<String>,
        stillCurrent: () -> Boolean) {
        if (addedIds.isEmpty() || !stillCurrent() || !allowed(context)) return
        val app = context.applicationContext
        val scope = runCatching { store.readMessageAnalysisScope() }.getOrNull() ?: return
        val choice = currentConnection(app)?.second ?: return
        val offeredAt = SystemClock.elapsedRealtime()
        fun authorized() = stillCurrent() && allowed(app) &&
            incomingMessageTaskFresh(offeredAt, SystemClock.elapsedRealtime(), MAX_QUEUE_AGE)
        val days = GuardianCapture.retention(app)
        for (ids in addedIds.chunked(32)) {
            val candidates = runCatching {
                store.messageAnalysisCandidates(scope, choice, ids.toSet(), days, guardianInboxClock(app),
                    ::authorized, incomingOnly = true)
            }.getOrDefault(emptyList())
            for (candidate in candidates) {
                if (!authorized()) return
                try {
                    worker.execute {
                        if (!authorized()) return@execute
                        val retained = GuardianCaptureStore(app)
                        // Read scope and candidate eligibility again immediately before any status request.
                        val live = currentConnection(app) ?: return@execute
                        if (live.second != choice || runCatching { retained.readMessageAnalysisScope() }.getOrNull() != scope)
                            return@execute
                        val currentDays = GuardianCapture.retention(app)
                        if (currentDays != days) return@execute
                        val eligible = runCatching {
                            retained.messageAnalysisCandidates(scope, live.second, setOf(candidate.captureId),
                                days, guardianInboxClock(app), ::authorized, incomingOnly = true)
                        }.getOrDefault(emptyList())
                        if (eligible.singleOrNull() != candidate) return@execute
                        GuardianMessageAnalysisDispatcher(retained).dispatch(scope, candidate.conversationId,
                            candidate.captureId, days, { guardianInboxClock(app) }, ::authorized,
                            { currentConnection(app) })
                    }
                } catch (_: RejectedExecutionException) {
                    // Don't evict/retry existing work on a full queue.
                    return
                }
            }
        }
    }
}
