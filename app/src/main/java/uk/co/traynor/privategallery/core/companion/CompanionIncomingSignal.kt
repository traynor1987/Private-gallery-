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

/** Process-only generic existence signal. The renderer never receives source metadata or IDs. */
internal object CompanionIncomingSignal {
    const val PREF = "incoming-signal"
    private val slot = CompanionIncomingSignalPolicy()
    private val handoff = CompanionReviewHandoff()
    private var screenObserverInstalled = false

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
        return slot.open(visible() && allowed(context))
    }

    fun current(lease: CompanionIncomingSignalPolicy.Lease?) = slot.current(lease)
    fun close(lease: CompanionIncomingSignalPolicy.Lease?) { if (lease != null) slot.close(lease) }
    @Synchronized fun revoke() { slot.revoke(); handoff.revoke() }
    fun capture(context: Context): CompanionIncomingSignalPolicy.Capture? {
        val receipt = slot.capture(SystemClock.elapsedRealtime(),true) ?: return null
        if (!allowed(context)) { revoke(); return null }
        return receipt
    }

    /** Called only after a successful new durable, nonpartial capture and classification.
     * No background action parser is invoked. The existing Guardian metadata gate decides eligibility.
     */
    fun offer(context: Context, capture: CompanionIncomingSignalPolicy.Capture?, newIds: Set<String>,
        store: GuardianCaptureStore, days: Int, clock: GuardianInboxClock, stillCurrent: () -> Boolean) {
        fun admitted() = stillCurrent() && slot.accepts(capture,SystemClock.elapsedRealtime(),allowed(context))
        if (newIds.isEmpty() || !admitted()) return
        val row = store.companionNotificationReviewRows(days, clock, ::admitted)
            .firstOrNull { it.id in newIds && !it.reviewed && !it.whatsUpRead } ?: return
        slot.offer(capture,row.id,SystemClock.elapsedRealtime(),admitted(),true,true)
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

    suspend fun check(context: Context, lease: CompanionIncomingSignalPolicy.Lease?,
        visible: () -> Boolean): Boolean {
        fun admitted() = visible() && allowed(context)
        val candidate = slot.candidate(lease,SystemClock.elapsedRealtime(),admitted()) ?: return false
        val retained = eligible(context,lease,candidate)
        return slot.verify(lease,candidate,SystemClock.elapsedRealtime(),admitted(),retained)
    }

    /** Only a tap on the current verified marker can issue a private handoff. No body is read. */
    suspend fun reviewToken(context: Context, lease: CompanionIncomingSignalPolicy.Lease?,
        visible: () -> Boolean): String? {
        fun admitted() = visible() && allowed(context)
        val candidate = slot.candidate(lease,SystemClock.elapsedRealtime(),admitted()) ?: return null
        val retained = eligible(context,lease,candidate)
        return synchronized(this) {
            if (!slot.consume(lease,candidate,SystemClock.elapsedRealtime(),admitted(),retained)) null
            else handoff.issue(candidate.sourceId(),SystemClock.elapsedRealtime())
        }
    }

    /** Must be called in an authenticated private reader, not by the floating UI. */
    fun claimReview(context: Context, token: String?, authorized: Boolean): String? {
        if (token == null) return null
        return handoff.claim(token,SystemClock.elapsedRealtime(),authorized && allowed(context))
    }

    fun discardReview(token: String?) { if (token != null) handoff.discard(token) }
}
