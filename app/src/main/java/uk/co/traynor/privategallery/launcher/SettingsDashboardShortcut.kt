package uk.co.traynor.privategallery.launcher

import android.os.SystemClock

internal enum class SettingsDashboardTarget { COMPANION, NOTIFICATIONS }

/** Navigation only, never an authentication token or authority grant. */
internal object SettingsDashboardShortcut {
    private var pending: Pair<SettingsDashboardTarget, Long>? = null
    @Synchronized fun request(target: SettingsDashboardTarget) {
        pending = target to SystemClock.elapsedRealtime()
    }
    @Synchronized fun take(): SettingsDashboardTarget? {
        val result = pending
        pending = null
        return result?.takeIf { SystemClock.elapsedRealtime() - it.second in 0..10_000L }?.first
    }
    @Synchronized fun clear() { pending = null }
}
