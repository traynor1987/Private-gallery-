package uk.co.traynor.privategallery.core.guardian

import android.content.Context
import android.content.SharedPreferences
import android.os.Process
import android.os.UserManager

/** Opt-in for suggestions only; this preference grants no capability to modify protection or dispatch. */
internal data class GuardianAdaptiveSettings(val enabled: Boolean = false, val maximumMinutes: Int = 60) {
    companion object {
        private const val PREFS = "nova-guardian-adaptive-suggestions-v1"
        private const val ENABLED = "enabled"
        private const val MAXIMUM = "maximum_minutes"
        val allowedMaximums = listOf(15, 30, 60, 120)

        fun preferences(context: Context): SharedPreferences =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        fun read(context: Context): GuardianAdaptiveSettings = runCatching {
            val prefs = preferences(context)
            val maximum = prefs.getInt(MAXIMUM, 60)
            if (maximum !in allowedMaximums) GuardianAdaptiveSettings()
            else GuardianAdaptiveSettings(prefs.getBoolean(ENABLED, false), maximum)
        }.getOrDefault(GuardianAdaptiveSettings())

        fun save(context: Context, value: GuardianAdaptiveSettings): Boolean = runCatching {
            if (value.maximumMinutes !in allowedMaximums) return false
            if (read(context) != value) GuardianWhatsUpPause.revoke()
            preferences(context).edit().putBoolean(ENABLED, value.enabled)
                .putInt(MAXIMUM, value.maximumMinutes).commit()
        }.getOrDefault(false)
    }
}

/** Existing durable encrypted local assessment is the only evidence; no message body is requested. */
internal fun GuardianInboxRow.adaptiveRecommendation(
    settings: GuardianAdaptiveSettings, novaEnabled: Boolean, verifiedMainProfile: Long, now: Long,
): AdaptiveGuardianPolicy.Recommendation? =
    AdaptiveGuardianPolicy.recommend(adaptiveInput(settings, novaEnabled, verifiedMainProfile, now))

/** Return typed metadata only, never the incoming message body. */
internal fun GuardianInboxRow.adaptiveInput(
    settings: GuardianAdaptiveSettings, novaEnabled: Boolean, verifiedMainProfile: Long, now: Long,
): AdaptiveGuardianPolicy.Input? {
    val key = conversation ?: return null
    val account = captureAccount ?: return null
    // Only assessed, exact local history version. Older or uncertain assessments never escalate.
    val current = when {
        localModelVersion != 2 || assessment == null -> AdaptiveGuardianPolicy.Assessment.UNASSESSED
        assessment == GuardianAssessment.UNCERTAIN -> AdaptiveGuardianPolicy.Assessment.UNCERTAIN
        assessment == GuardianAssessment.UPSETTING && NovaBrainPattern.THREAT in patterns.orEmpty() ->
            AdaptiveGuardianPolicy.Assessment.THREAT_LIKE
        assessment == GuardianAssessment.UPSETTING && patterns.orEmpty().any {
            it == NovaBrainPattern.INSULT || it == NovaBrainPattern.HOSTILE_COMMAND
        } -> AdaptiveGuardianPolicy.Assessment.HIGH
        assessment == GuardianAssessment.UPSETTING -> AdaptiveGuardianPolicy.Assessment.CAUTION
        else -> AdaptiveGuardianPolicy.Assessment.LOW_CONCERN
    }
    return AdaptiveGuardianPolicy.Input(
        AdaptiveGuardianPolicy.Source(id, key.app, account, key.profile, key.conversation),
        current, novaEnabled, settings.enabled, partialCapture != false,
        // What's Up read marks only clear local unread badges; they are not Guardian review.
        reviewed || ownerLabel != null,
        time, arrivedAt, now, verifiedMainProfile, settings.maximumMinutes,
    )
}

internal fun adaptiveGuardianMainProfile(context: Context): Long = runCatching {
    context.getSystemService(UserManager::class.java)
        ?.getSerialNumberForUser(Process.myUserHandle()) ?: -1L
}.getOrDefault(-1L)
