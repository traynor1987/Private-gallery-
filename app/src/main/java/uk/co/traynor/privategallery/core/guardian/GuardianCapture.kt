package uk.co.traynor.privategallery.core.guardian

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

internal data class GuardianCaptureHealth(
    val enabled: Boolean = false,
    val retentionDays: Int = 7,
    val retained: Int? = null,
    val limited: Boolean = false,
    val busy: Boolean = false,
    val inbox: GuardianInboxCounts? = null,
    val learningCount: Int? = null,
    val includesMain: Boolean = false,
    val diagnostics: GuardianCaptureDiagnostics? = null,
    val includesFriends: Boolean = false,
)

internal data class GuardianDurableNotification(
    val quietCollection: Boolean,
    val held: GuardianInboxRow?,
    val safe: GuardianInboxRow?,
    val replacement: GuardianInboxRow?,
    val latestAssessment: GuardianAssessment?,
)

/** Serialises settings, archive writes and deletion without blocking Android's listener callbacks. */
internal object GuardianCapture {
    private val worker = Executors.newSingleThreadExecutor()
    private const val MAX_PENDING_NOTIFICATIONS = 64
    private const val FRIENDS_CONSENT_PROFILE = "include_friends_whatsapp_profile"
    private val pendingEvents = AtomicInteger()
    private val overflows = MutableStateFlow(0)
    val queueOverflows = overflows.asStateFlow()
    private val generation = AtomicInteger()
    private val status = MutableStateFlow(GuardianCaptureHealth())
    val state = status.asStateFlow()
    private val stage = MutableStateFlow<GuardianCaptureStage?>(null)
    val mainCaptureStage = stage.asStateFlow()

    fun noteMainCapture(result: GuardianCaptureStage) { stage.value = result }

    private val found = MutableStateFlow<List<GuardianContact>>(emptyList())
    val contactCandidates = found.asStateFlow()
    private var discoveryUntil = 0L
    private val main = Handler(Looper.getMainLooper())
    private val endDiscovery = Runnable { stopContactDiscovery() }

    fun startContactDiscovery() {
        stopContactDiscovery()
        discoveryUntil = SystemClock.elapsedRealtime() + 90_000L
        main.postDelayed(endDiscovery, 90_000L)
    }

    fun stopContactDiscovery() {
        discoveryUntil = 0L
        found.value = emptyList()
        main.removeCallbacks(endDiscovery)
    }

    fun isDiscoveringContacts() = SystemClock.elapsedRealtime() < discoveryUntil

    fun offerContact(contact: GuardianContact) {
        if (isDiscoveringContacts()) found.update { (listOf(contact) + it.filterNot { row -> row.key == contact.key }).take(20) }
    }

    fun invalidatePending() { generation.incrementAndGet() }

    fun isEnabled(context: Context) = prefs(context).getBoolean("enabled", false)

    fun refresh(context: Context) = manage(context) { app, _ ->
        runCatching { GuardianCloudJob.schedule(app) }
    }

    fun holdUncertainByDefault(context: Context) = prefs(context).getBoolean("hold_uncertain_unlisted", false)

    fun setHoldUncertainByDefault(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("hold_uncertain_unlisted", enabled).apply()
    }

    private fun includesMain(context: Context) = prefs(context).getBoolean("include_main_whatsapp", false)

    fun setEnabled(context: Context, enabled: Boolean, includeMain: Boolean = false) {
        generation.incrementAndGet()
        manage(context) { app, _ ->
            check(!enabled || GuardianNotificationListener.hasAccess(app))
            val settings = prefs(app).edit().putBoolean("enabled", enabled)
                .putBoolean("include_main_whatsapp", enabled && includeMain)
            if (!enabled) settings.remove(FRIENDS_CONSENT_PROFILE)
            check(settings.commit())
            if (!enabled) GuardianNotificationListener.setAutomaticDismissal(app, false)
        }
    }

    private fun friendsConsentProfile(context: Context): Long? =
        GuardianNotificationListener.configuredFriendsSerial(context)?.takeIf {
            it >= 0 && prefs(context).getLong(FRIENDS_CONSENT_PROFILE, -1L) == it
        }

    fun setFriendsCapture(context: Context, enabled: Boolean) {
        val requestedProfile = GuardianNotificationListener.configuredFriendsSerial(context)
        generation.incrementAndGet()
        manage(context) { app, _ ->
            val settings = prefs(app).edit()
            if (enabled) {
                check(isEnabled(app) && GuardianNotificationListener.hasAccess(app) &&
                    requestedProfile != null && requestedProfile >= 0 &&
                    requestedProfile == GuardianNotificationListener.configuredFriendsSerial(app))
                settings.putLong(FRIENDS_CONSENT_PROFILE, requestedProfile)
            } else settings.remove(FRIENDS_CONSENT_PROFILE)
            check(settings.commit())
        }
    }

    fun setRetention(context: Context, days: Int) {
        require(days in GuardianRetention89.choices)
        generation.incrementAndGet()
        manage(context) { app, _ -> check(prefs(app).edit().putInt("retention", days).commit()) }
    }

    fun clear(context: Context) {
        generation.incrementAndGet()
        manage(context) { app, store ->
            store.clearInboxPreservingTraining(guardianInboxClock(app))
            uk.co.traynor.privategallery.launcher.GuardianSafeNotifications.cancel(app)
        }
    }

    fun record(context: Context, event: GuardianCaptureEvent, monitored: GuardianConversationKey, trace: Long? = null,
        onDurable: ((GuardianDurableNotification) -> Unit)? = null) {
        val app = context.applicationContext
        val expected = generation.get()
        val isWhatsApp = event.app == GUARDIAN_WHATSAPP
        val mainMessage = isWhatsApp && !event.requiresContactConsent
        fun captureStage(stage: GuardianCaptureStage) {
            if (mainMessage) noteMainCapture(stage)
            GuardianPipelineDiagnostics.update(trace) { it.copy(capture = stage.label) }
        }
        if (pendingEvents.incrementAndGet() > MAX_PENDING_NOTIFICATIONS) {
            pendingEvents.decrementAndGet()
            overflows.update { it + 1 }
            status.update { it.copy(limited = true) }
            captureStage(GuardianCaptureStage.QUEUE)
            return
        }
        worker.execute {
            try {
                if (generation.get() != expected || !isEnabled(app) || !GuardianNotificationListener.hasAccess(app)) {
                    GuardianPipelineDiagnostics.update(trace) { it.copy(capture = "Capture settings or access changed") }
                    return@execute
                }
                val days = retention(app)
                val includeMain = includesMain(app)
                val friendsProfile = friendsConsentProfile(app)
                val includeAccount = if (event.requiresContactConsent)
                    event.captureAccount == "DUAL_MESSENGER" && friendsProfile == monitored.profile
                else includeMain
                val store = GuardianCaptureStore(app)
                val now = guardianInboxClock(app)
                var quietCollection = false
                val result = runCatching {
                    val contacts = store.monitoredContacts()
                    val contact = contacts.singleOrNull { it.key == monitored }
                    // A transient notification key cannot prove it is outside a contact's explicit exclusion.
                    val hasExclusion = isWhatsApp && monitored.conversation.startsWith("notification:") &&
                        contacts.any { it.key.app == monitored.app && it.key.profile == monitored.profile &&
                            (!it.enabled || !it.retain) }
                    if (hasExclusion || !guardianCaptureAllowed(includeAccount, monitored, contact)) {
                        captureStage(GuardianCaptureStage.CONSENT)
                        return@execute
                    }
                    quietCollection = contact?.quietCollection == true
                    val selected = event.copy(
                        sensitivity = contact?.sensitivity ?: event.sensitivity,
                        holdUncertain = contact?.holdUncertain ?: (event.holdUncertain || holdUncertainByDefault(app)),
                    )
                    store.append(selected, days, now.wall, assess = false, clock = now)
                }
                val captured = result.getOrNull()
                if (captured != null && (captured.added > 0 || captured.allDurable)) {
                    // Classification may fail independently. A durable row remains Awaiting Analysis.
                    val queued = runCatching {
                        store.assessCaptured(event, days, now,
                            automaticIds = if (captured.allDurable) captured.addedIds else emptySet(),
                            classifyWithoutExamples = true)
                    }.getOrDefault(false)
                    if (queued) runCatching { GuardianCloudJob.schedule(app) }
                }
                if (captured?.allDurable == true && onDurable != null && generation.get() == expected) {
                    val rows = runCatching { store.notificationRows(event, days, now) }.getOrDefault(emptyList())
                    val held = rows.filter { it.section == GuardianInboxSection.COOLING }
                        .maxWithOrNull(compareBy<GuardianInboxRow> { it.noticeKind() == GuardianNoticeKind.HIGH }
                            .thenBy { it.time })
                    val latest = rows.maxByOrNull { it.time }
                    val assessed = rows.count { it.assessment != null }
                    val complete = rows.isNotEmpty() && assessed == rows.size
                    val safe = latest?.takeIf {
                        complete && rows.all { row ->
                            row.section == GuardianInboxSection.READY && row.assessment == GuardianAssessment.LOW_RISK &&
                                row.ownerLabel != GuardianAssessment.UPSETTING
                        }
                    }
                    val replacement = if (complete) rows.firstOrNull { it.assessment == GuardianAssessment.UPSETTING ||
                        it.ownerLabel == GuardianAssessment.UPSETTING }
                        ?: rows.firstOrNull { it.assessment == GuardianAssessment.UNCERTAIN } ?: latest
                        else null
                    GuardianPipelineDiagnostics.update(trace) {
                        it.copy(assessed = assessed, held = rows.count { row -> row.section == GuardianInboxSection.COOLING },
                            latest = latest?.assessment)
                    }
                    val outcome = GuardianDurableNotification(quietCollection, held, safe, replacement, latest?.assessment)
                    Handler(Looper.getMainLooper()).post {
                        if (generation.get() == expected && isEnabled(app)) onDurable(outcome)
                    }
                }
                val counts = runCatching { store.inboxCounts(days, now) }.getOrNull()
                if (mainMessage && captured?.allDurable != true) {
                    android.util.Log.i("NovaGuardianDismissal", "No complete encrypted capture; cancellation withheld")
                }
                captureStage(when {
                    captured == null || counts == null -> GuardianCaptureStage.STORAGE
                    captured.partial -> GuardianCaptureStage.PARTIAL
                    captured.added == 0 -> GuardianCaptureStage.DUPLICATE
                    else -> GuardianCaptureStage.STORED
                })
                status.value = GuardianCaptureHealth(
                    enabled = true, retentionDays = days, retained = counts?.total,
                    limited = captured == null || captured.partial || counts == null,
                    inbox = counts,
                    learningCount = runCatching { store.learningCount() }.getOrNull(),
                    includesMain = includeMain,
                    includesFriends = friendsProfile != null,
                    diagnostics = runCatching { store.captureDiagnostics(now) }.getOrNull(),
                )
            } finally {
                pendingEvents.decrementAndGet()
            }
        }
    }

    fun verifyFixture(context: Context, done: (Boolean) -> Unit) {
        val app = context.applicationContext
        worker.execute {
            val secured = runCatching { GuardianCaptureStore(app).verifyFixture() }.getOrDefault(false)
            Handler(Looper.getMainLooper()).post { done(secured) }
        }
    }

    private fun manage(context: Context, change: (Context, GuardianCaptureStore) -> Unit) {
        val app = context.applicationContext
        status.update { it.copy(busy = true) }
        worker.execute {
            val store = GuardianCaptureStore(app)
            val result = runCatching {
                change(app, store)
                store.inboxCounts(retention(app), guardianInboxClock(app))
            }
            val counts = result.getOrNull()
            val retained = counts?.total
            status.value = GuardianCaptureHealth(isEnabled(app), retention(app), retained, result.isFailure, inbox = counts,
                learningCount = runCatching { store.learningCount() }.getOrNull(), includesMain = includesMain(app),
                diagnostics = runCatching { store.captureDiagnostics(guardianInboxClock(app)) }.getOrNull(),
                includesFriends = friendsConsentProfile(app) != null)
        }
    }

    fun retention(context: Context) = prefs(context).getInt("retention", 7)

    private fun prefs(context: Context) = context.getSharedPreferences("nova_guardian_capture", Context.MODE_PRIVATE)
}
