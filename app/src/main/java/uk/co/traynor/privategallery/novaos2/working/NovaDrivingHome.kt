package uk.co.traynor.privategallery.novaos2

import android.Manifest
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import uk.co.traynor.privategallery.launcher.LauncherApp
import uk.co.traynor.privategallery.ui.novaPanel
import uk.co.traynor.privategallery.ui.novaScene
import uk.co.traynor.privategallery.launcher.LauncherAppIcon
import uk.co.traynor.privategallery.launcher.LauncherBuiltIn
import kotlinx.coroutines.flow.collect
import uk.co.traynor.privategallery.novaos2.working.*

private enum class ParkedAction { EXIT, LOCATION, HANDOFF_APP }

private data class DrivingCategory(val title: String, val id: String, val slots: List<WorkingShortcut>)

private val drivingCategories = listOf(
    DrivingCategory("General", "general", listOf(WorkingShortcut.NAVIGATION, WorkingShortcut.AUDIO, WorkingShortcut.ROAD_INFORMATION)),
    DrivingCategory("Domino’s", "dominos", listOf(WorkingShortcut.DOMINOS, WorkingShortcut.SHIFT_TRACKER)),
    DrivingCategory("Gig Work", "gig", listOf(WorkingShortcut.GIG_TRACKER, WorkingShortcut.UBER, WorkingShortcut.DELIVEROO, WorkingShortcut.JUST_EAT)),
)

private data class DisplayRoadLimit(val mph: Int, val source: String)

private data class RoadExtract(val centre: WorkingRoadPoint, val until: Long, val roads: List<WorkingRoad>)

private const val YOUTUBE_MUSIC = "com.google.android.apps.youtube.music"

@Composable
internal fun NovaDrivingHome(host: NovaSystemHost, onExit: () -> Unit) {
    val context = LocalContext.current
    val config = remember(context) { NovaSystemConfig(context, "working-mode") }
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<WorkingState?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var permissionRevision by remember { mutableIntStateOf(0) }
    var requestedLocation by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        permissionRevision++
        requestedLocation = true
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] != true) message = "Choose Precise location for the GPS speedometer."
    }
    LaunchedEffect(config) {
        val result = withContext(Dispatchers.IO) { runCatching { WorkingState.decode(config.read()?.let(::JSONObject)) } }
        state = result.getOrNull()
        if (result.isFailure) message = "Saved shortcuts unavailable."
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var roadLookup by remember { mutableStateOf(false) }
    var speedBuddy by remember { mutableStateOf(false) }
    var confirmRoadLookup by remember { mutableStateOf(false) }
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                roadLookup = false
                speedBuddy = false
                confirmRoadLookup = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val location by workingLocation(true, permissionRevision, host.foregroundAllowed, roadLookup)
    val refreshClock by produceState(SystemClock.elapsedRealtime(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = SystemClock.elapsedRealtime()
                delay(1_000)
            }
        }
    }
    val foreground = host.foregroundAllowed()
    val speed = location.speed
    // A new GPS fix can arrive between ticks. Sample the clock after reading that fix.
    val now = maxOf(refreshClock, SystemClock.elapsedRealtime())
    val motion = speed?.isMoving(now)
    val moving = motion == true
    val stopped = motion == false
    val latestRoadFix = rememberUpdatedState(location.roadFix)
    val buddyLimit by produceState<SpeedBuddyLimit?>(null, speedBuddy, foreground, lifecycle) {
        value = null
        if (!speedBuddy || !foreground) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                while (host.foregroundAllowed()) {
                    value = withContext(Dispatchers.IO) { SpeedBuddyLiveLimit.read(context) }
                    delay(1_000)
                }
            } finally {
                value = null
            }
        }
    }
    val latestBuddyLimit = rememberUpdatedState(buddyLimit)
    val roadExtract by produceState<RoadExtract?>(null, roadLookup, foreground, lifecycle) {
        value = null
        if (!roadLookup || !foreground) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                var nextRequest = 0L
                var count = 0
                var failureBackoff = 60_000L
                while (count < 90) {
                    val checkTime = SystemClock.elapsedRealtime()
                    val fix = latestRoadFix.value?.takeIf { it.current(checkTime) }
                    val current = value
                    if (latestBuddyLimit.value?.isCurrent(checkTime) != true && fix != null && hasWorkingLocation(context) && host.foregroundAllowed() && checkTime >= nextRequest &&
                        (current == null || fix.point.distanceFrom(current.centre) > 260 || checkTime >= current.until)) {
                        val centre = fix.point.lookupCentre()
                        nextRequest = checkTime + 30_000
                        count++
                        try {
                            val roads = withContext(Dispatchers.IO) { fetchWorkingRoads(centre) }
                            failureBackoff = 60_000L
                            if (host.foregroundAllowed() && hasWorkingLocation(context)) {
                                value = RoadExtract(centre, checkTime + 15 * 60_000, roads)
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            nextRequest = checkTime + failureBackoff
                            failureBackoff = (failureBackoff * 2).coerceAtMost(240_000L)
                        }
                    }
                    delay(1_000)
                }
            } finally {
                value = null
            }
        }
    }
    val candidateLimit = remember(now, roadLookup, speedBuddy, buddyLimit, foreground, location.roadFix, roadExtract) {
        if (!foreground) return@remember null
        if (speedBuddy) buddyLimit?.takeIf { it.isCurrent(now) }?.let {
            return@remember DisplayRoadLimit(it.mph, "Speed Buddy")
        }
        val fix = location.roadFix?.takeIf { it.current(now) } ?: return@remember null
        val extract = roadExtract?.takeIf { now < it.until && fix.point.distanceFrom(it.centre) <= 300 }
            ?: return@remember null
        if (roadLookup && foreground && hasWorkingLocation(context)) matchWorkingRoadLimit(fix, extract.roads)?.let { DisplayRoadLimit(it, "Map") } else null
    }
    var displayedLimit by remember(candidateLimit) { mutableStateOf<DisplayRoadLimit?>(null) }
    LaunchedEffect(candidateLimit) {
        if (candidateLimit != null) {
            delay(3_000)
            displayedLimit = candidateLimit
        }
    }
    LaunchedEffect(foreground, stopped) {
        if (!foreground) {
            roadLookup = false
            speedBuddy = false
        }
        if (!foreground || !stopped) confirmRoadLookup = false
    }
    val media = remember(context) { ControlCentreMedia(context) }
    var playback by remember(media) { mutableStateOf<ControlPlayback?>(null) }
    LaunchedEffect(media, foreground) {
        if (foreground) media.watch(YOUTUBE_MUSIC).collect { playback = it }
        else playback = null
    }
    var parkedAction by remember { mutableStateOf<ParkedAction?>(null) }
    var requestedApp by remember { mutableStateOf<LauncherApp?>(null) }
    var saving by remember { mutableStateOf(false) }
    fun clearParkedAction() {
        parkedAction = null
        requestedApp = null
    }
    LaunchedEffect(foreground, moving, parkedAction) {
        if (!foreground || moving) clearParkedAction()
    }
    fun open(app: LauncherApp) {
        if (!host.launch(app)) message = "Unable to open ${app.label}."
    }
    fun parked(action: ParkedAction, app: LauncherApp? = null) {
        if (saving) return
        val motion = location.speed?.isMoving(SystemClock.elapsedRealtime())
        if (DrivingLaunchPolicy.canOfferParkedHandoff(host.foregroundAllowed(), motion) &&
            (action != ParkedAction.HANDOFF_APP || app != null)) {
            requestedApp = app
            parkedAction = action
        }
    }
    fun leave(openAfterParking: LauncherApp? = null) {
        val motion = location.speed?.isMoving(SystemClock.elapsedRealtime())
        // This is the explicit exit path, never an in-mode shortcut. Unknown GPS must not
        // strand a safely parked user in Driving Mode; known motion still rejects exit.
        if (saving || !DrivingLaunchPolicy.canOfferParkedHandoff(host.foregroundAllowed(), motion)) return
        saving = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val current = WorkingState.decode(config.read()?.let(::JSONObject))
                    if (current.active?.driving == true) {
                        val parked = current.leaveDriving()
                        config.write(parked.encode().toString())
                        check(WorkingState.decode(config.read()?.let(::JSONObject)) == parked) {
                            "Could not verify the saved parked shift"
                        }
                    }
                }
            }
            saving = false
            if (result.isFailure) message = "Could not close the shift’s driving session."
            else if (host.foregroundAllowed()) {
                val latestMotion = location.speed?.isMoving(SystemClock.elapsedRealtime())
                if (DrivingLaunchPolicy.canOfferParkedHandoff(host.foregroundAllowed(), latestMotion)) {
                    onExit()
                    openAfterParking?.let(::open)
                }
            }
        }
    }
    fun transport(action: ControlTransport) {
        val session = playback ?: return
        if (host.foregroundAllowed() && !media.send(session.session, action)) message = "YouTube Music controls unavailable."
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
    val visibleCategories = drivingCategories.map { category ->
        category.copy(slots = category.slots.filter { !it.isDrivingShortcut || state?.shortcuts?.get(it) == null || targets[it] != null })
    }.filter { it.slots.isNotEmpty() }

    val samsungInternet = host.apps.firstOrNull {
        it.profile == null && it.packageName in setOf("com.sec.android.app.sbrowser", "com.sec.android.app.sbrowser.beta")
    }
    val chatGpt = host.apps.firstOrNull { it.profile == null && it.packageName == "com.openai.chatgpt" }
    val whatsUp = host.apps.firstOrNull { it.component == LauncherBuiltIn.WHATS_UP.app(context.packageName).component }
    val parkedTargets = (drivingCategories.flatMap { it.slots }
        .filterNot { it.isDrivingShortcut }.mapNotNull { targets[it] } +
        listOfNotNull(whatsUp, samsungInternet, chatGpt)).distinctBy { it.component }


    NovaSurfaceBarAppearance()
    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        if (host.foregroundAllowed()) {
            android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
        }
        message = null
    }
    Surface(Modifier.fillMaxSize().testTag("driving-home")) {
        BoxWithConstraints(Modifier.fillMaxSize().novaScene().safeDrawingPadding()
            .padding(horizontal = 10.dp, vertical = 6.dp)) {
            val landscape = maxWidth >= 600.dp && maxHeight < 540.dp
            val compact = maxHeight < 630.dp
            val spacing = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
            val overflows = maxHeight < (if (landscape) 330.dp else 480.dp) || LocalDensity.current.fontScale > 1.3f
            val needsLocation = location.status == WorkingLocationStatus.PERMISSION
            val compactLocationAction = needsLocation && compact && !landscape
            val canRequestLocation = foreground && !moving
            val locationActionLabel = if (requestedLocation) "Open precise location settings" else "Allow precise GPS while parked"
            val instruments: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.DirectionsCar, null, Modifier.size(26.dp))
                        Text("Driving", style = MaterialTheme.typography.headlineSmall)
                    }
                    OutlinedButton({ parked(ParkedAction.EXIT) }, enabled = !moving && !saving && foreground,
                        modifier = Modifier.heightIn(min = 48.dp)) { Text("Leave Driving Mode") }
                }
                val speedCard = Modifier.fillMaxWidth().testTag("driving-speed")
                val instrument = if (compactLocationAction) {
                    speedCard.clickable(enabled = canRequestLocation, onClickLabel = locationActionLabel, role = Role.Button) {
                        parked(ParkedAction.LOCATION)
                    }
                } else {
                    speedCard
                }
                Surface(instrument, shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = .45f))) {
                    Row(Modifier.novaPanel(shape = RoundedCornerShape(28.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            val mph = location.displaySpeed?.mph(now)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(mph?.toString() ?: "—", fontWeight = FontWeight.Bold, fontSize = if (compact) 56.sp else 68.sp,
                                    lineHeight = if (compact) 58.sp else 70.sp)
                                Text("mph", style = MaterialTheme.typography.titleMedium)
                            }
                            val speedLabel = when {
                                mph != null && speed != null -> "Live GPS"
                                mph != null -> "GPS · last reading"
                                location.status == WorkingLocationStatus.RECEIVING -> "Waiting for GPS speed"
                                else -> location.status.description
                            }
                            val displayedStatus = if (compactLocationAction && canRequestLocation) {
                                locationActionLabel
                            } else {
                                speedLabel
                            }
                            Text(displayedStatus, style = MaterialTheme.typography.bodySmall)
                        }
                        val limitControl = Modifier.clickable(enabled = stopped && foreground,
                            onClickLabel = "Road limit sources", role = Role.Button) {
                            if (host.foregroundAllowed() && location.speed?.isMoving(SystemClock.elapsedRealtime()) == false) {
                                confirmRoadLookup = true
                            }
                        }
                        Column(limitControl.testTag("driving-road-limit"), horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(Modifier.size(60.dp), shape = CircleShape, color = Color.White,
                                contentColor = Color.Black, border = BorderStroke(6.dp, Color(0xffc31822))) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(displayedLimit?.mph?.toString() ?: "?", fontSize = 32.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(when {
                                displayedLimit != null -> "${displayedLimit?.source} · mph"
                                candidateLimit != null -> "Limit changing"
                                else -> "Limit unknown"
                            }, style = MaterialTheme.typography.labelMedium)
                            if (roadLookup) Text("© OpenStreetMap", style = MaterialTheme.typography.labelSmall)
                            else if (stopped) Text("Limit sources", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                if (needsLocation && !compactLocationAction) {
                    OutlinedButton({ parked(ParkedAction.LOCATION) }, enabled = canRequestLocation,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(locationActionLabel)
                    }
                }
                Surface(Modifier.fillMaxWidth().testTag("driving-youtube-music"), shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(playback?.title ?: "YouTube Music", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleSmall)
                            Text(playback?.artist ?: if (playback == null) "No active playback" else "Now playing",
                                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton({ transport(ControlTransport.PREVIOUS) },
                            enabled = foreground && playback?.actions?.contains(ControlTransport.PREVIOUS) == true) {
                            Icon(Icons.Default.SkipPrevious, "Previous track")
                        }
                        FilledIconButton({ transport(ControlTransport.PLAY_PAUSE) },
                            enabled = foreground && playback?.actions?.contains(ControlTransport.PLAY_PAUSE) == true) {
                            Icon(if (playback?.playing == true) Icons.Default.Pause else Icons.Default.PlayArrow, "Play / pause")
                        }
                        IconButton({ transport(ControlTransport.NEXT) },
                            enabled = foreground && playback?.actions?.contains(ControlTransport.NEXT) == true) {
                            Icon(Icons.Default.SkipNext, "Next track")
                        }
                    }
                }
            }
            val shortcuts: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier, verticalArrangement = spacing) {
                    visibleCategories.forEach { category ->
                        Text(category.title, style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.testTag("driving-category-${category.id}"))
                        Row(Modifier.fillMaxWidth().then(if (overflows) Modifier else Modifier.weight(1f)),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            category.slots.forEach { slot ->
                                val app = targets[slot]
                                val allowedWhileMoving = app != null && slot.allowedInDriving(app.packageName)
                                val launch = DrivingLaunchPolicy.action(app != null, allowedWhileMoving, foreground, motion)
                                DrivingTile(slot, app, launch != DrivingLaunchAction.BLOCKED && !saving,
                                    parkedOnly = app != null && !allowedWhileMoving,
                                    modifier = Modifier.weight(1f), compact = compact, fillHeight = !overflows) {
                                    if (app != null) {
                                        // Recheck actual foreground and latest fix on tap, not the displayed state.
                                        when (DrivingLaunchPolicy.action(true, allowedWhileMoving, host.foregroundAllowed(),
                                            location.speed?.isMoving(SystemClock.elapsedRealtime()))) {
                                            DrivingLaunchAction.DIRECT -> open(app)
                                            DrivingLaunchAction.PARKED_HANDOFF -> parked(ParkedAction.HANDOFF_APP, app)
                                            DrivingLaunchAction.BLOCKED -> Unit
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val communicationBar: @Composable () -> Unit = {
                Text("Communication", style = MaterialTheme.typography.titleSmall)
                fun parkedShortcut(app: LauncherApp?): (() -> Unit)? =
                    app?.takeIf { !saving && DrivingLaunchPolicy.canOfferParkedHandoff(foreground, motion) }
                        ?.let { target -> { parked(ParkedAction.HANDOFF_APP, target) } }
                val communication = listOf(
                    Triple("Phone", Icons.Default.Phone, if (foreground) host.actions.emergencyPhone else null),
                    Triple("What’s Up", Icons.Default.ChatBubble, parkedShortcut(whatsUp)),
                    Triple("Samsung Internet", Icons.Default.Language, parkedShortcut(samsungInternet)),
                    Triple("ChatGPT", Icons.Default.Chat, parkedShortcut(chatGpt)),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    communication.forEach { (label, icon, action) ->
                        val parkedOnly = label != "Phone"
                        FilledTonalButton(onClick = { action?.invoke() }, enabled = action != null,
                            modifier = Modifier.weight(1f).heightIn(min = if (compact) 54.dp else 62.dp).semantics {
                                if (label == "Phone") contentDescription = "Emergency phone"
                                if (parkedOnly) stateDescription = "Parked handoff — leave Driving Mode"
                            }, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Icon(icon, null, Modifier.size(16.dp))
                                Text(label, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
            Column(Modifier.fillMaxSize(), verticalArrangement = spacing) {
                val body = Modifier.fillMaxWidth().weight(1f)
                    .then(if (overflows) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                if (landscape) {
                    Row(body, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(.9f), verticalArrangement = spacing) { instruments() }
                        shortcuts(Modifier.weight(1.25f).then(if (overflows) Modifier else Modifier.fillMaxHeight()))
                    }
                } else {
                    Column(body, verticalArrangement = spacing) {
                        instruments()
                        shortcuts(Modifier.fillMaxWidth().then(if (overflows) Modifier else Modifier.weight(1f)))
                    }
                }
                // Measure the communication bar before the dashboard so emergency access
                // survives even in a short window or at a large Android font scale.
                communicationBar()
            }
        }
    }
    if (confirmRoadLookup && foreground && stopped) {
        var enableBuddy by remember { mutableStateOf(speedBuddy) }
        var enableMap by remember { mutableStateOf(roadLookup) }
        AlertDialog(
            onDismissRequest = { confirmRoadLookup = false },
            title = { Text("Road limit sources") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(enableBuddy, { enableBuddy = it })
                        Text("Read the current limit from Speed Buddy")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(enableMap, { enableMap = it })
                        Text("Allow online map fallback")
                    }
                    Text("Speed Buddy shares the current limit from its active driving session. The map sends a rounded area to ovp.dresel.systems. Follow posted signs. Map data © OpenStreetMap contributors, ODbL.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (host.foregroundAllowed() && location.speed?.isMoving(SystemClock.elapsedRealtime()) == false) {
                        speedBuddy = enableBuddy
                        roadLookup = enableMap
                    }
                    confirmRoadLookup = false
                }) { Text("Apply for this drive") }
            },
            dismissButton = { TextButton(onClick = { confirmRoadLookup = false }) { Text("Cancel") } },
        )
    }
    parkedAction?.takeIf { foreground && !moving }?.let { action ->
        val handoff = requestedApp?.takeIf { action == ParkedAction.HANDOFF_APP }
        AlertDialog(onDismissRequest = ::clearParkedAction, title = { Text("Parked?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Continue only after parking safely.")
                    if (action == ParkedAction.EXIT && parkedTargets.isNotEmpty()) {
                        Text("Leave now and open an app. Your active shift stays saved.")
                        Column(Modifier.heightIn(max = 210.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            parkedTargets.forEach { app ->
                                OutlinedButton(enabled = !saving, onClick = {
                                    clearParkedAction()
                                    leave(app)
                                }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                    Text("Leave and open ${app.label}")
                                }
                            }
                        }
                    }
                    if (handoff != null) {
                        Text("Leave Driving Mode and open ${handoff.label}. Your shift stays active.")
                        if (!stopped) Text("GPS cannot confirm that you are stationary.")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = requestedApp
                    clearParkedAction()
                    val motion = location.speed?.isMoving(SystemClock.elapsedRealtime())
                    if (DrivingLaunchPolicy.canOfferParkedHandoff(host.foregroundAllowed(), motion)) {
                        when (action) {
                            ParkedAction.EXIT -> leave()
                            ParkedAction.LOCATION -> {
                                if (requestedLocation) {
                                    runCatching {
                                        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            android.net.Uri.fromParts("package", context.packageName, null)))
                                    }.onFailure { message = "Open Android app settings to change location access." }
                                } else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                            }
                            ParkedAction.HANDOFF_APP -> target?.let(::leave)
                        }
                    }
                }) { Text("I’m parked") }
            }, dismissButton = { TextButton(onClick = ::clearParkedAction) { Text("Cancel") } })
    }
}

@Composable
private fun DrivingTile(
    slot: WorkingShortcut,
    app: LauncherApp?,
    enabled: Boolean,
    parkedOnly: Boolean,
    modifier: Modifier,
    compact: Boolean,
    fillHeight: Boolean,
    open: () -> Unit,
) {
    val label = when (slot) {
        WorkingShortcut.DOMINOS -> "Domino’s"
        WorkingShortcut.NAVIGATION -> app?.label ?: slot.label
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
        modifier = modifier.testTag("driving-shortcut-${slot.name.lowercase()}").semantics {
            if (parkedOnly) stateDescription = "Parked handoff — leave Driving Mode"
            else if (app == null) stateDescription = "Unavailable"
        }) {
        Box(Modifier.then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
            .heightIn(min = if (compact) 60.dp else 80.dp).padding(4.dp)) {
            Column(Modifier.fillMaxWidth().align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (app != null) LauncherAppIcon(app, Modifier.size(if (compact) 24.dp else 34.dp))
                else Icon(fallback, null, Modifier.size(if (compact) 24.dp else 34.dp), tint = MaterialTheme.colorScheme.outline)
                Text(label, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
