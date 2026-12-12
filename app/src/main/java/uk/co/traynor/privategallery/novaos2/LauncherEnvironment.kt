package uk.co.traynor.privategallery.novaos2

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** Only the selected Home surface persists here. Launcher layouts and encrypted shift data stay separate. */
internal enum class LauncherEnvironment {
    NORMAL, DRIVING, DESKTOP;

    fun activate(context: Context) = preferences(context).edit().putString(KEY, name).apply()

    companion object {
        private const val KEY = "environment"
        private fun preferences(context: Context) =
            context.applicationContext.getSharedPreferences("nova_launcher_environment", Context.MODE_PRIVATE)

        fun current(context: Context): LauncherEnvironment {
            val selected = preferences(context).getString(KEY, null)
            return entries.firstOrNull { it.name == selected } ?: NORMAL
        }

        @Composable
        fun observe(context: Context): LauncherEnvironment {
            var environment by remember(context) { mutableStateOf(current(context)) }
            DisposableEffect(context) {
                val store = preferences(context)
                val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                    environment = current(context)
                }
                store.registerOnSharedPreferenceChangeListener(listener)
                environment = current(context)
                onDispose { store.unregisterOnSharedPreferenceChangeListener(listener) }
            }
            return environment
        }
    }
}
