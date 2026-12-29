package uk.co.traynor.privategallery.core.guardian

import android.content.Context
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisScope
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.AssistantProviderSelection
import java.security.MessageDigest
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy

/** One-shot in-process What's Up pause with optional exact Nova Launcher personal launch gate.
 * Default is scoped; a separately reviewed exact preset may start launcher-only Sanctuary.
 * Never changes DND or other profiles or alters an archive hold. */
internal object GuardianWhatsUpPause {
    private const val ARM_MILLIS = 4L * 60 * 60 * 1000
    internal data class Snapshot(val profile: Long, val expires: Long, val active: Boolean, val armedWall: Long, val restrictNovaLaunch: Boolean = false, val quietNovaNotices: Boolean = false, val consentId: Long = 0L, val automaticSanctuary: Boolean = false, val aiVerifiedSanctuary: Boolean = false) {
        internal fun armedElapsed() = expires - ARM_MILLIS
        fun blocks(row: GuardianInboxRow, now: Long = SystemClock.elapsedRealtime()): Boolean =
            active && now < expires && AdaptiveGuardianAutomationConsent.isVerifiedMainRow(
                profile, row.conversation?.app, row.captureAccount, row.conversation?.profile ?: -1L)
        fun blocksNovaLaunch(currentProfile: Long, packageName: String, resolvedPersonalTarget: Boolean,
            now: Long = SystemClock.elapsedRealtime()): Boolean =
            active && restrictNovaLaunch && now < expires &&
                AdaptiveGuardianAutomationConsent.isVerifiedPersonalNovaTarget(
                    profile, currentProfile, packageName, resolvedPersonalTarget)
        fun quietNotice(row: GuardianInboxRow, now: Long = SystemClock.elapsedRealtime()): Boolean =
            quietNovaNotices && blocks(row, now)
        override fun toString() = "GuardianWhatsUpPause(redacted)"
    }
    private val mutable = MutableStateFlow<Snapshot?>(null)
    val state = mutable.asStateFlow()
    private var lastConsentId = 0L
    private var grant: AdaptiveGuardianAutomationConsent.Grant? = null
    private var approvedSettings: GuardianAdaptiveSettings? = null
    private var approvedSanctuary: uk.co.traynor.privategallery.core.sanctuary.GuardianSanctuaryReview? = null
    private var aiScope: AutomaticMessageAnalysisScope? = null
    private var aiChoice: AssistantProviderChoice? = null
    private var aiGrant: AdaptiveSanctuaryDecision112.Grant? = null
    private val expiryHandler by lazy { Handler(Looper.getMainLooper()) }
    private var expiryTask: Runnable? = null

    /** Signal a live launcher when a process-local pause expires, even off the What's Up screen. */
    @Synchronized private fun scheduleExpiry(context: Context, state: Snapshot) {
        expiryTask?.let(expiryHandler::removeCallbacks)
        val app = context.applicationContext
        val task = Runnable {
            synchronized(this) {
                if (mutable.value == state) current(app)?.let { scheduleExpiry(app, it) }
            }
        }
        expiryTask = task
        expiryHandler.postDelayed(task, (state.expires - SystemClock.elapsedRealtime()).coerceAtLeast(1L))
    }

    private fun hasAccess(context: Context): Boolean = runCatching {
        !BuildConfig.NOVAOS_TEST_EDITION &&
            uk.co.traynor.privategallery.novaos2.LauncherEnvironment.current(context)==uk.co.traynor.privategallery.novaos2.LauncherEnvironment.NORMAL && GuardianCapture.isEnabled(context) &&
            GuardianNotificationListener.hasConnectedAccess(context) && GuardianCapture.includesMain(context) &&
            GuardianAdaptiveSettings.read(context).enabled &&
            uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.get(context).current.value == null
    }.getOrDefault(false)

    @Synchronized fun canArm(context: Context): Boolean = hasAccess(context) && adaptiveGuardianMainProfile(context) >= 0L

    /** The authenticated UI must bind the explicit choice to the settings it displayed. */
    @Synchronized fun armReviewed(context: Context, expectedSettings: GuardianAdaptiveSettings,
        restrictNovaLaunch: Boolean, quietNovaNotices: Boolean, mayReview: () -> Boolean): Boolean =
        arm(context, true, restrictNovaLaunch, quietNovaNotices, expectedSettings, mayReview = mayReview)

    /** Different, explicitly confirmed authority from a Main-only pause. */
    @Synchronized fun armSanctuaryReviewed(context:Context, expectedSettings:GuardianAdaptiveSettings,
        expectedPreset:uk.co.traynor.privategallery.core.sanctuary.GuardianSanctuaryReview,mayReview:()->Boolean):Boolean =
        arm(context,true,expectedSettings=expectedSettings,mayReview=mayReview,automaticPreset=expectedPreset)

    /** Called only by the authenticated capture-store consent boundary; does not send AI data.
     * No persistent consent; old local suggestion grants cannot acquire this new authority. */
    @Synchronized internal fun armAiReviewed(context: Context, expectedSettings: GuardianAdaptiveSettings,
        expectedPreset: uk.co.traynor.privategallery.core.sanctuary.GuardianSanctuaryReview,
        scope: AutomaticMessageAnalysisScope, choice: AssistantProviderChoice, mayReview: () -> Boolean): Boolean {
        if (!GuardianMessageAnalysisScheduler.allowed(context) || !scope.allowsProvider(choice, System.currentTimeMillis()) ||
            AssistantProviderSelection(context).choice() != choice || !mayReview()) return false
        if (!arm(context, true, expectedSettings = expectedSettings, automaticPreset = expectedPreset,
                mayReview = mayReview)) return false
        val snapshot = mutable.value ?: return false
        // Exact immutable review, selected-provider reservation scope, and current owner authorization
        // are independently rechecked; the digest is never displayed or persisted.
        val digest = MessageDigest.getInstance("SHA-256").digest(
            (snapshot.profile.toString() + "|" + snapshot.consentId + "|" + scope.id + "|" +
                expectedSettings.toString() + "|" + expectedPreset.toString()).encodeToByteArray()
        ).joinToString("") { "%02x".format(it.toInt() and 255) }
        val minutes = expectedSettings.maximumMinutes.coerceAtMost(30)
        aiScope = scope
        aiChoice = choice
        aiGrant = AdaptiveSanctuaryDecision112.Grant(true, digest, minutes, minutes, 1, 0, 2)
        // This lane is deliberately single-use. No extension or DND permission is inferred.
        val approved = snapshot.copy(aiVerifiedSanctuary = true)
        mutable.value = approved
        scheduleExpiry(context, approved)
        return true
    }

    @Synchronized internal fun aiSnapshot(context: Context, scope: AutomaticMessageAnalysisScope,
        choice: AssistantProviderChoice): Snapshot? {
        val snapshot = current(context)?.takeIf { it.aiVerifiedSanctuary && !it.active } ?: return null
        if (aiScope != scope || aiChoice != choice) {
            revoke()
            return null
        }
        return snapshot
    }

    /** Caller holds the archive lock and supplies exact saved, fresh, eligible, deduplicated
     * observations only. Every source remains within the original analysis grant. */
    @Synchronized internal fun activateAiReviewed(context: Context, approved: Snapshot,
        scope: AutomaticMessageAnalysisScope, choice: AssistantProviderChoice,
        evidence: AdaptiveSanctuaryDecision112.Evidence, recent: List<AdaptiveSanctuaryDecision112.Evidence>,
        mayCommit: () -> Boolean): Boolean {
        val settings = approvedSettings ?: return false
        val preset = approvedSanctuary ?: return false
        val model = aiGrant ?: return false
        fun authorized() = runCatching {
            aiSnapshot(context, scope, choice) == approved && approvedSettings == settings &&
                approvedSanctuary == preset && GuardianMessageAnalysisScheduler.allowed(context) &&
                scope.allowsProvider(choice, System.currentTimeMillis()) && mayCommit()
        }.getOrDefault(false)
        if (!authorized()) return false
        val elapsed = SystemClock.elapsedRealtime()
        val decision = AdaptiveSanctuaryDecision112.decide(model, model.profileDigest(), true, false,
            elapsed, null, evidence, recent, emptySet(), true)
        if (decision.kind() != AdaptiveSanctuaryDecision112.Decision.START) return false
        // Single session only; the arm cannot reopen after a failed or interrupted commit.
        return try {
            val why = if (evidence.severity() == AdaptiveSanctuaryDecision112.Severity.THREAT_LIKE)
                uk.co.traynor.privategallery.core.sanctuary.AdaptiveSanctuaryReason.THREAT_LIKE
            else uk.co.traynor.privategallery.core.sanctuary.AdaptiveSanctuaryReason.REPEATED_CONCERN
            uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.get(context)
                .startGuardianReviewed(preset, model.initialMinutes(), ::authorized, why)
        } finally {
            revoke()
        }
    }

    @Synchronized fun arm(context: Context, ownerConfirmed: Boolean, restrictNovaLaunch: Boolean = false,
        quietNovaNotices: Boolean = false, expectedSettings: GuardianAdaptiveSettings? = null,
        automaticPreset:uk.co.traynor.privategallery.core.sanctuary.GuardianSanctuaryReview?=null,
        mayReview: () -> Boolean = { true }): Boolean {
        fun reviewCurrent() = runCatching { mayReview() }.getOrDefault(false)
        if (!ownerConfirmed || !reviewCurrent() || !canArm(context) || current(context) != null) return false
        val settings = GuardianAdaptiveSettings.read(context)
        if (expectedSettings != null && expectedSettings != settings) return false
        if(automaticPreset!=null&&(restrictNovaLaunch||quietNovaNotices||!sameSanctuaryReview(context,automaticPreset)))return false
        val profile = adaptiveGuardianMainProfile(context)
        val now = SystemClock.elapsedRealtime()
        val armed = AdaptiveGuardianAutomationConsent.arm(
            when {
                automaticPreset!=null -> AdaptiveGuardianAutomationConsent.Scope.ADAPTIVE_SANCTUARY
                restrictNovaLaunch && quietNovaNotices -> AdaptiveGuardianAutomationConsent.Scope.WHATS_UP_ROWS_LAUNCH_AND_QUIET_NOVA_NOTICES
                restrictNovaLaunch -> AdaptiveGuardianAutomationConsent.Scope.WHATS_UP_ROWS_AND_NOVA_MAIN_LAUNCH
                quietNovaNotices -> AdaptiveGuardianAutomationConsent.Scope.WHATS_UP_ROWS_AND_QUIET_NOVA_NOTICES
                else -> AdaptiveGuardianAutomationConsent.Scope.WHATS_UP_MAIN_ROWS_ONLY
            },
            profile, settings.maximumMinutes.coerceAtMost(60), now, ARM_MILLIS,
            ownerConfirmed, hasAccess(context), true,
        ) ?: return false
        // Recheck the live owner and exact preference before publishing any grant.
        if (!reviewCurrent() || !hasAccess(context) || GuardianAdaptiveSettings.read(context) != settings ||
            adaptiveGuardianMainProfile(context) != profile || (automaticPreset!=null&&!sameSanctuaryReview(context,automaticPreset)) || lastConsentId == Long.MAX_VALUE) {
            AdaptiveGuardianAutomationConsent.revoke(armed)
            return false
        }
        approvedSettings = settings
        approvedSanctuary = automaticPreset
        aiScope = null
        aiChoice = null
        aiGrant = null
        grant = armed
        val snapshot = Snapshot(profile, now + ARM_MILLIS, false, System.currentTimeMillis(),
            restrictNovaLaunch, quietNovaNotices, ++lastConsentId, automaticPreset!=null)
        mutable.value = snapshot
        scheduleExpiry(context, snapshot)
        return true
    }

    private fun sameSanctuaryReview(context:Context,expected:uk.co.traynor.privategallery.core.sanctuary.GuardianSanctuaryReview):Boolean =
        runCatching {uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.get(context)
            .guardianSanctuaryReview()==expected}.getOrDefault(false)

    @Synchronized fun current(context: Context): Snapshot? {
        val snapshot = mutable.value ?: return null
        if (!hasAccess(context) || SystemClock.elapsedRealtime() >= snapshot.expires ||
            adaptiveGuardianMainProfile(context) != snapshot.profile ||
            approvedSettings != GuardianAdaptiveSettings.read(context) ||
            approvedSanctuary?.let{!sameSanctuaryReview(context,it)}==true ||
            (snapshot.aiVerifiedSanctuary && (!GuardianMessageAnalysisScheduler.allowed(context) ||
                aiChoice != AssistantProviderSelection(context).choice() ||
                aiChoice?.let { choice -> aiScope?.allowsProvider(choice, System.currentTimeMillis()) } != true))) {
            revoke()
            return null
        }
        return snapshot
    }

    /** Immediate one-shot display pause, separate from an armed future-message automation.
     * The encrypted archive holds its lock and verifies the current row/consumed owner permit.
     * This never changes DND, launch policy, existing holds or any automatic consent. */
    @Synchronized fun startMainRowsReviewed(
        context: Context, expectedSettings: GuardianAdaptiveSettings,
        recommendation: AdaptiveGuardianPolicy.Recommendation,
        permit: AdaptiveGuardianActionPolicy.Permit, mayCommit: () -> Boolean,
    ): Boolean {
        if (current(context) != null || lastConsentId == Long.MAX_VALUE) return false
        val profile = adaptiveGuardianMainProfile(context)
        val minutes = AdaptiveGuardianActionPolicy.immediateMainPauseMinutes(recommendation)
        if (profile < 0L || minutes <= 0 || minutes > expectedSettings.maximumMinutes ||
            !AdaptiveGuardianAutomationConsent.isVerifiedMainRow(profile, recommendation.source().app(),
                recommendation.source().account(), recommendation.source().profile())) return false
        fun authorized(): Boolean = runCatching {
            hasAccess(context) && adaptiveGuardianMainProfile(context) == profile &&
                GuardianAdaptiveSettings.read(context) == expectedSettings &&
                mayCommit() && AdaptiveGuardianActionPolicy.validAtCommit(
                    permit, recommendation, AdaptiveGuardianActionPolicy.Action.PAUSE_VERIFIED_MAIN_ROWS,
                    true, SystemClock.elapsedRealtime())
        }.getOrDefault(false)
        val duration = minutes * 60_000L
        if (!authorized()) return false
        val now = SystemClock.elapsedRealtime()
        if (now < 0L || now > Long.MAX_VALUE - duration || !authorized()) return false
        // No existing active/armed grant is replaced. The live scope is only the verified
        // personal Main archive display and has the same monotonic expiry and cancellation.
        approvedSettings = expectedSettings
        approvedSanctuary = null
        grant = null
        val active = Snapshot(profile, now + duration, true, System.currentTimeMillis(),
            consentId = ++lastConsentId)
        mutable.value = active
        scheduleExpiry(context, active)
        return true
    }

    /** Called while the capture archive is locked, after fresh local assessment of a new durable row. */
    @Synchronized fun activate(context: Context, row: GuardianInboxRow, mayCommit: () -> Boolean): Boolean {
        val snapshot = current(context)?.takeUnless { it.active || it.aiVerifiedSanctuary } ?: return false
        if (row.arrivedAt < snapshot.armedWall || row.time < snapshot.armedWall) return false
        val permit = grant ?: return false
        val settings = approvedSettings ?: return false
        fun authorized() = runCatching { mayCommit() && hasAccess(context) &&
            adaptiveGuardianMainProfile(context) == snapshot.profile &&
            GuardianAdaptiveSettings.read(context) == settings &&
            (approvedSanctuary?.let{sameSanctuaryReview(context,it)} ?: !snapshot.automaticSanctuary) }.getOrDefault(false)
        fun input() = row.adaptiveInput(settings.copy(maximumMinutes = settings.maximumMinutes.coerceAtMost(60)),
            true, snapshot.profile, System.currentTimeMillis())
        val claimAuthorized = authorized()
        val claimTime = SystemClock.elapsedRealtime()
        val accepted = AdaptiveGuardianAutomationConsent.claim(permit, input(), claimTime,
            claimAuthorized, true, true)
        if (!accepted) {
            if (!claimAuthorized || claimTime >= snapshot.expires || !authorized() || current(context) == null) revoke()
            return false
        }
        try {
            val result = AdaptiveGuardianPolicy.recommend(input()) ?: return false
            if (!AdaptiveGuardianAutomationConsent.validAtCommit(permit, input(), SystemClock.elapsedRealtime(),
                    authorized(), true, true) || !authorized()) return false
            if(snapshot.automaticSanctuary){
                val expected=approvedSanctuary?:return false
                if(!authorized())return false
                return uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.get(context)
                    .startGuardianReviewed(expected,result.minutes().coerceAtMost(60)){
                        AdaptiveGuardianAutomationConsent.validAtCommit(permit,input(),SystemClock.elapsedRealtime(),
                            authorized(),true,true)&&authorized()
                    }
            }
            val active = Snapshot(snapshot.profile, SystemClock.elapsedRealtime() + result.minutes() * 60_000L,
                true, snapshot.armedWall, snapshot.restrictNovaLaunch, snapshot.quietNovaNotices, snapshot.consentId)
            mutable.value = active
            scheduleExpiry(context, active)
            if (snapshot.restrictNovaLaunch) SanctuaryLauncherPolicy.signalPolicyChange()
            return true
        } finally {
            AdaptiveGuardianAutomationConsent.revoke(permit)
            grant = null
            if (mutable.value?.active != true) revoke()
        }
    }

    /** A successful explicit manual session always supersedes automatic consent.
     * The manual store acquires its own lock inside this boundary, never the reverse.
     * A failed manual start must not consume a valid one-shot permission. */
    @Synchronized internal fun withManualSanctuaryStart(start: () -> Boolean): Boolean {
        val started = start()
        if (started) revoke()
        return started
    }

    /** A stale UI action may cancel its original grant after activation, never a later grant. */
    @Synchronized fun revokeReviewed(context: Context, displayed: Snapshot, mayReview: () -> Boolean): Boolean {
        if (!runCatching { mayReview() }.getOrDefault(false)) return false
        val live = current(context) ?: return false
        if (displayed.consentId <= 0L || live.consentId != displayed.consentId ||
            !runCatching { mayReview() }.getOrDefault(false)) return false
        revoke()
        return true
    }

    @Synchronized internal fun disarmAiReview() {
        if (mutable.value?.aiVerifiedSanctuary == true) revoke()
    }

    @Synchronized fun revoke() {
        expiryTask?.let(expiryHandler::removeCallbacks)
        expiryTask = null
        AdaptiveGuardianAutomationConsent.revoke(grant)
        grant = null
        approvedSettings = null
        approvedSanctuary = null
        aiScope = null
        aiChoice = null
        aiGrant = null
        val changedLauncherPolicy = mutable.value?.let { it.active && it.restrictNovaLaunch } == true
        mutable.value = null
        if (changedLauncherPolicy) SanctuaryLauncherPolicy.signalPolicyChange()
    }

    fun blocks(context: Context, row: GuardianInboxRow): Boolean = current(context)?.blocks(row) == true

    fun quietNovaNotice(context: Context, row: GuardianInboxRow): Boolean = current(context)?.quietNotice(row) == true

    /** Final Nova-owned notification dispatch boundary. No archive access while this lock is held. */
    @Synchronized fun <T> withNovaNoticePolicy(context: Context, row: GuardianInboxRow, post: (Boolean) -> T): T =
        post(quietNovaNotice(context, row))

    /**
     * Commit boundary for a resolved Nova Launcher target. A capture worker cannot activate
     * a new pause between the permission check and the Android launch request. Friends and
     * unrelated packages never take this lock. The callback must not re-enter capture storage.
     */
    fun <T> withNovaLaunchPolicy(context: Context, packageName: String, resolvedPersonalTarget: Boolean,
        launch: () -> T): T {
        if (!resolvedPersonalTarget || packageName != GUARDIAN_WHATSAPP) return launch()
        return synchronized(this) {
            check(!blocksNovaLaunch(context, packageName, true)) { "Guardian Main launch paused" }
            launch()
        }
    }

    /** Use only after validating a concrete personal component or personal shortcut target. */
    fun blocksNovaLaunch(context: Context, packageName: String, resolvedPersonalTarget: Boolean): Boolean {
        if (!resolvedPersonalTarget || packageName != GUARDIAN_WHATSAPP) return false
        return current(context)?.blocksNovaLaunch(adaptiveGuardianMainProfile(context), packageName, true) == true
    }
}


