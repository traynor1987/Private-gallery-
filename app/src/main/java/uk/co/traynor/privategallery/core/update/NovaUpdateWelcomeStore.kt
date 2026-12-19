package uk.co.traynor.privategallery.core.update

import android.content.Context
import uk.co.traynor.privategallery.home2.NOVA_PACKAGE

internal data class NovaInstalledUpdate(val code: Long, val version: String)

/** A welcome is eligible only for the exact installed build recorded by the Android handoff. */
internal class NovaUpdateWelcomeStore(context: Context) {
    private val app = context.applicationContext
    private val preferences = app.getSharedPreferences("private-gallery-settings", Context.MODE_PRIVATE)

    fun recordConfirmed(requested: Long, actual: Long) {
        if (app.packageName != NOVA_PACKAGE || !UpdateInstallPolicy.confirmedWelcome(requested, actual)) return
        if (preferences.getLong(SEEN, 0) >= actual || preferences.getLong(PENDING, 0) == actual) return
        preferences.edit().putLong(PENDING, actual).commit()
    }

    fun current(): NovaInstalledUpdate? {
        if (app.packageName != NOVA_PACKAGE) return null
        val installed = app.packageManager.getPackageInfo(app.packageName, 0)
        val actual = installed.longVersionCode
        recordConfirmed(preferences.getLong("update-install-target", 0), actual)
        return NovaInstalledUpdate(actual, installed.versionName.orEmpty()).takeIf {
            preferences.getLong(PENDING, 0) == actual && preferences.getLong(SEEN, 0) < actual
        }
    }

    fun acknowledge(update: NovaInstalledUpdate): Boolean {
        if (current() != update) return false
        return preferences.edit().putLong(SEEN, update.code).remove(PENDING).commit()
    }

    private companion object {
        const val PENDING = "update-welcome-pending"
        const val SEEN = "update-welcome-seen"
    }
}
