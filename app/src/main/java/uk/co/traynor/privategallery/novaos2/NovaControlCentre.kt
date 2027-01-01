package uk.co.traynor.privategallery.novaos2

import uk.co.traynor.privategallery.ui.novaPanel
import android.media.session.MediaSession
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.NetworkCell
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.intelligence.IntelligenceGuardian
import uk.co.traynor.privategallery.intelligence.intelligenceGuardian
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed
import uk.co.traynor.privategallery.launcher.LauncherApp
import uk.co.traynor.privategallery.launcher.LauncherBuiltIn
import uk.co.traynor.privategallery.launcher.LauncherTheme
import uk.co.traynor.privategallery.launcher.forLauncherApp

private val modeTiles = listOf(ControlTile.DRIVING, ControlTile.DESKTOP, ControlTile.WORKING)
private val protectionTiles = listOf(ControlTile.SANCTUARY, ControlTile.PRIVACY)
private val featuredTiles = modeTiles + protectionTiles
private val primaryTiles = listOf(ControlTile.INTERNET, ControlTile.BLUETOOTH)
private val compactTiles = listOf(ControlTile.MOBILE_DATA, ControlTile.DND, ControlTile.FLASHLIGHT, ControlTile.ROTATION)
private val deviceTiles = primaryTiles + compactTiles
private val controlColors = darkColorScheme(
    background = Color(0xFF0A1524), surface = Color(0xFF0A1524),
    onBackground = Color(0xFFE6EFF6), onSurface = Color(0xFFE6EFF6),
    surfaceContainerLow = Color(0xFF102233), surfaceContainerHigh = Color(0xFF192D40),
    surfaceVariant = Color(0xFF23384C), onSurfaceVariant = Color(0xFFB7C9D8),
    primary = Color(0xFF5CEBD7), primaryContainer = Color(0xFF67DBCD),
    onPrimary = Color(0xFF062A32), onPrimaryContainer = Color(0xFF062A32),
    secondaryContainer = Color(0xFF253C51), onSecondaryContainer = Color(0xFFDAE9F1),
    tertiaryContainer = Color(0xFF25475B), onTertiaryContainer = Color(0xFFD6EAF3),
    outlineVariant = Color(0xFF30465A),
)

@Composable
internal fun NovaControlCentre(host: NovaSystemHost) {
    MaterialTheme(colorScheme = controlColors) {
        Surface(Modifier.fillMaxSize(), color = controlColors.background) {
            NovaControlCentreContent(host)
        }
    }
}

@Composable
private fun NovaControlCentreContent(host: NovaSystemHost) {
    val context = LocalContext.current
    val device = remember(context) { ControlCentreDevice(context) }
    val media = remember(context) { ControlCentreMedia(context) }
    val store = remember(context) { NovaSystemConfig(context, "control-centre") }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val scope = rememberCoroutineScope()
    val window = LocalActivity.current?.window
    var layout by remember { mutableStateOf<ControlCentreLayout?>(null) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable { mutableStateOf(true) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var selectingApps by rememberSaveable { mutableStateOf(false) }
    var brightness by remember(window) { mutableStateOf<Float?>(null) }
    var restoredBrightness by remember(window) { mutableStateOf<Float?>(null) }
    var mediaVolume by remember { mutableStateOf<ControlMediaVolume?>(null) }
    var pendingVolume by remember { mutableStateOf<Float?>(null) }
    val enabled = layout?.mediaEnabled == true
    // Fold multi-window can keep this lifecycle resumed after the launcher loses top-resume.
    val foreground = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && host.foregroundAllowed()
    val mediaForeground = foreground && expanded
    var status by remember(foreground) { mutableStateOf<ControlDeviceStatus?>(null) }
    var summary by remember(mediaForeground) { mutableStateOf<IntelligenceGuardian?>(null) }
    var summaryLoading by remember(mediaForeground) { mutableStateOf(false) }
    var playback by remember(mediaForeground, enabled) { mutableStateOf<ControlPlayback?>(null) }
    var mediaAccess by remember(mediaForeground, enabled) { mutableStateOf<Boolean?>(null) }
    val privacy = remember(context, mediaForeground) {
        if (mediaForeground) controlPrivacyPermissions(context) else null
    }
    val available = ControlTile.entries.filter {
        when (it) {
            ControlTile.DRIVING -> host.enterEnvironment != null && NovaSystemId.WORKING in host.available
            ControlTile.WORKING -> NovaSystemId.WORKING in host.available
            ControlTile.DESKTOP -> NovaSystemId.DESKTOP in host.available
            else -> true
        }
    }.toSet()

    fun permitted() = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
        host.foregroundAllowed() && intelligencePrivateAllowed(context)

    fun currentBrightness() = window?.attributes?.screenBrightness?.takeIf { it in 0f..1f }
        ?: device.windowBrightness()

    LaunchedEffect(lifecycle, store) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            loading = true
            layout = withContext(Dispatchers.IO) { runCatching { ControlCentreLayout.decode(store.read()) }.getOrNull() }
            loading = false
        }
    }
    LaunchedEffect(lifecycle, device, foreground) {
        if (!foreground) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            brightness = currentBrightness()
            mediaVolume = device.mediaVolume()
            pendingVolume = null
            device.watch().collect {
                status = it
                mediaVolume = it.volume
                if (restoredBrightness == null) brightness = currentBrightness()
            }
        }
    }
    LaunchedEffect(lifecycle, media, enabled, mediaForeground) {
        if (!enabled || !mediaForeground) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                mediaAccess = permitted() && media.permissionAvailable()
                if (mediaAccess == true) media.watch(includeArtwork = true).collect { state -> playback = state.takeIf { permitted() } }
            } finally {
                playback = null
                mediaAccess = null
            }
        }
    }
    LaunchedEffect(lifecycle, context, refresh, mediaForeground) {
        if (!mediaForeground) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            summaryLoading = true
            try {
                val next = if (!permitted()) null else withContext(Dispatchers.IO) {
                    if (!intelligencePrivateAllowed(context)) return@withContext null
                    runCatching {
                        val zone = ZoneId.systemDefault()
                        intelligenceGuardian(context, LocalDate.now(zone), zone)
                    }.getOrNull()
                }
                summary = next.takeIf { permitted() }
            } finally { summaryLoading = false }
        }
    }
    fun resetBrightness() {
        val original = restoredBrightness ?: return
        val current = window ?: return
        current.attributes = current.attributes.apply { screenBrightness = original }
        restoredBrightness = null
        brightness = currentBrightness()
    }
    LaunchedEffect(foreground, expanded, window) {
        if (!foreground || !expanded) resetBrightness()
    }
    DisposableEffect(lifecycle, window) {
        val listener = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) resetBrightness()
        }
        lifecycle.addObserver(listener)
        onDispose {
            lifecycle.removeObserver(listener)
            resetBrightness()
        }
    }

    fun save(next: ControlCentreLayout) {
        if (saving || !permitted()) return
        saving = true
        message = null
        scope.launch {
            try {
                val success = withContext(Dispatchers.IO) { runCatching { store.write(next.encode()) }.isSuccess }
                if (success) layout = next else message = "Control arrangement could not be saved."
            } finally { saving = false }
        }
    }

    fun launchSettings(action: String, fallback: String = Settings.ACTION_SETTINGS) {
        if (permitted() && !host.openSystemSettings(action) && !host.openSystemSettings(fallback)) {
            message = "Android could not open these settings."
        }
    }

    fun act(tile: ControlTile) {
        if (!permitted()) return
        message = null
        when (tile) {
            ControlTile.INTERNET -> launchSettings(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, Settings.ACTION_WIFI_SETTINGS)
            ControlTile.BLUETOOTH -> launchSettings(Settings.ACTION_BLUETOOTH_SETTINGS)
            ControlTile.MOBILE_DATA -> launchSettings(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, Settings.ACTION_DATA_USAGE_SETTINGS)
            ControlTile.DND -> launchSettings(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS, Settings.ACTION_SOUND_SETTINGS)
            ControlTile.VOLUME -> launchSettings(Settings.Panel.ACTION_VOLUME, Settings.ACTION_SOUND_SETTINGS)
            ControlTile.ROTATION -> launchSettings(Settings.ACTION_DISPLAY_SETTINGS)
            ControlTile.FLASHLIGHT -> {
                val on = status?.torchOn
                if (on == null || !device.setTorch(!on)) message = "The flashlight is unavailable."
            }
            ControlTile.SANCTUARY -> host.actions.openSanctuary()
            ControlTile.WORKING -> if (!host.open(NovaSystemId.WORKING)) message = "Working Mode could not be opened."
            ControlTile.DRIVING -> host.enterEnvironment?.invoke(LauncherEnvironment.DRIVING)
            ControlTile.DESKTOP -> {
                val activate = host.enterEnvironment
                if (activate != null) activate(LauncherEnvironment.DESKTOP)
                else if (!host.open(NovaSystemId.DESKTOP)) message = "Desktop Mode could not be opened."
            }
            ControlTile.PRIVACY -> {
                if (NovaSystemId.PRIVACY !in host.available || !host.open(NovaSystemId.PRIVACY)) {
                    launchSettings(Settings.ACTION_PRIVACY_SETTINGS, Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                }
            }
            ControlTile.THEME -> {
                if (NovaSystemId.THEMES in host.available) {
                    if (!host.open(NovaSystemId.THEMES)) message = "Themes Studio could not be opened."
                } else {
                    val current = host.state.appearance
                    val themes = LauncherTheme.entries
                    val next = themes[(current.theme.ordinal + 1) % themes.size]
                    if (!host.actions.save(host.state.copy(appearance = current.copy(theme = next)))) {
                        message = "The launcher theme could not be changed."
                    }
                }
            }
        }
    }

    val current = layout
    val allowedApps = remember(host.apps, host.decisions) {
        host.apps.filter {
            it.packageName != context.packageName && !it.packageName.startsWith("nova:") &&
                ControlPlacement.validApp(it.component) && host.decisions.forLauncherApp(it)?.canLaunch == true
        }
    }
    val notifications = remember(host.apps, host.decisions) {
        host.apps.firstOrNull { app -> LauncherBuiltIn.find(context.packageName, app.component) ==
            LauncherBuiltIn.SAFE_NOTIFICATIONS && host.decisions.forLauncherApp(app)?.canLaunch == true }
    }

    val scroll = rememberScrollState()
    Column(Modifier.fillMaxWidth().testTag(if (host.wide) "control-centre-inner" else "control-centre-cover")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(
                onClick = {
                    expanded = !expanded
                    editing = false
                    selectingApps = false
                    scope.launch { scroll.scrollTo(0) }
                },
                modifier = Modifier.testTag("control-panel-expansion").semantics {
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                },
            ) {
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
                Text(if (expanded) "Collapse controls" else "Expand controls", Modifier.padding(start = 4.dp))
            }
            if (expanded) TextButton(enabled = current != null && !saving && foreground, onClick = {
                editing = !editing
                if (!editing) selectingApps = false
                scope.launch { scroll.scrollTo(0) }
            }) {
                Text(if (editing) "Done" else "Arrange quick actions")
            }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(scroll)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) body@{
            if (loading || saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (current == null) {
                if (!loading) Text("Control Centre could not read its saved settings.")
                return@body
            }
            val savedPlacement = current.placement(host.wide)
            val defaultOrder = deviceTiles + ControlTile.entries.filterNot(deviceTiles::contains)
            val standardOrder = savedPlacement.order == ControlTile.entries || savedPlacement.order == defaultOrder
            val placement = if (standardOrder) savedPlacement.copy(order = defaultOrder) else savedPlacement
            val shown = placement.visible(available)
            val grouped = standardOrder && expanded
            val quickTiles = if (grouped) shown.filterNot { it in featuredTiles || it in deviceTiles } else shown
            val mediaControls: @Composable () -> Unit = {
                NovaSystemSection("Media") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Media controls", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        Switch(checked = current.mediaEnabled, enabled = !saving && foreground, onCheckedChange = {
                            save(current.copy(mediaEnabled = it))
                        }, modifier = Modifier.semantics { contentDescription = "Enable media controls" })
                    }
                    if (!enabled) Text("Enable to show the current track and playback controls.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (enabled && !mediaForeground) Text("Media controls pause when NovaOS is out of focus.")
                    if (enabled && mediaForeground) {
                        when (mediaAccess) {
                            null -> Text("Checking media access…")
                            false -> Text("Media controls need Android notification access.")
                            true -> ControlPlaybackControls(playback) { session, command ->
                                if (permitted() && !media.send(session, command)) {
                                    message = "The audio app could not perform that action."
                                }
                            }
                        }
                    }
                    if (enabled && mediaForeground && mediaAccess == false) {
                        ControlActionCard("Notification access", Icons.Default.Settings, foreground,
                            subtitle = "Allow media controls in Android") {
                            launchSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        }
                    }
                    ControlActionCard("Sound settings", Icons.AutoMirrored.Filled.VolumeUp, foreground) { act(ControlTile.VOLUME) }
                }
            }
            val deviceControls: @Composable () -> Unit = device@{
                if (expanded && editing) {
                    NovaSystemSection("Quick actions") {
                        ControlLayoutEditor(placement, available, host.wide, !saving) { change ->
                            save(current.changePlacement(host.wide) { change(placement) })
                        }
                    }
                    return@device
                }
                ControlSystemStatus(status) { act(ControlTile.INTERNET) }
                if (grouped) {
                    val primary = shown.filter(primaryTiles::contains)
                    val compact = shown.filter(compactTiles::contains)
                    if (primary.isNotEmpty()) ControlTileGrid(primary, status, host, foreground, ::act, primary = true)
                    if (compact.isNotEmpty()) ControlTileGrid(compact, status, host, foreground, ::act, compact = true)
                } else {
                    ControlTileGrid(quickTiles, status, host, foreground, ::act)
                }
                if (expanded) {
                    ControlLabel("Display and sound")
                    if (window != null && brightness != null) {
                        val level = (brightness ?: .04f).coerceAtLeast(.04f)
                        ControlSliderRow(Icons.Default.Brightness6, "NovaOS window brightness", (level * 100).roundToInt()) {
                            Slider(
                                value = level, valueRange = .04f..1f, enabled = foreground,
                                onValueChange = { requested ->
                                    if (permitted()) {
                                        if (restoredBrightness == null) restoredBrightness = window.attributes.screenBrightness
                                        brightness = requested
                                        window.attributes = window.attributes.apply { screenBrightness = requested }
                                    }
                                },
                                colors = SliderDefaults.colors(thumbColor = controlColors.primary,
                                    activeTrackColor = controlColors.primary, inactiveTrackColor = controlColors.surfaceVariant),
                                modifier = Modifier.testTag("control-window-brightness"),
                            )
                        }
                        if (restoredBrightness != null) TextButton(onClick = ::resetBrightness) {
                            Text("Restore previous brightness")
                        }
                    } else {
                        TextButton(onClick = { launchSettings(Settings.ACTION_DISPLAY_SETTINGS) }) { Text("Display settings") }
                        host.armLens?.let { armLens ->
                            TextButton(enabled = foreground, onClick = { if (permitted()) armLens() }) { Text("Nova Lens") }
                        }
                    }
                    mediaVolume?.let { volume ->
                        val level = (pendingVolume ?: volume.current.toFloat())
                            .coerceIn(volume.range.first.toFloat(), volume.range.last.toFloat())
                        val percentage = (level - volume.range.first) * 100f / (volume.range.last - volume.range.first)
                        ControlSliderRow(Icons.AutoMirrored.Filled.VolumeUp, "Media volume", percentage.roundToInt()) {
                            Slider(
                                value = level,
                                valueRange = volume.range.first.toFloat()..volume.range.last.toFloat(),
                                enabled = foreground,
                                onValueChange = { requested ->
                                    if (permitted()) {
                                        pendingVolume = requested
                                        val step = requested.roundToInt()
                                        if (step != mediaVolume?.current) {
                                            val actual = device.setMediaVolume(step)
                                            mediaVolume = actual
                                            if (actual == null) {
                                                pendingVolume = null
                                                message = "Media volume is managed by Android."
                                            }
                                        }
                                    }
                                },
                                onValueChangeFinished = { pendingVolume = null },
                                colors = SliderDefaults.colors(thumbColor = controlColors.primary,
                                    activeTrackColor = controlColors.primary, inactiveTrackColor = controlColors.surfaceVariant),
                                modifier = Modifier.testTag("control-media-volume"),
                            )
                        }
                    }
                }
                if (expanded && !host.wide) mediaControls()
                if (grouped) {
                    if (quickTiles.isNotEmpty()) {
                        ControlLabel("Quick actions")
                        ControlTileGrid(quickTiles, status, host, foreground, ::act)
                    }
                    val modes = shown.filter(modeTiles::contains)
                    if (modes.isNotEmpty()) {
                        ControlLabel("Modes")
                        ControlTileGrid(modes, status, host, foreground, ::act, featured = true)
                    }
                    val protection = shown.filter(protectionTiles::contains)
                    if (protection.isNotEmpty()) {
                        ControlLabel("Privacy")
                        ControlTileGrid(protection, status, host, foreground, ::act, featured = true)
                    }
                }
                if (expanded) Surface(
                    onClick = host.onBack, shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Layers, null, tint = MaterialTheme.colorScheme.primary)
                        Text("NovaOS Systems", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }

            val otherControls: @Composable () -> Unit = {
                if (host.wide || editing) mediaControls()
                if (expanded) NovaSystemSection("Quick launch") {
                    val pinned = placement.pinnedApps.mapNotNull { id -> allowedApps.firstOrNull { it.component == id } }
                    if (pinned.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pinned.forEach { app ->
                                ControlQuickLaunchTile(app, foreground, Modifier.weight(1f)) {
                                    if (permitted() && !host.launch(app)) message = "The selected app is unavailable."
                                }
                            }
                            repeat(ControlPlacement.PIN_LIMIT - pinned.size) { Box(Modifier.weight(1f)) }
                        }
                    }
                    val unavailable = placement.pinnedApps.filter { id -> pinned.none { it.component == id } }
                    unavailable.forEach { id ->
                        ControlActionCard("Remove unavailable pin", Icons.Default.Close, !saving && foreground) {
                            save(current.changePlacement(host.wide) { it.toggleApp(id) })
                        }
                    }
                    ControlActionCard(if (selectingApps) "Close app picker" else "Choose pinned apps",
                        if (selectingApps) Icons.Default.Close else Icons.Default.Add, !saving && foreground,
                        subtitle = if (!selectingApps && pinned.isEmpty()) "Pin up to three apps for this display" else null) {
                        selectingApps = !selectingApps
                    }
                    if (selectingApps) {
                        if (allowedApps.isEmpty()) Text("No approved apps are available.")
                        else ControlAppPicker(allowedApps, placement, saving) { app ->
                            save(current.changePlacement(host.wide) { it.toggleApp(app.component) })
                        }
                    }
                }
                NovaSystemSection("Privacy") {
                    Text("NovaOS permission grants", style = MaterialTheme.typography.labelMedium)
                    ControlPermissionCards(privacy, foreground) { launchSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS) }
                    ControlActionCard("Privacy settings", Icons.Default.Security, foreground) { act(ControlTile.PRIVACY) }
                }
                NovaSystemSection("Notifications") {
                    if (NovaSystemId.NOTIFICATIONS in host.available) {
                        ControlActionCard("Notification Centre", Icons.Default.Notifications, foreground,
                            modifier = Modifier.testTag("control-open-notification-centre"),
                            subtitle = "Android alerts, What’s Up and Guardian") {
                            if (permitted()) host.open(NovaSystemId.NOTIFICATIONS)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Guardian protection", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        IconButton(enabled = foreground && !summaryLoading,
                            onClick = { if (permitted()) refresh++ }) { Icon(Icons.Default.Refresh, "Refresh Guardian summary") }
                    }
                    when {
                        summaryLoading -> Text("Checking Guardian…")
                        summary == null -> Text("Guardian summary is unavailable.")
                        else -> summary?.let { ControlNoticeCards(it) }
                    }
                    notifications?.let { app ->
                        ControlActionCard("Safe Notifications history", Icons.Default.Security, foreground) {
                            if (permitted() && !host.launch(app)) message = "Safe Notifications could not be opened."
                        }
                    }
                }
            }
            if (host.wide && expanded) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { deviceControls() }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { otherControls() }
                }
            } else {
                deviceControls()
                if (expanded) otherControls()
            }
        }
    }
}

@Composable
private fun ControlLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ControlSliderRow(icon: ImageVector, label: String, percent: Int, slider: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, null, Modifier.size(19.dp), tint = colors.primary)
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Text("$percent%", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
            slider()
        }
    }
}

@Composable
private fun ControlSystemStatus(status: ControlDeviceStatus?, onInternet: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.BatteryStd, null, modifier = Modifier.size(20.dp))
        Text(status?.battery?.let { "$it%${if (status.charging) " · Charging" else ""}" } ?: "Battery unavailable",
            Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
        TextButton(onClick = onInternet) { Text(status?.connection ?: "Internet") }
    }
}

@Composable
private fun ControlTileGrid(order: List<ControlTile>, status: ControlDeviceStatus?, host: NovaSystemHost,
    enabled: Boolean, onAction: (ControlTile) -> Unit, featured: Boolean = false,
    primary: Boolean = false, compact: Boolean = false) {
    if (order.isEmpty()) Text("No quick actions shown. Use Arrange quick actions to add one.")
    val columns = if (compact) 4 else 2
    order.chunked(columns).forEach { tiles ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)) {
            tiles.forEach { tile ->
                val state = tile.activeState(status)
                val active = state == true
                val colors = MaterialTheme.colorScheme
                val (background, foregroundColor) = when {
                    active -> colors.primaryContainer to colors.onPrimaryContainer
                    else -> colors.surfaceContainerHigh to colors.onSurface
                }
                val shape = RoundedCornerShape(if (compact) 17.dp else 19.dp)
                Surface(
                    onClick = { onAction(tile) },
                    enabled = enabled && (tile != ControlTile.FLASHLIGHT || state != null),
                    shape = shape, color = background, contentColor = foregroundColor,
                    border = if (active) null else BorderStroke(1.dp, colors.outlineVariant),
                    modifier = Modifier.weight(1f).testTag("control-tile-${tile.name.lowercase()}")
                        .semantics {
                            if (tile == ControlTile.ROTATION) contentDescription = "Open Android display settings"
                            if (tile in deviceTiles) stateDescription = when (state) {
                                true -> "On"
                                false -> "Off"
                                null -> if (tile == ControlTile.FLASHLIGHT) "Unavailable" else "Status unavailable"
                            }
                        },
                ) {
                    if (compact) Column(
                        Modifier.heightIn(min = 85.dp).padding(horizontal = 3.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(tile.icon(), null, Modifier.size(22.dp))
                        Text(tile.shortLabel(), style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center, maxLines = 2)
                        Text(tile.stateDetail(status), style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    } else Column(
                        Modifier.heightIn(min = if (primary) 88.dp else if (featured) 65.dp else 49.dp)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(tile.icon(), null, Modifier.size(if (primary) 25.dp else 19.dp))
                            Text(tile.label(status, host), style = MaterialTheme.typography.labelLarge)
                        }
                        if (tile in deviceTiles) Text(tile.stateDetail(status),
                            style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        else if (featured) Text(tile.detail(), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            repeat(columns - tiles.size) { Box(Modifier.weight(1f)) }
        }
    }
}

private fun ControlTile.activeState(status: ControlDeviceStatus?): Boolean? = when (this) {
    ControlTile.INTERNET -> status?.wifiEnabled
    ControlTile.BLUETOOTH -> status?.bluetoothEnabled
    ControlTile.MOBILE_DATA -> status?.mobileDataEnabled
    ControlTile.DND -> status?.doNotDisturb
    ControlTile.FLASHLIGHT -> status?.torchOn
    ControlTile.ROTATION -> status?.autoRotate
    else -> null
}

private fun ControlTile.stateDetail(status: ControlDeviceStatus?): String = when {
    this == ControlTile.INTERNET && status?.wifiEnabled == true && status.connection.startsWith("Wi-Fi") ->
        if (status.connection.contains("unverified")) "Internet unverified" else "Connected"
    activeState(status) == true -> "On"
    activeState(status) == false -> "Off"
    this == ControlTile.FLASHLIGHT -> "Unavailable"
    else -> "Settings"
}

private fun ControlTile.shortLabel(): String = when (this) {
    ControlTile.MOBILE_DATA -> "Mobile data"
    ControlTile.DND -> "Do not disturb"
    ControlTile.FLASHLIGHT -> "Flashlight"
    ControlTile.ROTATION -> "Auto-rotate"
    else -> name
}

private fun ControlTile.detail(): String = when (this) {
    ControlTile.DRIVING -> "GPS and music"
    ControlTile.WORKING -> "Shifts and apps"
    ControlTile.DESKTOP -> "Inner workspace"
    ControlTile.SANCTUARY -> "Protection controls"
    ControlTile.PRIVACY -> "App permissions"
    else -> ""
}

@Composable
private fun ControlLayoutEditor(
    placement: ControlPlacement,
    available: Set<ControlTile>,
    wide: Boolean,
    enabled: Boolean,
    change: ((ControlPlacement) -> ControlPlacement) -> Unit,
) {
    Text(if (wide) "Inner display arrangement" else "Cover display arrangement", style = MaterialTheme.typography.bodySmall)
    val ordered = placement.order.filter { it in available }
    ordered.forEachIndexed { index, tile ->
        val title = when (tile) {
            ControlTile.MOBILE_DATA -> "Mobile data"
            ControlTile.DND -> "Do not disturb"
            else -> tile.name.lowercase().replaceFirstChar(Char::uppercaseChar)
        }
        Text(title, style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth()) {
            TextButton(enabled = enabled && index > 0, onClick = { change { it.move(tile, -1, available) } },
                modifier = Modifier.semantics { contentDescription = "Move $title earlier" }) { Text("Earlier") }
            TextButton(enabled = enabled && index < ordered.lastIndex, onClick = { change { it.move(tile, 1, available) } },
                modifier = Modifier.semantics { contentDescription = "Move $title later" }) { Text("Later") }
            TextButton(enabled = enabled, onClick = { change { it.toggle(tile) } },
                modifier = Modifier.testTag("control-arrange-${tile.name.lowercase()}")
                    .semantics { contentDescription = if (tile in placement.hidden) "Show $title" else "Hide $title" }) {
                Text(if (tile in placement.hidden) "Show" else "Hide")
            }
        }
    }
}

@Composable
private fun ControlAppPicker(apps: List<LauncherApp>, placement: ControlPlacement, saving: Boolean, onToggle: (LauncherApp) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    androidx.compose.material3.OutlinedTextField(
        value = query, onValueChange = { query = it.take(80) }, singleLine = true,
        modifier = Modifier.fillMaxWidth(), label = { Text("Find an app") },
    )
    val matching = apps.filter { it.controlName().contains(query.trim(), ignoreCase = true) }
    if (matching.isEmpty()) Text("No apps match this search.")
    Column(Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
        matching.forEach { app ->
            val pinned = app.component in placement.pinnedApps
            ControlActionCard(app.controlName(), if (pinned) Icons.Default.CheckCircle else Icons.Default.Add,
                !saving && (pinned || placement.pinnedApps.size < ControlPlacement.PIN_LIMIT),
                subtitle = if (pinned) "Pinned · tap to remove" else "Pin to Quick Launch") {
                onToggle(app)
            }
        }
    }
    Text("${placement.pinnedApps.size} of ${ControlPlacement.PIN_LIMIT} pinned", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ControlPlaybackControls(
    playback: ControlPlayback?,
    onPlay: (MediaSession.Token, ControlTransport) -> Unit,
) {
    Column(Modifier.fillMaxWidth().novaPanel(base = controlColors.surfaceContainerHigh, shape = RoundedCornerShape(18.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ControlMediaArtwork(playback, Modifier.testTag("control-media-artwork"))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(playback?.title ?: if (playback == null) "No active media" else "Current media",
                    modifier = Modifier.testTag("control-media-track"),
                    style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val detail = playback?.artist ?: when {
                    playback == null -> "Start playback in an audio app."
                    playback.playing -> "Playing"
                    else -> "Paused"
                }
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (playback != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(enabled = ControlTransport.PREVIOUS in playback.actions,
                    onClick = { onPlay(playback.session, ControlTransport.PREVIOUS) }) { Icon(Icons.Default.SkipPrevious, "Previous") }
                FilledIconButton(enabled = ControlTransport.PLAY_PAUSE in playback.actions,
                    onClick = { onPlay(playback.session, ControlTransport.PLAY_PAUSE) }) {
                    Icon(if (playback.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        if (playback.playing) "Pause" else "Play")
                }
                IconButton(enabled = ControlTransport.NEXT in playback.actions,
                    onClick = { onPlay(playback.session, ControlTransport.NEXT) }) { Icon(Icons.Default.SkipNext, "Next") }
            }
        }
    }
}

@Composable
internal fun ControlNoticeCards(summary: IntelligenceGuardian) {
    val categories = listOf(
        Triple("Low concern", summary.safe, Icons.Default.CheckCircle),
        Triple("Held", summary.held, Icons.Default.Lock),
        Triple("Pending", summary.pending, Icons.Default.Schedule),
    )
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        categories.forEach { (label, count, icon) ->
            val shape = RoundedCornerShape(16.dp)
            Surface(onClick = { selected = if (selected == label) null else label },
                modifier = Modifier.weight(1f).testTag("guardian-counter-$label").semantics {
                    contentDescription = "$label · $count"
                    stateDescription = if (selected == label) "Expanded" else "Collapsed"
                }, shape = shape) {
                Column(Modifier.novaPanel(emphasis = selected == label, shape = shape).heightIn(min = 85.dp).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(icon, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(count.toString(), style = MaterialTheme.typography.titleLarge)
                    Text(label, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
    val explanation = when (selected) {
        "Low concern" -> "Guardian assessed these alerts as low concern."
        "Held" -> "Guardian keeps held notifications in protected review."
        "Pending" -> "These alerts have yet to receive a local assessment."
        else -> null
    }
    explanation?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}

private fun LauncherApp.controlName(): String = profileLabel?.let { "$label · $it" } ?: label

private fun ControlTile.icon() = when (this) {
    ControlTile.INTERNET -> Icons.Default.Wifi
    ControlTile.BLUETOOTH -> Icons.Default.Bluetooth
    ControlTile.MOBILE_DATA -> Icons.Default.NetworkCell
    ControlTile.DND -> Icons.Default.DoNotDisturbOn
    ControlTile.VOLUME -> Icons.AutoMirrored.Filled.VolumeUp
    ControlTile.FLASHLIGHT -> Icons.Default.FlashlightOn
    ControlTile.ROTATION -> Icons.Default.ScreenRotation
    ControlTile.SANCTUARY -> Icons.Default.NightsStay
    ControlTile.DRIVING -> Icons.Default.DirectionsCar
    ControlTile.WORKING -> Icons.Default.Layers
    ControlTile.THEME -> Icons.Default.Palette
    ControlTile.PRIVACY -> Icons.Default.Security
    ControlTile.DESKTOP -> Icons.Default.DesktopWindows
}

private fun ControlTile.label(status: ControlDeviceStatus?, host: NovaSystemHost): String = when (this) {
    ControlTile.INTERNET -> "Wi-Fi"
    ControlTile.BLUETOOTH -> "Bluetooth"
    ControlTile.MOBILE_DATA -> "Mobile data"
    ControlTile.DND -> "Do not disturb"
    ControlTile.VOLUME -> "Volume"
    ControlTile.FLASHLIGHT -> if (status?.torchOn == true) "Torch on" else "Flashlight"
    ControlTile.ROTATION -> when (status?.autoRotate) {
        true -> "Auto-rotate on"
        false -> "Auto-rotate off"
        null -> "Rotation settings"
    }
    ControlTile.SANCTUARY -> "Sanctuary"
    ControlTile.DRIVING -> "Driving Mode"
    ControlTile.WORKING -> "Working Mode"
    ControlTile.THEME -> if (NovaSystemId.THEMES in host.available) "Themes Studio"
        else "Theme · ${host.state.appearance.theme.name.lowercase()}"
    ControlTile.PRIVACY -> "Privacy"
    ControlTile.DESKTOP -> "Desktop Mode"
}
