package uk.co.traynor.privategallery.core.companion

import android.content.*
import android.app.KeyguardManager
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.guardian.*
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed
import uk.co.traynor.privategallery.launcher.GuardianSafeNotifications
import uk.co.traynor.privategallery.novaos2.LauncherEnvironment
import uk.co.traynor.privategallery.novaos2.NovaSystemConfig
import uk.co.traynor.privategallery.novaos2.working.WorkingState

/** Process-only exact incoming signal. The renderer receives no source IDs; a separately opted-in safe preview is transient. */
internal object CompanionIncomingSignal {
    const val PREF = "incoming-signal"
    const val PREVIEW_PREF = "incoming-normal-preview"

    fun normalPreviews(context: Context): Boolean = runCatching {
        context.getSharedPreferences("nova-companion", Context.MODE_PRIVATE).getBoolean(PREVIEW_PREF, false)
    }.getOrDefault(false)
    private val slot = CompanionIncomingSignalPolicy()
    private val handoff = CompanionReviewHandoff()
    private val sanctuaryHandoff = CompanionReviewHandoff()
    private var screenObserverInstalled = false
    private data class Admission(val lease: CompanionIncomingSignalPolicy.Lease, val live: () -> Boolean)
    @Volatile private var admission: Admission? = null

    fun optedIn(context: Context): Boolean = runCatching {
        context.getSharedPreferences("nova-companion", Context.MODE_PRIVATE).getBoolean(PREF,false)
    }.getOrDefault(false)

    fun allowed(context: Context): Boolean = runCatching {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val prefs = context.getSharedPreferences("nova-companion", Context.MODE_PRIVATE)
        val notices = GuardianSafeNotifications.prefs(context)
        val time = java.time.LocalTime.now()
        val quiet = notices.getBoolean("quiet",false) && guardianNoticeQuietMinute(
            time.hour*60+time.minute, notices.getInt("quiet_start_minute",notices.getInt("quiet_start",22)*60),
            notices.getInt("quiet_end_minute",notices.getInt("quiet_end",7)*60))
        !BuildConfig.NOVAOS_TEST_EDITION && prefs.getBoolean("enabled",false) && optedIn(context) && !quiet &&
            keyguard != null && !keyguard.isDeviceLocked && !keyguard.isKeyguardLocked &&
            context.getSystemService(UserManager::class.java)?.isUserUnlocked == true &&
            context.getSystemService(PowerManager::class.java)?.isInteractive == true &&
            intelligencePrivateAllowed(context) && SanctuaryStore.get(context).current.value == null &&
            LauncherEnvironment.current(context) == LauncherEnvironment.NORMAL &&
            WorkingState.decode(NovaSystemConfig(context.applicationContext,"working-mode").read()?.let { JSONObject(it) }).active?.driving != true &&
            GuardianCapture.isEnabled(context) && GuardianNotificationListener.hasAccess(context)
    }.getOrDefault(false)

    @Synchronized fun arm(context: Context, visible: () -> Boolean): CompanionIncomingSignalPolicy.Lease? {
        if (!visible() || !allowed(context)) return null
        if (!screenObserverInstalled) {
            val app = context.applicationContext
            val receiver = object: BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) { revoke() }
            }
            if (runCatching {
                app.registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
            }.isFailure) return null
            screenObserverInstalled = true
        }
        val lease = slot.open(visible() && allowed(context))
        admission = lease?.let { Admission(it, visible) }
        return lease
    }

    fun current(lease: CompanionIncomingSignalPolicy.Lease?) = slot.current(lease)
    @Synchronized fun close(lease: CompanionIncomingSignalPolicy.Lease?) {
        if (lease != null) {
            slot.close(lease)
            if (admission?.lease === lease) admission = null
        }
    }
    @Synchronized fun revoke() { admission = null; slot.revoke(); handoff.revoke(); sanctuaryHandoff.revoke() }

    // Home requires its visible focused surface. The already running outside service
    // may instead arm while rebuilding its own secure view, but only with the same
    // current reviewed grant and freshly observed allowed foreground. This callback
    // is rechecked before exact capture admission, not just once at initial arming.
    private fun liveAdmission(context: Context, expected: Admission): Boolean =
        admission === expected && slot.current(expected.lease) && allowed(context) &&
            runCatching { expected.live() }.getOrDefault(false) && admission === expected

    fun retainUnpresented(context: Context, lease: CompanionIncomingSignalPolicy.Lease?): Boolean {
        val expected = admission ?: return false
        return lease === expected.lease &&
            slot.retainUnpresented(lease, SystemClock.elapsedRealtime(), liveAdmission(context, expected))
    }
    /** The scheduler may report a pre-reservation outage on the exact live marker.
     * This cannot start a request or turn a missing result into a warning. */
    fun unavailable(captureId: String) = slot.markUnavailable(captureId, SystemClock.elapsedRealtime())

    fun capture(context: Context): CompanionIncomingSignalPolicy.Capture? {
        val expected = admission ?: return null
        if (!liveAdmission(context, expected)) { close(expected.lease); return null }
        return slot.capture(expected.lease, SystemClock.elapsedRealtime(), true)
    }

    /** Called only after a successful new durable, nonpartial capture and classification.
     * No background action parser is invoked. The existing Guardian metadata gate decides eligibility.
     */
    fun prepareOffer(context: Context, capture: CompanionIncomingSignalPolicy.Capture?, newIds: Set<String>,
        store: GuardianCaptureStore, days: Int, clock: GuardianInboxClock, stillCurrent: () -> Boolean) {
        val expected = admission ?: return
        fun admitted() = stillCurrent() && slot.accepts(capture,SystemClock.elapsedRealtime(),liveAdmission(context, expected))
        if (capture == null || newIds.isEmpty() || !admitted()) return
        val ids = store.companionNotificationReviewRows(days, clock, ::admitted)
            .asSequence().filter { it.id in newIds && !it.reviewed && !it.whatsUpRead }
            .map { it.id }.distinct().take(CompanionIncomingSignalPolicy.MAX_CANDIDATES).toList()
        if (ids.isNotEmpty()) slot.offerAwaitingAdmission(capture,ids,SystemClock.elapsedRealtime(),admitted(),true,true)
    }

    /** Publish the marker only after the existing automatic lane has attempted exact deferral.
     * A fast provider outcome can then never race ahead of its volatile marker. */
    fun finishOffer(context: Context, capture: CompanionIncomingSignalPolicy.Capture?, stillCurrent: () -> Boolean) {
        if (capture != null) {
            val expected = admission
            slot.finishAdmission(capture, SystemClock.elapsedRealtime(),
                stillCurrent() && expected != null && liveAdmission(context, expected))
        }
    }

    private suspend fun eligible(context: Context, lease: CompanionIncomingSignalPolicy.Lease?,
        candidate: CompanionIncomingSignalPolicy.Candidate): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            GuardianCaptureStore(context.applicationContext).companionNotificationReviewRows(
                GuardianCapture.retention(context),guardianInboxClock(context)
            ) { slot.current(lease) && allowed(context) }
                .any { it.id == candidate.sourceId() && !it.reviewed && !it.whatsUpRead }
        }.getOrDefault(false)
    }

    private suspend fun analysis(context: Context, lease: CompanionIncomingSignalPolicy.Lease?,
        candidate: CompanionIncomingSignalPolicy.Candidate, allowed: () -> Boolean): CompanionIncomingAnalysis? =
        withContext(Dispatchers.IO) {
            runCatching {
                GuardianCaptureStore(context.applicationContext).companionIncomingProactiveAnalysis(
                    candidate.sourceId(), GuardianCapture.retention(context), guardianInboxClock(context),
                ) { slot.current(lease) && allowed() }
            }.getOrNull()
        }

    /** A signal is not an advisory. Keep pending and excluded states neutral; only
     * a fresh verified saved concern may change the character's attention color. */
    suspend fun check(context: Context, lease: CompanionIncomingSignalPolicy.Lease?,
        visible: () -> Boolean): CompanionIncomingAnalysis {
        fun admitted() = visible() && allowed(context)
        val activeCard = slot.displayed(lease,SystemClock.elapsedRealtime(),admitted())
        val candidates = if (activeCard != null) listOf(activeCard)
            else slot.candidates(lease,SystemClock.elapsedRealtime(),admitted())
        var fallback: Pair<CompanionIncomingSignalPolicy.Candidate, CompanionIncomingAnalysis>? = null
        for (candidate in candidates) {
            val raw = analysis(context,lease,candidate,::admitted)
            if (!slot.verifyQueued(lease,candidate,SystemClock.elapsedRealtime(),admitted(),raw != null)) continue
            val status = if (raw == CompanionIncomingAnalysis.PENDING &&
                slot.unavailable(lease,candidate,SystemClock.elapsedRealtime(),admitted())) CompanionIncomingAnalysis.UNAVAILABLE
                else raw ?: continue
            // Exact owner feedback may retire the proactive warning only. The saved
            // assessment and protection remain intact; NONE is never a safe result.
            if (status == CompanionIncomingAnalysis.NONE) {
                slot.retireQuiet(lease,candidate,SystemClock.elapsedRealtime(),admitted())
                if (activeCard != null) return CompanionIncomingAnalysis.NONE
                continue
            }
            // Ordinary saved lower-concern text stays quiet unless the owner opted in. A reminder must independently
            // pass exact source and saved practical-intent checks; failure is not proof of absence.
            if (status == CompanionIncomingAnalysis.LOWER) {
                val practical = reminderStatus(context, lease, candidate, ::admitted)
                if (!slot.verifyQueued(lease,candidate,SystemClock.elapsedRealtime(),admitted(),true)) continue
                // A transient store failure leaves the exact candidate pending; never call it benign.
                if (practical == null) continue
                if (practical == false && !normalPreviews(context)) {
                    slot.retireQuiet(lease,candidate,SystemClock.elapsedRealtime(),admitted())
                    if (activeCard != null) return CompanionIncomingAnalysis.NONE
                    continue
                }
            }
            // Never bypass a previously actionable card. A pending/unpresented candidate may
            // wait while an independently verified warning or practical offer is ready.
            if (activeCard != null || status.warning || status == CompanionIncomingAnalysis.LOWER) {
                if (!slot.selectUnpresented(lease,candidate,SystemClock.elapsedRealtime(),admitted())) return CompanionIncomingAnalysis.NONE
                if (status.reviewable && !slot.presented(lease,candidate,SystemClock.elapsedRealtime(),admitted())) return CompanionIncomingAnalysis.NONE
                return status
            }
            if (fallback == null) fallback = candidate to status
        }
        val (candidate, status) = fallback ?: return CompanionIncomingAnalysis.NONE
        if (!slot.selectUnpresented(lease,candidate,SystemClock.elapsedRealtime(),admitted())) return CompanionIncomingAnalysis.NONE
        if (status.reviewable && !slot.presented(lease,candidate,SystemClock.elapsedRealtime(),admitted())) return CompanionIncomingAnalysis.NONE
        return status
    }

    private suspend fun reminderStatus(context: Context, lease: CompanionIncomingSignalPolicy.Lease?,
        candidate: CompanionIncomingSignalPolicy.Candidate, allowed: () -> Boolean): Boolean? = withContext(Dispatchers.IO) {
        runCatching {
            GuardianCaptureStore(context.applicationContext).companionIncomingReminderAvailable(
                candidate.sourceId(), GuardianCapture.retention(context), guardianInboxClock(context)
            ) { slot.current(lease) && allowed() }
        }.getOrNull()
    }

    /** Render a generic practical offer only inside an already opened chat.
     * A false result cannot discard a pending or potentially upsetting marker. */
    suspend fun reminderAvailable(context: Context, lease: CompanionIncomingSignalPolicy.Lease?,
        visible: () -> Boolean): Boolean {
        fun admitted() = visible() && allowed(context)
        val candidate = slot.displayed(lease,SystemClock.elapsedRealtime(),admitted()) ?: return false
        val available = reminderStatus(context, lease, candidate, ::admitted)
        return available == true && slot.verify(lease,candidate,SystemClock.elapsedRealtime(),admitted(),true)
    }

    /** Only an explicitly enabled lower-concern popup can receive an exact short preview.
     * No text in the queue, remembered dialogue, network request or warning card. */
    suspend fun preview(context: Context, lease: CompanionIncomingSignalPolicy.Lease?,
        visible: () -> Boolean): String? {
        fun admitted() = visible() && allowed(context) && normalPreviews(context)
        if (!admitted()) return null
        val candidate = slot.displayed(lease, SystemClock.elapsedRealtime(), admitted()) ?: return null
        val body = withContext(Dispatchers.IO) {
            runCatching {
                GuardianCaptureStore(context.applicationContext).companionIncomingSafePreview(
                    candidate.sourceId(), GuardianCapture.retention(context), guardianInboxClock(context)
                ) { slot.current(lease) && admitted() }
            }.getOrNull()
        }
        return body?.takeIf { slot.verify(lease, candidate, SystemClock.elapsedRealtime(), admitted(), true) }
    }

    /** Fixed, source-free warning explanation or separately opted-in preview;
     * do not retain details across a marker or consent change. */
    suspend fun popupDetails(context: Context, lease: CompanionIncomingSignalPolicy.Lease?,
        expected: CompanionIncomingAnalysis, visible: () -> Boolean): CompanionPopupDetails {
        fun admitted() = visible() && allowed(context) &&
            ((expected != CompanionIncomingAnalysis.LOWER && expected != CompanionIncomingAnalysis.EXCLUDED) ||
                normalPreviews(context))
        if (!admitted()) return CompanionPopupDetails.EMPTY
        val candidate = slot.displayed(lease,SystemClock.elapsedRealtime(),admitted())
            ?: return CompanionPopupDetails.EMPTY
        val details = withContext(Dispatchers.IO) {
            runCatching {
                GuardianCaptureStore(context.applicationContext).companionIncomingPopupDetails(
                    candidate.sourceId(), expected, GuardianCapture.retention(context), guardianInboxClock(context),
                    { normalPreviews(context) }) { slot.current(lease) && admitted() }
            }.getOrNull()
        }
        return details?.takeIf { slot.verify(lease,candidate,SystemClock.elapsedRealtime(),admitted(),true) }
            ?: CompanionPopupDetails.EMPTY
    }

    /** Count only recent, exact unread candidates admitted to this visible lease.
     * This is not the historical What's Up unread total. */
    suspend fun unreadAlerts(context: Context, lease: CompanionIncomingSignalPolicy.Lease?,
        visible: () -> Boolean): Int {
        fun admitted() = visible() && allowed(context)
        val candidates = slot.candidates(lease,SystemClock.elapsedRealtime(),admitted())
        if (candidates.isEmpty()) return 0
        val unread = withContext(Dispatchers.IO) {
            runCatching {
                GuardianCaptureStore(context.applicationContext).companionNotificationReviewRows(
                    GuardianCapture.retention(context), guardianInboxClock(context)
                ) { slot.current(lease) && admitted() }
                    .filter { !it.reviewed && !it.whatsUpRead }.mapTo(hashSetOf()) { it.id }
            }.getOrNull()
        } ?: return 0
        return candidates.count { candidate ->
            candidate.sourceId() in unread &&
                slot.verifyQueued(lease,candidate,SystemClock.elapsedRealtime(),admitted(),true)
        }.takeIf { admitted() && slot.current(lease) } ?: 0
    }

    /** Opaque render identity: no message content, source ID or action token is issued. */
    fun actionMarker(context: Context, lease: CompanionIncomingSignalPolicy.Lease?,
        visible: () -> Boolean): CompanionIncomingSignalPolicy.Candidate? =
        slot.displayed(lease,SystemClock.elapsedRealtime(),visible() && allowed(context))

    /** Dismiss the exact volatile signal, without deleting or marking a capture read. */
    suspend fun dismiss(context: Context, lease: CompanionIncomingSignalPolicy.Lease?,
        rendered: CompanionIncomingSignalPolicy.Candidate?, visible: () -> Boolean): Boolean {
        fun admitted() = visible() && allowed(context)
        val candidate = rendered?.takeIf { slot.matchesDisplayed(lease,it,SystemClock.elapsedRealtime(),admitted()) }
            ?: return false
        val retained = eligible(context,lease,candidate)
        return slot.consume(lease,candidate,SystemClock.elapsedRealtime(),admitted(),retained)
    }

    /** Only an explicitly reviewed current completed/excluded/unavailable marker
     * can issue a private handoff. No body or analysis summary is read here. */
    suspend fun reviewToken(context: Context, lease: CompanionIncomingSignalPolicy.Lease?,
        rendered: CompanionIncomingSignalPolicy.Candidate?, visible: () -> Boolean): String? {
        fun admitted() = visible() && allowed(context)
        val candidate = rendered?.takeIf { slot.matchesDisplayed(lease,it,SystemClock.elapsedRealtime(),admitted()) }
            ?: return null
        val status = analysis(context,lease,candidate,::admitted) ?: return null
        if (!status.reviewable && !(status == CompanionIncomingAnalysis.PENDING &&
                slot.unavailable(lease,candidate,SystemClock.elapsedRealtime(),admitted()))) return null
        val retained = eligible(context,lease,candidate)
        return synchronized(this) {
            if (!slot.consume(lease,candidate,SystemClock.elapsedRealtime(),admitted(),retained)) null
            else handoff.issue(candidate.sourceId(),SystemClock.elapsedRealtime())
        }
    }

    /** Separate warning-only handoff, never interchangeable with an ordinary review
     * or reminder token. It cannot itself start a session. */
    suspend fun sanctuaryReviewToken(context: Context, lease: CompanionIncomingSignalPolicy.Lease?,
        rendered: CompanionIncomingSignalPolicy.Candidate?, visible: () -> Boolean): String? {
        fun admitted() = visible() && allowed(context)
        val candidate = rendered?.takeIf { slot.matchesDisplayed(lease,it,SystemClock.elapsedRealtime(),admitted()) }
            ?: return null
        if (analysis(context,lease,candidate,::admitted)?.warning != true) return null
        val retained = eligible(context,lease,candidate)
        return synchronized(this) {
            if (!slot.consume(lease,candidate,SystemClock.elapsedRealtime(),admitted(),retained)) null
            else sanctuaryHandoff.issue(candidate.sourceId(),SystemClock.elapsedRealtime())
        }
    }

    fun claimSanctuaryReview(context: Context, token: String?, authorized: Boolean): String? {
        if (token == null) return null
        return sanctuaryHandoff.claim(token,SystemClock.elapsedRealtime(),authorized && allowed(context))
    }

    fun discardSanctuaryReview(token: String?) { if (token != null) sanctuaryHandoff.discard(token) }

    /** Must be called in an authenticated private reader, not by the floating UI. */
    fun claimReview(context: Context, token: String?, authorized: Boolean): String? {
        if (token == null) return null
        return handoff.claim(token,SystemClock.elapsedRealtime(),authorized && allowed(context))
    }

    fun discardReview(token: String?) { if (token != null) handoff.discard(token) }
}


