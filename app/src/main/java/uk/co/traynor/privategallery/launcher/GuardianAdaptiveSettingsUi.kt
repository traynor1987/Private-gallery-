package uk.co.traynor.privategallery.launcher

import android.content.SharedPreferences
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.core.guardian.GuardianAdaptiveSettings
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed

/** Listen once per active settings/thread UI, without retaining message data. */
@Composable
internal fun rememberGuardianAdaptiveSettings(): GuardianAdaptiveSettings {
    val context = LocalContext.current
    val prefs = remember(context) { GuardianAdaptiveSettings.preferences(context) }
    var settings by remember(context) { mutableStateOf(GuardianAdaptiveSettings.read(context)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            settings = GuardianAdaptiveSettings.read(context)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        settings = GuardianAdaptiveSettings.read(context)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return settings
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GuardianAdaptiveSettingsCard() {
    val context = LocalContext.current
    val settings = rememberGuardianAdaptiveSettings()
    val permitted = intelligencePrivateAllowed(context)
    var failed by remember { mutableStateOf(false) }
    fun update(value: GuardianAdaptiveSettings) {
        failed = !intelligencePrivateAllowed(context) || !GuardianAdaptiveSettings.save(context, value)
    }
    GuardianCard("Adaptive Sanctuary suggestions") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Suggest a cooldown for recent Main WhatsApp messages", modifier = Modifier.weight(1f))
            Switch(checked = settings.enabled, onCheckedChange = { update(settings.copy(enabled = it)) },
                enabled = permitted, modifier = Modifier.testTag("guardian-adaptive-suggestions"))
        }
        Text("Suggestions only. Nova must be on. No app is blocked, no existing hold is changed, and no cloud request is sent.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Text("Maximum suggested duration", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            GuardianAdaptiveSettings.allowedMaximums.forEach { minutes ->
                FilterChip(selected = settings.maximumMinutes == minutes,
                    onClick = { update(settings.copy(maximumMinutes = minutes)) },
                    enabled = permitted && settings.enabled,
                    label = { Text("${minutes}m") })
            }
        }
        if (failed) Text("The preference could not be saved.", color = MaterialTheme.colorScheme.error)
    }
}
