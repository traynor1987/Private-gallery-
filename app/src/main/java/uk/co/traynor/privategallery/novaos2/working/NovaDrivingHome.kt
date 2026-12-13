package uk.co.traynor.privategallery.novaos2

import android.Manifest
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import uk.co.traynor.privategallery.launcher.LauncherApp
import uk.co.traynor.privategallery.launcher.LauncherAppIcon
import uk.co.traynor.privategallery.novaos2.working.*

private enum class ParkedAction { EXIT, LOCATION, OPEN_APP }

@Composable
internal fun NovaDrivingHome(host: NovaSystemHost, onExit: () -> Unit) {
    val context = LocalContext.current
    val config = remember(context) { NovaSystemConfig(context, "working-mode") }
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<WorkingState?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var permissionRevision by remember { mutableIntStateOf(0) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionRevision++
    }
    LaunchedEffect(config) {
        val result = withContext(Dispatchers.IO) { runCatching { WorkingState.decode(config.read()?.let(::JSONObject)) } }
        state = result.getOrNull()
        if (result.isFailure) message = "Saved shortcuts unavailable."
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val location by workingLocation(true, permissionRevision, host.foregroundAllowed)
    val now by produceState(SystemClock.elapsedRealtime(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = SystemClock.elapsedRealtime()
                delay(1_000)
            }
        }
    }
    val foreground = host.foregroundAllowed()
    val moving = location.speed?.isMoving(now) == true
    var parkedAction by remember { mutableStateOf<ParkedAction?>(null) }
    var requestedApp by remember { mutableStateOf<LauncherApp?>(null) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(foreground, moving) {
        if (!foreground || moving) parkedAction = null
    }
    fun open(app: LauncherApp) {
        if (!host.launch(app)) message = "Unable to open ${app.label}."
    }
    fun parked(action: ParkedAction, app: LauncherApp? = null) {
        if (host.foregroundAllowed() && location.speed?.isMoving(SystemClock.elapsedRealtime()) != true) {
            requestedApp = app
            parkedAction = action
        }
    }
    fun leave() {
        if (saving) return
        saving = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val current = WorkingState.decode(config.read()?.let(::JSONObject))
                    if (current.active?.driving == true) config.write(current.leaveDriving().encode().toString())
                }
            }
            saving = false
            if (result.isFailure) message = "Could not close the shift’s driving session."
            else if (host.foregroundAllowed() && location.speed?.isMoving(SystemClock.elapsedRealtime()) != true) onExit()
        }
    }
    fun media(code: Int) {
        if (!host.foregroundAllowed()) return
        runCatching {
            val audio = checkNotNull(context.getSystemService(AudioManager::class.java))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }.onFailure { message = "Media controls unavailable." }
    }

    val targets = remember(host.apps, state) {
        val apps = host.apps.filter { it.profile == null && !it.packageName.startsWith("nova:") && it.packageName != context.packageName }
        WorkingShortcut.entries.associateWith { slot ->
            val selected = state?.shortcuts?.get(slot)
            val app = if (selected != null) apps.firstOrNull { it.component == selected }
            else apps.firstOrNull { it.packageName in slot.knownPackages }
                ?: apps.firstOrNull { slot.allowedInDriving(it.packageName) }
                ?: apps.singleOrNull { slot == WorkingShortcut.DOMINOS && it.label.equals("Delivery Experience", ignoreCase = true) }
            app?.takeIf { !slot.isDrivingShortcut || slot.allowedInDriving(it.packageName) }
        }
    }
    val slots = listOf(WorkingShortcut.NAVIGATION, WorkingShortcut.AUDIO, WorkingShortcut.ROAD_INFORMATION,
        WorkingShortcut.DOMINOS, WorkingShortcut.SHIFT_TRACKER, WorkingShortcut.GIG_TRACKER) +
        listOf(WorkingShortcut.UBER, WorkingShortcut.DELIVEROO, WorkingShortcut.JUST_EAT).filter { targets[it] != null }

    NovaSurfaceBarAppearance()
    Surface(Modifier.fillMaxSize().testTag("driving-home")) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Driving", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                OutlinedButton({ parked(ParkedAction.EXIT) }, enabled = !moving && !saving && foreground,
                    modifier = Modifier.heightIn(min = 52.dp)) { Text("Leave Driving Mode") }
            }
            Surface(Modifier.fillMaxWidth().testTag("driving-speed"), shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = .45f))) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val mph = location.speed?.mph(now)
                        Text(mph?.toString() ?: "—", fontWeight = FontWeight.Bold, fontSize = 84.sp, lineHeight = 90.sp)
                        Text("mph", style = MaterialTheme.typography.titleLarge)
                        Text(if (mph != null) "Live GPS" else if (location.status == WorkingLocationStatus.RECEIVING)
                            "Waiting for GPS speed" else location.status.description, style = MaterialTheme.typography.bodyMedium)
                    }
                    // Speed Buddy currently exposes a launch activity only. Never infer a limit from device speed.
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(Modifier.size(76.dp), shape = CircleShape, color = Color.White,
                            contentColor = Color.Black, border = BorderStroke(6.dp, Color(0xffc31822))) {
                            Box(contentAlignment = Alignment.Center) { Text("?", fontSize = 40.sp, fontWeight = FontWeight.Bold) }
                        }
                        Text("Limit unknown", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            if (location.status == WorkingLocationStatus.PERMISSION) {
                OutlinedButton({ parked(ParkedAction.LOCATION) }, enabled = foreground && !moving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("Allow GPS while parked") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton({ media(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }, Modifier.size(60.dp)) {
                    Icon(Icons.Default.SkipPrevious, "Previous track", Modifier.size(32.dp))
                }
                FilledIconButton({ media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }, Modifier.size(60.dp)) {
                    Icon(Icons.Default.PlayArrow, "Play / pause", Modifier.size(36.dp))
                }
                IconButton({ media(KeyEvent.KEYCODE_MEDIA_NEXT) }, Modifier.size(60.dp)) {
                    Icon(Icons.Default.SkipNext, "Next track", Modifier.size(32.dp))
                }
                IconButton({ if (host.foregroundAllowed()) host.actions.emergencyPhone() }, Modifier.size(60.dp)) {
                    Icon(Icons.Default.Phone, "Emergency phone", Modifier.size(30.dp))
                }
            }
            val columns = if (host.wide) 6 else 3
            slots.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { slot ->
                        val app = targets[slot]
                        val available = app != null && foreground && (slot.isDrivingShortcut || !moving)
                        DrivingTile(slot, app, available, Modifier.weight(1f)) {
                            if (app != null) {
                                if (slot.allowedInDriving(app.packageName)) open(app) else parked(ParkedAction.OPEN_APP, app)
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Text("Work apps require parking. Choose shortcuts in Working Mode.", style = MaterialTheme.typography.bodyMedium)
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
    parkedAction?.takeIf { foreground && !moving }?.let { action ->
        AlertDialog(onDismissRequest = { parkedAction = null }, title = { Text("Parked?") },
            text = { Text("Continue only after parking safely.") },
            confirmButton = {
                TextButton(onClick = {
                    parkedAction = null
                    if (host.foregroundAllowed() && location.speed?.isMoving(SystemClock.elapsedRealtime()) != true) {
                        when (action) {
                            ParkedAction.EXIT -> leave()
                            ParkedAction.LOCATION -> permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION))
                            ParkedAction.OPEN_APP -> requestedApp?.let(::open)
                        }
                    }
                }) { Text("I’m parked") }
            }, dismissButton = { TextButton(onClick = { parkedAction = null }) { Text("Cancel") } })
    }
}

@Composable
private fun DrivingTile(slot: WorkingShortcut, app: LauncherApp?, enabled: Boolean, modifier: Modifier, open: () -> Unit) {
    val label = when (slot) {
        WorkingShortcut.DOMINOS -> "Domino’s"
        WorkingShortcut.AUDIO -> app?.label ?: "YouTube Music"
        WorkingShortcut.ROAD_INFORMATION -> "Speed Buddy"
        else -> slot.label
    }
    val fallback = when (slot) {
        WorkingShortcut.NAVIGATION -> Icons.Default.Navigation
        WorkingShortcut.AUDIO -> Icons.Default.MusicNote
        WorkingShortcut.ROAD_INFORMATION -> Icons.Default.Speed
        WorkingShortcut.DOMINOS -> Icons.Default.LocalPizza
        WorkingShortcut.SHIFT_TRACKER -> Icons.Default.Schedule
        else -> Icons.Default.Work
    }
    Surface(onClick = open, enabled = enabled, shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.testTag("driving-shortcut-${slot.name.lowercase()}")) {
        Column(Modifier.padding(horizontal = 4.dp, vertical = 10.dp).heightIn(min = 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (app != null) LauncherAppIcon(app, Modifier.size(46.dp))
            else Icon(fallback, null, Modifier.size(46.dp), tint = MaterialTheme.colorScheme.outline)
            Text(label, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge)
            if (app == null || !slot.isDrivingShortcut) Text(if (app == null) "Unavailable" else "Parked only",
                style = MaterialTheme.typography.labelSmall)
        }
    }
}
