package uk.co.traynor.privategallery.core.guardian

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.os.UserManager
import android.provider.Telephony
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import uk.co.traynor.privategallery.launcher.GuardianSafeNotifications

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
    val optedInSources: Set<GuardianNotificationSource> = emptySet(),
)

internal data class GuardianDurableNotification(
    val quietCollection: Boolean,
    val held: GuardianInboxRow?,
    val safe: GuardianInboxRow?,
    val replacement: GuardianInboxRow?,
    val latestAssessment: GuardianAssessment?,
    val messengerDuplicate: GuardianInboxRow? = null,
)

/** A recovery read cannot acquire the current popup lease, even if an admitted
 * outside surface is already attached. The encrypted archive remains independent. */
internal inline fun <T> guardianLiveNotificationSignal(liveNotification: Boolean, capture: () -> T?): T? =
    if (liveNotification) capture() else null

/** Serialises settings, archive writes and deletion without blocking Android's listener callbacks. */
internal object GuardianCapture {
    private val worker = Executors.newSingleThreadExecutor()
    private const val MAX_PENDING_NOTIFICATIONS = 64
    private const val FRIENDS_CONSENT_PROFILE = "include_friends_whatsapp_profile"
    private const val MESSENGER_CAPTURE = "capture_messenger_notifications"
    private const val PHONE_CAPTURE_PACKAGE = "capture_phone_messages_package"
    private val pendingEvents = AtomicInteger()
    private val overflows = MutableStateFlow(0)
    val queueOverflows = overflows.asStateFlow()
    private val generation = AtomicInteger()
    private const val CONTEXT_POLICY_REVISION = "companion_message_context_policy_revision"
    private val contextPolicyPending = AtomicInteger()
    private val contextPolicyLock = Any()
    @Volatile private var contextPolicyWriteFailed = false

    internal class MessageContextPolicy(val authority: String, val sources: List<String>) {
        override fun toString() = "MessageContextPolicy(redacted)"
    }

    /** Source settings and durable revision are committed together. A process restart cannot
     * revalidate a grant issued for a previous source configuration. */
    private fun commitContextPolicy(context: Context, editor: android.content.SharedPreferences.Editor): Boolean =
        synchronized(contextPolicyLock) {
            val saved = runCatching { editor.putString(CONTEXT_POLICY_REVISION, java.util.UUID.randomUUID().toString()).commit() }
                .getOrDefault(false)
            contextPolicyWriteFailed = !saved
            if (!saved) runCatching {
                // Separate best-effort revision tombstone: retire the previous durable grant even if a settings commit fails.
                prefs(context).edit().putString(CONTEXT_POLICY_REVISION, java.util.UUID.randomUUID().toString()).commit()
            }
            saved
        }

    internal fun messageContextPolicy(context: Context): MessageContextPolicy? = synchronized(contextPolicyLock) {
        runCatching {
            if (contextPolicyPending.get() != 0 || contextPolicyWriteFailed || !isEnabled(context) ||
                !GuardianNotificationListener.hasConnectedAccess(context)) return@runCatching null
            val settings = prefs(context)
            if (!settings.contains(CONTEXT_POLICY_REVISION) && !commitContextPolicy(context, settings.edit()))
                return@runCatching null
            val revision = settings.getString(CONTEXT_POLICY_REVISION, null) ?: return@runCatching null
            if (java.util.UUID.fromString(revision).toString() != revision) return@runCatching null
            val sources = buildList {
                if (includesMain(context)) add("MAIN_WHATSAPP")
                if (friendsConsentProfile(context) != null) add("DUAL_MESSENGER")
                val opted = optedInSources(context)
                if (GuardianNotificationSource.MESSENGER in opted) add("FACEBOOK_MESSENGER")
                if (GuardianNotificationSource.PHONE_MESSAGES in opted) add("DEVICE_MESSAGES")
            }
            if (sources.isEmpty()) return@runCatching null
            val personal = context.getSystemService(UserManager::class.java)
                ?.getSerialNumberForUser(Process.myUserHandle())?.takeIf { it >= 0L } ?: return@runCatching null
            // Include live account/profile and default SMS identity, not only opt-in booleans.
            val material = org.json.JSONArray().put("nova-companion-message-sources-v1")
                .put(personal).put(GuardianNotificationListener.configuredFriendsSerial(context))
                .put(settings.getLong(FRIENDS_CONSENT_PROFILE, -1L))
                .put(settings.getBoolean(MESSENGER_CAPTURE, false))
                .put(settings.getString(PHONE_CAPTURE_PACKAGE, null)).put(defaultPhonePackage(context))
                .put(includesMain(context)).put(retention(context)).put(holdUncertainByDefault(context))
                .put(org.json.JSONArray(sources)).toString()
            val digest = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(material.toByteArray(Charsets.UTF_8)))
            MessageContextPolicy("$revision:$digest", sources).takeIf {
                contextPolicyPending.get() == 0 && !contextPolicyWriteFailed &&
                    settings.getString(CONTEXT_POLICY_REVISION, null) == revision
            }
        }.getOrNull()
    }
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

    fun invalidatePending() {
        generation.incrementAndGet()
        GuardianWhatsUpPause.revoke()
    }

    /** Revokes in-flight remote dispatch immediately when capture settings are edited. */
    internal fun messageAnalysisCaptureGeneration(): Int = generation.get()

    private fun revokeScopedAnalysis(store: GuardianCaptureStore) {
        if (store.readMessageAnalysisScope() != null) check(store.revokeMessageAnalysisScope())
    }

    fun isEnabled(context: Context) = !uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION && prefs(context).getBoolean("enabled", false)

    internal fun messengerCaptureEnabled(context: Context) =
        isEnabled(context) && prefs(context).getBoolean(MESSENGER_CAPTURE, false)

    fun refresh(context: Context) = manage(context) { app, _ ->
        runCatching { GuardianCloudJob.cancel(app) }
    }

    fun holdUncertainByDefault(context: Context) = prefs(context).getBoolean("hold_uncertain_unlisted", false)

    fun setHoldUncertainByDefault(context: Context, enabled: Boolean) {
        contextPolicyPending.incrementAndGet()
        try {
            if (!commitContextPolicy(context, prefs(context).edit().putBoolean("hold_uncertain_unlisted", enabled)))
                status.update { it.copy(limited = true) }
        }
        finally { contextPolicyPending.decrementAndGet() }
    }

    internal fun includesMain(context: Context) = prefs(context).getBoolean("include_main_whatsapp", false)

    fun setEnabled(context: Context, enabled: Boolean, includeMain: Boolean = false) {
        if (uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION) return
        generation.incrementAndGet()
        GuardianWhatsUpPause.revoke()
        manage(context, contextPolicyChange = true) { app, store ->
            check(!enabled || GuardianNotificationListener.hasAccess(app))
            val changed = isEnabled(app) != enabled || includesMain(app) != (enabled && includeMain)
            if (changed && enabled) revokeScopedAnalysis(store)
            val settings = prefs(app).edit().putBoolean("enabled", enabled)
                .putBoolean("include_main_whatsapp", enabled && includeMain)
            if (!enabled) settings.remove(FRIENDS_CONSENT_PROFILE).remove(MESSENGER_CAPTURE).remove(PHONE_CAPTURE_PACKAGE)
            check(commitContextPolicy(app, settings))
            if (!enabled) {
                if (changed) runCatching { revokeScopedAnalysis(store) }
                GuardianNotificationListener.setAutomaticDismissal(app, false)
                runCatching { GuardianSafeNotifications.setMessengerDuplicateEnabled(app, false) }
            }
        }
    }

    private fun friendsConsentProfile(context: Context): Long? =
        GuardianNotificationListener.configuredFriendsSerial(context)?.takeIf {
            it >= 0 && prefs(context).getLong(FRIENDS_CONSENT_PROFILE, -1L) == it
        }

    fun hasFriendsCaptureConsent(context: Context): Boolean = friendsConsentProfile(context) != null

    fun setFriendsCapture(context: Context, enabled: Boolean, canChange: () -> Boolean = { true }) {
        if (!canChange()) return
        val requestedProfile = GuardianNotificationListener.configuredFriendsSerial(context)
        generation.incrementAndGet()
        GuardianWhatsUpPause.revoke()
        manage(context, contextPolicyChange = true) { app, store ->
            check(canChange())
            val changed = (friendsConsentProfile(app) != null) != enabled
            if (changed && enabled) revokeScopedAnalysis(store)
            val settings = prefs(app).edit()
            if (enabled) {
                check(isEnabled(app) && GuardianNotificationListener.hasAccess(app) &&
                    requestedProfile != null && requestedProfile >= 0 &&
                    requestedProfile == GuardianNotificationListener.configuredFriendsSerial(app))
                settings.putLong(FRIENDS_CONSENT_PROFILE, requestedProfile)
            } else settings.remove(FRIENDS_CONSENT_PROFILE)
            check(canChange() && (!enabled || (isEnabled(app) && GuardianNotificationListener.hasAccess(app) &&
                requestedProfile == GuardianNotificationListener.configuredFriendsSerial(app))))
            check(commitContextPolicy(app, settings))
            if (changed && !enabled) runCatching { revokeScopedAnalysis(store) }
        }
    }

    fun setServiceCapture(context: Context, source: GuardianNotificationSource, enabled: Boolean,
        canChange: () -> Boolean,
    ) {
        val phonePackage = if (source == GuardianNotificationSource.PHONE_MESSAGES && enabled) defaultPhonePackage(context) else null
        generation.incrementAndGet()
        GuardianWhatsUpPause.revoke()
        manage(context, contextPolicyChange = true) { app, store ->
            check(canChange() && (!enabled || isEnabled(app) && GuardianNotificationListener.hasAccess(app)))
            val changed = (source in optedInSources(app)) != enabled ||
                (source == GuardianNotificationSource.PHONE_MESSAGES && enabled &&
                    prefs(app).getString(PHONE_CAPTURE_PACKAGE, null) != phonePackage)
            if (changed && enabled) revokeScopedAnalysis(store)
            val settings = prefs(app).edit()
            when (source) {
                GuardianNotificationSource.MESSENGER -> settings.putBoolean(MESSENGER_CAPTURE, enabled)
                GuardianNotificationSource.PHONE_MESSAGES -> if (enabled) {
                    check(phonePackage != null && phonePackage == defaultPhonePackage(app))
                    settings.putString(PHONE_CAPTURE_PACKAGE, phonePackage)
                } else settings.remove(PHONE_CAPTURE_PACKAGE)
            }
            check(commitContextPolicy(app, settings))
            if (changed && !enabled) runCatching { revokeScopedAnalysis(store) }
            if (!enabled && source == GuardianNotificationSource.MESSENGER)
                runCatching { GuardianSafeNotifications.setMessengerDuplicateEnabled(app, false) }
        }
    }

    private fun defaultPhonePackage(context: Context) = runCatching {
        Telephony.Sms.getDefaultSmsPackage(context)
    }.getOrNull()

    internal fun optedInSources(context: Context): Set<GuardianNotificationSource> = buildSet {
        if (prefs(context).getBoolean(MESSENGER_CAPTURE, false)) add(GuardianNotificationSource.MESSENGER)
        val approvedPhonePackage = prefs(context).getString(PHONE_CAPTURE_PACKAGE, null)
        if (approvedPhonePackage != null && approvedPhonePackage == defaultPhonePackage(context)) {
            add(GuardianNotificationSource.PHONE_MESSAGES)
        }
    }

    /** Recheck current source consent for automatic offers from already captured records.
     * Unknown account/profile or possible excluded alias is not admitted. No capture occurs. */
    fun automaticReminderSourceAllowed(context: Context, row: GuardianInboxRow, contacts: List<GuardianContact>): Boolean {
        if (!isEnabled(context) || !GuardianNotificationListener.hasAccess(context)) return false
        val key = row.conversation ?: return false
        val personal = runCatching {
            context.getSystemService(UserManager::class.java)?.getSerialNumberForUser(Process.myUserHandle())
        }.getOrNull()?.takeIf { it >= 0L } ?: return false
        val settings = prefs(context)
        val account = row.captureAccount ?: return false
        // The extra capture lane is deliberately local-only. A transient
        // secondary-source publication can never supply cloud analysis, an
        // automatic Companion action, or a verified notification badge.
        if (guardianSecondaryTransientCapture(account, key.conversation)) return false
        val approvedAccount = when (account) {
            "MAIN_WHATSAPP" -> key.app == GUARDIAN_WHATSAPP && key.profile == personal && includesMain(context)
            "DUAL_MESSENGER" -> key.app == GUARDIAN_WHATSAPP && key.profile != personal && friendsConsentProfile(context) == key.profile
            else -> key.profile == personal && guardianServiceCaptureOptedIn(account, key.app,
                settings.getBoolean(MESSENGER_CAPTURE, false), settings.getString(PHONE_CAPTURE_PACKAGE, null), defaultPhonePackage(context))
        }
        if (!approvedAccount) return false
        val rule = contacts.singleOrNull { it.key == key }
        val excluded = contacts.filter { it.key.app == key.app && it.key.profile == key.profile && (!it.enabled || !it.retain || it.quietCollection) }
        if (excluded.any { it.key.conversation == key.conversation || it.key.conversation in row.whatsUpIdentity?.directAliases.orEmpty() } ||
            (rule == null && excluded.isNotEmpty())) return false
        return rule == null || (rule.enabled && rule.retain && !rule.quietCollection)
    }

    fun setRetention(context: Context, days: Int) {
        require(days in GuardianRetention89.choices)
        generation.incrementAndGet()
        GuardianWhatsUpPause.revoke()
        manage(context, contextPolicyChange = true) { app, store ->
            if (retention(app) != days) revokeScopedAnalysis(store)
            check(commitContextPolicy(app, prefs(app).edit().putInt("retention", days)))
        }
    }

    fun clear(context: Context) {
        generation.incrementAndGet()
        GuardianWhatsUpPause.revoke()
        manage(context, contextPolicyChange = true) { app, store ->
            val grantRetired = commitContextPolicy(app, prefs(app).edit())
            store.clearInboxPreservingTraining(guardianInboxClock(app))
            uk.co.traynor.privategallery.launcher.GuardianSafeNotifications.cancel(app)
            // Clearing the archive must still happen, but never report complete success
            // if persistent context sharing authority could not be retired.
            check(grantRetired)
        }
    }

    /** Reconciliation, explicit capture and compatibility callers retain the archive
     * behavior but cannot manufacture a new foreground Companion arrival. */
    fun record(context: Context, event: GuardianCaptureEvent, monitored: GuardianConversationKey, trace: Long? = null,
        onDurable: ((GuardianDurableNotification) -> Unit)? = null) =
        record(context, event, monitored, trace, liveNotification = false, onDurable = onDurable)

    /** The listener distinguishes actual Android callbacks from its own reads of
     * active notifications. Only the former may bind a new volatile popup lease. */
    fun record(context: Context, event: GuardianCaptureEvent, monitored: GuardianConversationKey, trace: Long?,
        liveNotification: Boolean, onDurable: ((GuardianDurableNotification) -> Unit)? = null) {
        if (uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION) return
        val app = context.applicationContext
        val expected = generation.get()
        val signalCapture = guardianLiveNotificationSignal(liveNotification) {
            uk.co.traynor.privategallery.core.companion.CompanionIncomingSignal.capture(app)
        }
        val signalReceiptEpoch = guardianLiveNotificationSignal(liveNotification) {
            uk.co.traynor.privategallery.core.companion.CompanionIncomingSignal.captureReceiptEpoch(app)
        }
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
                val currentPhonePackage = if (event.captureAccount == GUARDIAN_PHONE_MESSAGES_ACCOUNT)
                    defaultPhonePackage(app) else null
                if (event.captureAccount == GUARDIAN_PHONE_MESSAGES_ACCOUNT && event.app != currentPhonePackage) {
                    captureStage(GuardianCaptureStage.CONSENT)
                    return@execute
                }
                val approvedService = guardianServiceCaptureOptedIn(event.captureAccount, event.app,
                    prefs(app).getBoolean(MESSENGER_CAPTURE, false), prefs(app).getString(PHONE_CAPTURE_PACKAGE, null),
                    currentPhonePackage)
                val serviceOptedIn = approvedService && runCatching {
                    val serial = app.getSystemService(UserManager::class.java)?.getSerialNumberForUser(Process.myUserHandle())
                    serial != null && serial >= 0 && serial == monitored.profile && serial == event.profileSerial
                }.getOrDefault(false)
                val secondaryTransient = guardianSecondaryTransientCapture(event.captureAccount, monitored.conversation)
                val store = GuardianCaptureStore(app)
                val now = guardianInboxClock(app)
                var quietCollection = false
                val result = runCatching {
                    val contacts = store.monitoredContacts()
                    val contact = contacts.singleOrNull { it.key == monitored }
                    val exclusions = contacts.filter {
                        it.key.app == monitored.app && it.key.profile == monitored.profile && (!it.enabled || !it.retain)
                    }
                    // A transient notification key cannot prove it is outside a contact's explicit exclusion.
                    val transientAllowed = guardianTransientCaptureAllowed(event.captureAccount, monitored.conversation,
                        includeAccount, serviceOptedIn, exclusions.isNotEmpty())
                    val aliases = event.captureAliases + event.whatsUpIdentity?.directAliases.orEmpty()
                    val hasAliasExclusion = exclusions.any { it.key.conversation in aliases }
                    // A messaging app can rotate its shortcut or omit Person identity. A
                    // source-wide approval cannot establish that an unlisted thread is unrelated.
                    val allowUnlisted = serviceOptedIn && exclusions.isEmpty()
                    if (!transientAllowed || hasAliasExclusion ||
                        !guardianCaptureAllowed(includeAccount, monitored, contact, allowUnlisted)) {
                        captureStage(GuardianCaptureStage.CONSENT)
                        return@execute
                    }
                    quietCollection = contact?.quietCollection == true
                    val selected = event.copy(
                        sensitivity = contact?.sensitivity ?: event.sensitivity,
                        holdUncertain = contact?.holdUncertain ?: (event.holdUncertain || holdUncertainByDefault(app)),
                    )
                    store.append(selected, days, now.wall, assess = false, clock = now) {
                        val stillDefault = currentPhonePackage == null || currentPhonePackage == defaultPhonePackage(app)
                        val stillFriends = event.captureAccount != "DUAL_MESSENGER" ||
                            GuardianNotificationListener.configuredFriendsSerial(app) == monitored.profile
                        val stillSourceConsent = !secondaryTransient || if (event.captureAccount == "DUAL_MESSENGER")
                            friendsConsentProfile(app) == monitored.profile else
                            GuardianNotificationSource.PHONE_MESSAGES in optedInSources(app)
                        stillDefault && stillFriends && stillSourceConsent && GuardianNotificationListener.hasAccess(app) &&
                            isEnabled(app) && generation.get() == expected
                    }
                }
                val captured = result.getOrNull()
                if (captured != null && (captured.added > 0 || captured.allDurable)) {
                    // Classification may fail independently. A durable row remains Awaiting Analysis.
                    runCatching { store.assessCaptured(event, days, now, classifyWithoutExamples = true) }
                    if (captured.allDurable && !captured.partial && captured.added > 0 && !secondaryTransient) {
                        runCatching { store.considerWhatsUpPause(event, captured.addedIds, days) {
                            generation.get() == expected && isEnabled(app) &&
                                GuardianNotificationListener.hasAccess(app) && includesMain(app)
                        } }
                        // Register the exact volatile marker before scheduling can report a fast outage;
                        // defer its presentation until the independent scheduler admission has settled.
                        fun currentSignal() = generation.get() == expected && !quietCollection &&
                            isEnabled(app) && GuardianNotificationListener.hasAccess(app)
                        runCatching {
                            uk.co.traynor.privategallery.core.companion.CompanionIncomingSignal.prepareOffer(
                                app, signalCapture, captured.addedIds, store, days, guardianInboxClock(app),
                                ::currentSignal)
                        }
                        try {
                            // The scoped automatic lane never shares the legacy Guardian cloud queue.
                            // Exact newly durable IDs may defer locally while locked; remote dispatch runs separately.
                            runCatching {
                                if (!quietCollection) GuardianMessageAnalysisScheduler.offer(app, store, captured.addedIds) {
                                    generation.get() == expected && isEnabled(app) &&
                                        GuardianNotificationListener.hasConnectedAccess(app)
                                }
                            }
                        } finally {
                            runCatching {
                                uk.co.traynor.privategallery.core.companion.CompanionIncomingSignal.persistReceipt(
                                    app, signalReceiptEpoch, captured.addedIds, store, days, guardianInboxClock(app),
                                    ::currentSignal)
                            }
                            runCatching {
                                uk.co.traynor.privategallery.core.companion.CompanionIncomingSignal.finishOffer(
                                    app, signalCapture, ::currentSignal)
                            }
                        }
                    }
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
                    // The additional Messenger notice is eligible only for a newly stored, fully assessed
                    // exact event row. Reprocessing an already archived notification cannot alert again.
                    val messengerDuplicate = if (complete && !captured.partial && event.captureAccount == GUARDIAN_MESSENGER_ACCOUNT)
                        rows.filter { it.id in captured.addedIds && it.partialCapture != true && !it.reviewed &&
                            it.section != GuardianInboxSection.HISTORY }
                            .maxByOrNull { it.time } else null
                    val outcome = GuardianDurableNotification(quietCollection, held, safe, replacement,
                        latest?.assessment, messengerDuplicate)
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
                    optedInSources = optedInSources(app),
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

    private fun manage(context: Context, contextPolicyChange: Boolean = false,
                       change: (Context, GuardianCaptureStore) -> Unit) {
        val app = context.applicationContext
        status.update { it.copy(busy = true) }
        if (contextPolicyChange) contextPolicyPending.incrementAndGet()
        try {
            worker.execute {
                try {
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
                        includesFriends = friendsConsentProfile(app) != null, optedInSources = optedInSources(app))
                } finally {
                    if (contextPolicyChange) contextPolicyPending.decrementAndGet()
                }
            }
        } catch (failure: Throwable) {
            if (contextPolicyChange) contextPolicyPending.decrementAndGet()
            throw failure
        }
    }

    fun retention(context: Context) = prefs(context).getInt("retention", 7)

    private fun prefs(context: Context) = context.getSharedPreferences("nova_guardian_capture", Context.MODE_PRIVATE)
}
