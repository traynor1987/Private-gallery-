package uk.co.traynor.privategallery.novaos2

import uk.co.traynor.privategallery.ui.NovaCompactCard
import uk.co.traynor.privategallery.ui.NovaCompactSection
import uk.co.traynor.privategallery.ui.NovaCompactRow
import uk.co.traynor.privategallery.ui.NovaCompactDivider
import androidx.compose.material.icons.filled.Search

import uk.co.traynor.privategallery.ui.novaPanel
import uk.co.traynor.privategallery.ui.novaScene
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.editor.AiCredentialStore
import uk.co.traynor.privategallery.core.home2.NovaCoreApp
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.Decision
import uk.co.traynor.privategallery.launcher.LauncherApp
import uk.co.traynor.privategallery.launcher.LauncherBuiltIn
import uk.co.traynor.privategallery.launcher.novaNotificationSwipe
import uk.co.traynor.privategallery.launcher.LauncherUiActions
import uk.co.traynor.privategallery.launcher.NovaLauncherState
import uk.co.traynor.privategallery.launcher.forLauncherApp
import uk.co.traynor.privategallery.novaos2.desktop.DesktopPlacement

internal enum class NovaSystemId { DISCOVER, THEMES, WORKING, CONTROL, NOTIFICATIONS, LOCK, DESKTOP, HEALTH, PRIVACY, UTILITIES, ACCESS }

private val systemPanels = setOf(
    Settings.Panel.ACTION_INTERNET_CONNECTIVITY, Settings.Panel.ACTION_VOLUME,
    Settings.ACTION_SETTINGS, Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_SOUND_SETTINGS,
    Settings.ACTION_DISPLAY_SETTINGS, Settings.ACTION_SECURITY_SETTINGS, Settings.ACTION_PRIVACY_SETTINGS,
    Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, Settings.ACTION_ACCESSIBILITY_SETTINGS,
    Settings.ACTION_LOCATION_SOURCE_SETTINGS, Settings.ACTION_VPN_SETTINGS, Settings.ACTION_USAGE_ACCESS_SETTINGS,
    Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS,
)

internal fun novaSystemSettingsIntent(context: Context, action: String): Intent? = when (action) {
    Settings.ACTION_APPLICATION_DETAILS_SETTINGS -> Intent(action, Uri.fromParts("package", context.packageName, null))
    Settings.ACTION_APP_NOTIFICATION_SETTINGS -> Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    in systemPanels -> Intent(action)
    else -> null
}

internal class NovaSystemFeature(
    val id: NovaSystemId,
    val title: String,
    val description: String,
    val content: @Composable (NovaSystemHost) -> Unit,
)

/** Platform actions remain on the existing Home activity and recheck the foreground boundary. */
internal class LauncherNovaSystemsActions(
    val foregroundAllowed: () -> Boolean,
    val launch: (LauncherApp) -> Boolean,
    val openCoreApp: (NovaCoreApp) -> Boolean,
    val openSystemSettings: (String) -> Boolean,
    val openUpdates: () -> Boolean,
    val launchPlaced: (LauncherApp, DesktopPlacement) -> Boolean = { _, _ -> false },
)

internal class NovaSystemHost(
    val state: NovaLauncherState,
    val apps: List<LauncherApp>,
    val decisions: Map<String, Decision>,
    val actions: LauncherUiActions,
    val wide: Boolean,
    val available: Set<NovaSystemId>,
    val onBack: () -> Unit,
    val open: (NovaSystemId) -> Boolean,
    private val platform: LauncherNovaSystemsActions,
    val enterEnvironment: ((LauncherEnvironment) -> Unit)? = null,
    val armLens: (() -> Unit)? = null,
) {
    val foregroundAllowed: () -> Boolean = platform.foregroundAllowed
    fun launch(app: LauncherApp) = foregroundAllowed() && app in apps && platform.launch(app)
    fun launchPlaced(app: LauncherApp, placement: DesktopPlacement) =
        foregroundAllowed() && app in apps && platform.launchPlaced(app, placement)
    fun openCoreApp(app: NovaCoreApp) = foregroundAllowed() && platform.openCoreApp(app)
    fun openSystemSettings(action: String) = foregroundAllowed() && platform.openSystemSettings(action)
    fun openUpdates() = foregroundAllowed() && platform.openUpdates()
}

/** Small device settings reuse the established atomic, Keystore-backed, authenticated file store. */
internal class NovaSystemConfig(context: Context, key: String) {
    private val credentials = AiCredentialStore(context.applicationContext)
    private val id = "novaos2-$key".also { require(KEY.matches(key)) }

    fun read(): String? = synchronized(gate) {
        val contents = credentials.read(id) ?: return@synchronized null
        try { contents.decodeToString(throwOnInvalidSequence = true) } finally { contents.fill(0) }
    }

    fun write(value: String) = synchronized(gate) {
        val contents = value.encodeToByteArray()
        try { credentials.save(id, contents) } finally { contents.fill(0) }
    }

    fun clear() = synchronized(gate) { credentials.clear(id) }

    private companion object {
        val KEY = Regex("[a-z0-9-]{1,48}")
        val gate = Any()
    }
}

@Composable
internal fun NovaSystemsPanel(features: List<NovaSystemFeature>, selected: NovaSystemId?, host: NovaSystemHost) {
    val current = features.firstOrNull { it.id == selected }
    var search by rememberSaveable { mutableStateOf("") }
    val hubScroll = rememberLazyGridState()
    NovaSurfaceBarAppearance()
    Surface(Modifier.fillMaxSize().testTag("novaos2-panel")) {
        Column(Modifier.fillMaxSize().novaScene().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.widthIn(max = 1180.dp).fillMaxWidth().heightIn(min = 52.dp).novaNotificationSwipe().padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(onClick = host.onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(current?.title ?: "NovaOS systems", Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(Modifier.widthIn(max = 1180.dp).fillMaxWidth().weight(1f)) {
                if (current != null) current.content(host)
                else NovaSystemsHub(features, host, search, { search = it }, hubScroll)
            }
        }
    }
}

@Composable
private fun NovaSystemsHub(
    features: List<NovaSystemFeature>,
    host: NovaSystemHost,
    search: String,
    onSearch: (String) -> Unit,
    scroll: LazyGridState,
) {
    val packageName = LocalContext.current.packageName
    val query = search.trim()
    val shortcuts = listOf(
        LauncherBuiltIn.WHATS_UP to "Captured conversations",
        LauncherBuiltIn.SAFE_NOTIFICATIONS to "Guardian notification history",
    ).plus(
        LauncherBuiltIn.entries.mapNotNull { route ->
            val description = route.coreApp?.let(novaCoreUtilityDescriptions::get) ?: return@mapNotNull null
            route to description
        },
    ).filter { (route, description) ->
        route.label.contains(query, ignoreCase = true) || description.contains(query, ignoreCase = true)
    }
        .mapNotNull { (route, description) ->
            val component = route.app(packageName).component
            host.apps.firstOrNull { it.component == component && host.decisions.forLauncherApp(it)?.canLaunch == true }
                ?.let { app -> Triple(route, app, description) }
        }
    val grouped = features.filter { feature ->
        feature.title.contains(query, ignoreCase = true) || feature.description.contains(query, ignoreCase = true)
    }.groupBy { it.id.hubCategory() }
    val planned = listOf(
        NovaSystemId.HEALTH to "Health & Mind",
        NovaSystemId.LOCK to "Lock Screen Studio",
        NovaSystemId.PRIVACY to "Privacy Dashboard",
    ).filterNot { (id, _) -> id in host.available }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(310.dp),
        state = scroll,
        modifier = Modifier.fillMaxSize().testTag("novaos-systems-hub"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(18.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, null)
                    Column(Modifier.weight(1f)) {
                        Text("NovaOS ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                        Text("Build ${BuildConfig.VERSION_CODE}", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { host.openUpdates() }, enabled = host.foregroundAllowed()) { Text("Updates") }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            OutlinedTextField(value = search, onValueChange = { onSearch(it.take(100)) }, singleLine = true,
                label = { Text("Search NovaOS features") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth())
        }
        if (query.isNotEmpty() && grouped.isEmpty() && shortcuts.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text("No matching features") }
        }
        grouped.forEach { (category, entries) ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "group:$category") {
                NovaCompactSection(category) {
                    val columns = if (host.wide) 2 else 1
                    entries.chunked(columns).forEachIndexed { index, row ->
                        if (index > 0) NovaCompactDivider()
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { feature ->
                                NovaCompactRow(feature.title, feature.description, feature.id.hubIcon(),
                                    Modifier.weight(1f), enabled = host.foregroundAllowed(),
                                    onClick = { host.open(feature.id) })
                            }
                            if (columns == 2 && row.size == 1) Box(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (shortcuts.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "group:apps") {
                NovaCompactSection("Nova apps") {
                    val columns = if (host.wide) 2 else 1
                    shortcuts.chunked(columns).forEachIndexed { index, row ->
                        if (index > 0) NovaCompactDivider()
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { (route, app, description) ->
                                val icon = when (route) {
                                    LauncherBuiltIn.WHATS_UP -> Icons.Default.Sms
                                    LauncherBuiltIn.SAFE_NOTIFICATIONS -> Icons.Default.Security
                                    else -> Icons.Default.CheckCircle
                                }
                                NovaCompactRow(route.label, description, icon, Modifier.weight(1f),
                                    enabled = host.foregroundAllowed(), onClick = { host.launch(app) })
                            }
                            if (columns == 2 && row.size == 1) Box(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (query.isEmpty() && planned.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                HubHeading("Planned")
                Text(planned.joinToString(" · ") { it.second }, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun HubHeading(title: String) {
    Text(title, Modifier.padding(top = 6.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

private fun NovaSystemId.hubCategory(): String = when (this) {
    NovaSystemId.DISCOVER -> "Discover"
    NovaSystemId.CONTROL, NovaSystemId.THEMES, NovaSystemId.DESKTOP, NovaSystemId.LOCK -> "Display and controls"
    NovaSystemId.WORKING, NovaSystemId.HEALTH -> "Work and wellbeing"
    NovaSystemId.NOTIFICATIONS, NovaSystemId.PRIVACY, NovaSystemId.UTILITIES, NovaSystemId.ACCESS -> "Privacy and tools"
}

private fun NovaSystemId.hubIcon(): ImageVector = when (this) {
    NovaSystemId.DISCOVER -> Icons.Default.AutoAwesome
    NovaSystemId.CONTROL -> Icons.Default.Tune
    NovaSystemId.NOTIFICATIONS -> Icons.Default.Notifications
    NovaSystemId.THEMES -> Icons.Default.Palette
    NovaSystemId.WORKING -> Icons.Default.Work
    NovaSystemId.DESKTOP -> Icons.Default.DesktopWindows
    NovaSystemId.LOCK -> Icons.Default.Lock
    NovaSystemId.HEALTH -> Icons.Default.FavoriteBorder
    NovaSystemId.PRIVACY -> Icons.Default.Security
    NovaSystemId.ACCESS -> Icons.Default.Security
    NovaSystemId.UTILITIES -> Icons.Default.Settings
}

@Composable
internal fun NovaSurfaceBarAppearance() {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    val darkIcons = MaterialTheme.colorScheme.surface.luminance() > 0.179f
    val controller = WindowCompat.getInsetsController(window, view)
    DisposableEffect(window, view) {
        val status = controller.isAppearanceLightStatusBars
        val navigation = controller.isAppearanceLightNavigationBars
        onDispose {
            controller.isAppearanceLightStatusBars = status
            controller.isAppearanceLightNavigationBars = navigation
        }
    }
    SideEffect {
        controller.isAppearanceLightStatusBars = darkIcons
        controller.isAppearanceLightNavigationBars = darkIcons
    }
}

@Composable
internal fun NovaSystemSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    NovaCompactCard {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                color = if (uk.co.traynor.privategallery.ui.LocalNovaPremium.current)
                    MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            content()
        }
    }
}
