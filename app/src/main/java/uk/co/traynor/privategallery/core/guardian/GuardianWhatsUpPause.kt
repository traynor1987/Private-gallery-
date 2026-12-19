package uk.co.traynor.privategallery.core.guardian

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import uk.co.traynor.privategallery.BuildConfig

/** One-shot in-process, display-only What's Up pause; never starts Sanctuary, alters an archive
 * hold, silences notifications, changes Android app access or affects another profile. */
internal object GuardianWhatsUpPause {
    private const val ARM_MILLIS = 4L * 60 * 60 * 1000
    internal data class Snapshot(val profile: Long, val expires: Long, val active: Boolean, val armedWall: Long) {
        fun blocks(row: GuardianInboxRow, now: Long = SystemClock.elapsedRealtime()): Boolean =
            active && now < expires && AdaptiveGuardianAutomationConsent.isVerifiedMainRow(
                profile, row.conversation?.app, row.captureAccount, row.conversation?.profile ?: -1L)
        override fun toString() = "GuardianWhatsUpPause(redacted)"
    }
    private val mutable = MutableStateFlow<Snapshot?>(null)
    val state = mutable.asStateFlow()
    private var grant: AdaptiveGuardianAutomationConsent.Grant? = null
    private var approvedSettings: GuardianAdaptiveSettings? = null

    private fun hasAccess(context: Context): Boolean = runCatching {
        !BuildConfig.NOVAOS_TEST_EDITION && GuardianCapture.isEnabled(context) &&
            GuardianNotificationListener.hasAccess(context) && GuardianCapture.includesMain(context) &&
            GuardianAdaptiveSettings.read(context).enabled &&
            uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.get(context).current.value == null
    }.getOrDefault(false)

    @Synchronized fun canArm(context: Context): Boolean = hasAccess(context) && adaptiveGuardianMainProfile(context) >= 0L

    @Synchronized fun arm(context: Context, ownerConfirmed: Boolean): Boolean {
        if (!ownerConfirmed || !canArm(context) || current(context) != null) return false
        val settings = GuardianAdaptiveSettings.read(context)
        val profile = adaptiveGuardianMainProfile(context)
        val now = SystemClock.elapsedRealtime()
        val armed = AdaptiveGuardianAutomationConsent.arm(
            AdaptiveGuardianAutomationConsent.Scope.WHATS_UP_MAIN_ROWS_ONLY,
            profile, settings.maximumMinutes.coerceAtMost(60), now, ARM_MILLIS,
            ownerConfirmed, hasAccess(context), true,
        ) ?: return false
        approvedSettings = settings
        grant = armed
        mutable.value = Snapshot(profile, now + ARM_MILLIS, false, System.currentTimeMillis())
        return true
    }

    @Synchronized fun current(context: Context): Snapshot? {
        val snapshot = mutable.value ?: return null
        if (!hasAccess(context) || SystemClock.elapsedRealtime() >= snapshot.expires ||
            adaptiveGuardianMainProfile(context) != snapshot.profile ||
            approvedSettings != GuardianAdaptiveSettings.read(context)) {
            revoke()
            return null
        }
        return snapshot
    }

    /** Called while the capture archive is locked, after fresh local assessment of a new durable row. */
    @Synchronized fun activate(context: Context, row: GuardianInboxRow, mayCommit: () -> Boolean): Boolean {
        val snapshot = current(context)?.takeUnless { it.active } ?: return false
        if (row.arrivedAt < snapshot.armedWall || row.time < snapshot.armedWall) return false
        val permit = grant ?: return false
        val settings = approvedSettings ?: return false
        fun authorized() = runCatching { mayCommit() && hasAccess(context) &&
            adaptiveGuardianMainProfile(context) == snapshot.profile &&
            GuardianAdaptiveSettings.read(context) == settings }.getOrDefault(false)
        fun input() = row.adaptiveInput(settings.copy(maximumMinutes = settings.maximumMinutes.coerceAtMost(60)),
            true, snapshot.profile, System.currentTimeMillis())
        val accepted = AdaptiveGuardianAutomationConsent.claim(permit, input(), SystemClock.elapsedRealtime(),
            authorized(), true, true)
        if (!accepted) return false
        try {
            val result = AdaptiveGuardianPolicy.recommend(input()) ?: return false
            if (!AdaptiveGuardianAutomationConsent.validAtCommit(permit, input(), SystemClock.elapsedRealtime(),
                    authorized(), true, true) || !authorized()) return false
            mutable.value = Snapshot(snapshot.profile, SystemClock.elapsedRealtime() + result.minutes() * 60_000L, true, snapshot.armedWall)
            return true
        } finally {
            AdaptiveGuardianAutomationConsent.revoke(permit)
            grant = null
            if (mutable.value?.active != true) revoke()
        }
    }

    @Synchronized fun revoke() {
        AdaptiveGuardianAutomationConsent.revoke(grant)
        grant = null
        approvedSettings = null
        mutable.value = null
    }

    fun blocks(context: Context, row: GuardianInboxRow): Boolean = current(context)?.blocks(row) == true
}
