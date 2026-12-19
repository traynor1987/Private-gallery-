package uk.co.traynor.privategallery.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.core.ui.ThemePreference

internal enum class NovaAppearanceStyle(val title: String) {
    PREMIUM("Nova Premium"), CLASSIC("Nova Classic"),
}

/** A missing mode preserves installed launcher schedules and existing space preferences. */
internal data class NovaAppearance(val style: NovaAppearanceStyle, val mode: AppTheme?)

private const val FILE = "nova_system_appearance"
private const val STYLE = "appearance"
private const val MODE = "mode"

private fun Context.novaAppearancePreferences(): SharedPreferences =
    applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

private fun SharedPreferences.appearance() = NovaAppearance(
    if (getString(STYLE, null) == "classic") NovaAppearanceStyle.CLASSIC else NovaAppearanceStyle.PREMIUM,
    getString(MODE, null)?.let(ThemePreference::decode),
)

/** App-owned Android Views use the same preference as the Compose roots. */
internal fun readNovaAppearance(context: Context): NovaAppearance =
    context.novaAppearancePreferences().appearance()

@Composable
private fun rememberNovaAppearancePreferences(): SharedPreferences {
    // Workspace content can replace LocalContext with a revocable SpaceContext.
    // The Compose host owns the shared appearance, independent of vault lifetime.
    val hostContext = LocalView.current.context
    return remember(hostContext) { hostContext.novaAppearancePreferences() }
}

@Composable
internal fun currentNovaAppearance(): NovaAppearance {
    val preferences = rememberNovaAppearancePreferences()
    var appearance by remember(preferences) { mutableStateOf(preferences.appearance()) }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == null || key == STYLE || key == MODE) appearance = prefs.appearance()
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        appearance = preferences.appearance()
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return appearance
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NovaAppearanceSettings(premiumToneCards: Boolean = false) {
    val prefs = rememberNovaAppearancePreferences()
    val selection = currentNovaAppearance()
    val colors = MaterialTheme.colorScheme
    Text("System appearance", style = MaterialTheme.typography.titleMedium)
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NovaAppearanceStyle.entries.forEach { style ->
            val selected = selection.style == style
            val preview = novaColorScheme(style,
                colors.surface.luminance() < .35f)
            Surface(
                modifier = Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) {
                    prefs.edit().putString(STYLE, if (style == NovaAppearanceStyle.CLASSIC) "classic" else "premium").apply()
                },
                shape = MaterialTheme.shapes.medium,
                color = colors.surfaceContainer,
                border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant),
            ) {
                Row(Modifier.fillMaxWidth().novaPanel(emphasis = selected, shape = MaterialTheme.shapes.medium).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.size(width = 56.dp, height = 48.dp).background(
                        Brush.verticalGradient(listOf(preview.surfaceContainerHigh, preview.background)),
                        MaterialTheme.shapes.small,
                    ).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.fillMaxWidth(.65f).height(4.dp).background(preview.primary))
                        repeat(2) { Box(Modifier.fillMaxWidth().height(8.dp).background(preview.surfaceContainer)) }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(style.title, style = MaterialTheme.typography.titleMedium)
                        if (LocalNovaPremium.current) Text(
                            if (style == NovaAppearanceStyle.PREMIUM) "Layered surfaces and illuminated accents" else "Original NovaOS appearance",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    RadioButton(selected, onClick = null)
                }
            }
        }
    }
    if (premiumToneCards) {
        Text("System-wide colour mode", style = MaterialTheme.typography.titleMedium)
        uk.co.traynor.privategallery.home2.WorkspaceToneChoices(
            selection.mode?.let { uk.co.traynor.privategallery.home2.PrivateWorkspaceTone.valueOf(it.name) },
            enabled = true, tagPrefix = "system-tone",
        ) { tone -> prefs.edit().putString(MODE, ThemePreference.encode(AppTheme.valueOf(tone.name))).apply() }
    } else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppTheme.entries.forEach { mode ->
            FilterChip(
                selected = selection.mode == mode,
                onClick = { prefs.edit().putString(MODE, ThemePreference.encode(mode)).apply() },
                label = { Text(when (mode) {
                    AppTheme.SYSTEM -> "Follow system"
                    AppTheme.LIGHT -> "Light"
                    AppTheme.DARK -> "Dark"
                }) },
            )
        }
    }
}
