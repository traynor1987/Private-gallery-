package uk.co.traynor.privategallery.launcher

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.util.concurrent.atomic.AtomicBoolean
import uk.co.traynor.privategallery.BuildConfig

/** A device-local opt-in flag, not reminder data or portable launcher-layout state. */
internal object LauncherReminderWidgetPreference {
    private const val FILE = "nova_reminder_home_widget"
    private const val KEY = "enabled"

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean = !BuildConfig.NOVAOS_TEST_EDITION &&
        runCatching { preferences(context).getBoolean(KEY, false) }.getOrDefault(false)

    fun set(context: Context, enabled: Boolean, allowedToEnable: () -> Boolean): Boolean =
        runCatching {
            if (enabled && (BuildConfig.NOVAOS_TEST_EDITION || !allowedToEnable())) false
            else preferences(context).edit().putBoolean(KEY, enabled).commit()
        }.getOrDefault(false)

    @Composable
    fun observe(context: Context): Boolean {
        val prefs = remember(context) { runCatching { preferences(context) }.getOrNull() }
        var enabled by remember(prefs) { mutableStateOf(LauncherReminderWidgetPreference.enabled(context)) }
        DisposableEffect(context, prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == KEY || key == null) enabled = LauncherReminderWidgetPreference.enabled(context)
            }
            prefs?.registerOnSharedPreferenceChangeListener(listener)
            enabled = LauncherReminderWidgetPreference.enabled(context)
            onDispose { prefs?.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        return enabled
    }
}

/** This fixed Nova Home widget has no reminder records, metadata, counts, or mutating actions. */
@Composable
internal fun LauncherReminderHomeWidget(
    allowed: () -> Boolean,
    open: () -> Unit,
) {
    val liveAllowed by rememberUpdatedState(allowed)
    val liveOpen by rememberUpdatedState(open)
    val mounted = remember { AtomicBoolean(false) }
    DisposableEffect(mounted) {
        mounted.set(true)
        onDispose { mounted.set(false) }
    }
    OutlinedButton(
        onClick = {
            LauncherReminderWidgetPolicy.dispatch(
                { mounted.get() && liveAllowed() },
                { liveOpen() },
            )
        },
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            .heightIn(min = 52.dp).testTag("nova-home-reminder-widget"),
        border = BorderStroke(1.dp, Color.White.copy(alpha = .5f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
    ) {
        Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
            Text("Tasks & reminders", style = MaterialTheme.typography.titleSmall)
            Text("Open private Tasks", style = MaterialTheme.typography.bodySmall)
        }
    }
}
