package uk.co.traynor.privategallery.core.security

import android.content.Context
import android.content.SharedPreferences

/** One app-wide preference. Earlier Vault-specific approvals grant no global permission. */
internal class ScreenPrivacyPreference(context: Context) {
    private val preferences = context.getSharedPreferences("screen-capture-policy", Context.MODE_PRIVATE)

    val isAllowed: Boolean
        get() = !secureWindow(runCatching { preferences.getString(ALLOW_FOREGROUND_CAPTURE, null) }.getOrNull())

    fun setAllowed(allowed: Boolean): Boolean {
        val saved = preferences.edit().putString(ALLOW_FOREGROUND_CAPTURE, allowed.toString()).commit()
        if (saved) return true
        val cleared = preferences.edit().remove(ALLOW_FOREGROUND_CAPTURE).commit()
        return !allowed && cleared
    }

    fun observe(onChanged: () -> Unit): AutoCloseable {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == ALLOW_FOREGROUND_CAPTURE) onChanged()
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        return AutoCloseable { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    companion object {
        private const val ALLOW_FOREGROUND_CAPTURE = "allow-authenticated-foreground-capture"

        fun secureWindow(storedAllowScreenshots: String?): Boolean = storedAllowScreenshots != "true"
    }
}
