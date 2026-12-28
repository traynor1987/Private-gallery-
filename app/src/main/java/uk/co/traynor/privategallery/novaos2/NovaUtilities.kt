package uk.co.traynor.privategallery.novaos2

import uk.co.traynor.privategallery.ui.NovaCompactCard
import uk.co.traynor.privategallery.ui.NovaCompactRow
import uk.co.traynor.privategallery.ui.NovaCompactDivider
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Description

import android.app.AppOpsManager
import android.os.Handler
import android.os.Looper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.core.home2.NovaCoreApp
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryGuardian
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import uk.co.traynor.privategallery.home2.CoreWorkspaceHeader
import uk.co.traynor.privategallery.launcher.LauncherSmartTracking
import uk.co.traynor.privategallery.ui.GalleryAlertDialog
import uk.co.traynor.privategallery.ui.LocalNovaPremium
import uk.co.traynor.privategallery.ui.NovaPanelAction
import uk.co.traynor.privategallery.ui.NovaSegment
import uk.co.traynor.privategallery.ui.NovaSegments
import uk.co.traynor.privategallery.ui.novaPanel
import uk.co.traynor.privategallery.ui.novaScene

internal val novaCoreUtilityDescriptions = mapOf(
    NovaCoreApp.NOTES to "Notebooks, checklists and private notes",
    NovaCoreApp.TASKS to "Due dates, priorities and reminders",
    NovaCoreApp.CALENDAR to "Local events and schedule",
    NovaCoreApp.FILES to "Find and organise permitted documents",
    NovaCoreApp.CLIPBOARD to "Save and reuse snippets you choose",
)

@Composable
internal fun NovaUtilities(host: NovaSystemHost) {
    val context = LocalContext.current
    var updateSummary by rememberSaveable { mutableStateOf(false) }
    var utilityQuery by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableStateOf<UpdateSummary?>(null) }
    var versionLoaded by remember { mutableStateOf(false) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    LaunchedEffect(lifecycle, context) {
        if (!lifecycle.isAtLeast(Lifecycle.State.RESUMED) || !host.foregroundAllowed()) return@LaunchedEffect
        version = withContext(Dispatchers.IO) { runCatching {
            val installed = context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            val history = runCatching {
                NovaUpdateHistory.recordObserved(NovaSystemConfig(context, "observed-updates"), installed)
            }.getOrNull()
            UpdateSummary("${installed.versionName.orEmpty()} · Build ${installed.longVersionCode}", installed.lastUpdateTime,
                history)
        }.getOrNull() }
        versionLoaded = true
    }
    fun usageApps(): Map<String, String> {
        val excluded = LauncherSmartTracking(context).state.value.excluded
        val excludedPackages = host.apps.filter { it.component in excluded }.map { it.packageName }.toSet()
        return host.apps.asSequence().filter { app ->
            app.profileSerial == null && app.packageName != context.packageName &&
                !app.packageName.startsWith("nova:") && app.packageName !in excludedPackages &&
                host.decisions[app.component]?.canLaunch != false
        }.associate { it.packageName to it.label }
    }
    val workingEnabled = NovaSystemId.WORKING in host.available
    val items = novaCoreUtilityDescriptions.map { (app, caption) ->
        UtilityItem(app.label, caption) { host.openCoreApp(app) }
    } + listOf(
        UtilityItem("Nova Contacts", "Search and dial device contacts") {
            host.foregroundAllowed() && openNovaPrimaryPresentation(context) { space, back, canUse ->
                NovaContactDirectory(space, back, canUse)
            }
        },
        UtilityItem("Nova Share Hub", "Save or share text you review") {
            host.foregroundAllowed() && openNovaPrimaryPresentation(context) { space, back, canUse ->
                NovaShareHub(space, null, back, canUse)
            }
        },
        UtilityItem("Nova App Usage", "Review observed screen time on this device") {
            host.foregroundAllowed() && openNovaPrimaryPresentation(context) { space, back, canUse ->
                NovaAppUsage(space, usageApps(), workingEnabled, back, canUse)
            }
        },
        UtilityItem("Nova Update Centre", "Installed versions and verified updater") {
            updateSummary = true
            true
        },
        UtilityItem("Nova Storage Intelligence", "Review storage and local cleanup suggestions") {
            host.foregroundAllowed() && openNovaPrimaryPresentation(context) { space, back, canUse ->
                NovaStorageWorkspace(space, usageApps(), workingEnabled, back, canUse)
            }
        },
    )
    BackHandler(enabled = updateSummary) { updateSummary = false }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("nova-utilities"),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (updateSummary) {
            TextButton(onClick = { updateSummary = false; error = null }) { Text("Back to utilities") }
            NovaUpdateSummary(version, versionLoaded) {
                error = if (host.openUpdates()) null else "Updates & About could not be opened."
            }
        } else {
            NovaSystemOverview("On-device tools", "Find local tools, privacy controls and updates.", Icons.Default.Settings)
            androidx.compose.material3.OutlinedTextField(utilityQuery, { utilityQuery = it.take(100) },
                label = { Text("Find a utility") }, singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                modifier = Modifier.fillMaxWidth())
            val query = utilityQuery.trim()
            val matches = items.filter { it.name.contains(query, ignoreCase = true) || it.detail.contains(query, ignoreCase = true) }
            if (matches.isEmpty()) Text("No utilities match this search.")
            else UtilitiesGrid(matches, host.wide) { name -> error = "Could not open $name here." }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
internal fun NovaStorageWorkspace(
    space: SpaceContext, apps: Map<String, String>, workingEnabled: Boolean, onBack: () -> Unit, canUse: () -> Boolean,
) {
    var reviewingApps by remember { mutableStateOf(false) }
    BackHandler(enabled = reviewingApps) { reviewingApps = false }
    if (reviewingApps) {
        NovaAppUsage(space, apps, workingEnabled, { reviewingApps = false }, canUse, initialDays = 7)
    } else {
        NovaStorageIntelligence(space, onBack, canUse) { reviewingApps = true }
    }
}

@Composable
internal fun NovaUtilityWorkspaceSurface(
    title: String, backEnabled: Boolean, onBack: () -> Unit, modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    NovaSurfaceBarAppearance()
    Surface(modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
        Box(Modifier.fillMaxSize().novaScene().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).testTag("nova-utility-title-area")) {
                    CoreWorkspaceHeader(title, backEnabled, onBack)
                }
                content()
            }
        }
    }
}

internal data class UtilityItem(val name: String, val detail: String, val open: () -> Boolean)

@Composable
internal fun UtilitiesGrid(items: List<UtilityItem>, wide: Boolean, onUnavailable: (String) -> Unit) {
    if (items.isEmpty()) return
    val columns = if (wide) 2 else 1
    NovaCompactCard {
        items.chunked(columns).forEachIndexed { index, row ->
            if (index > 0) NovaCompactDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { item ->
                    val icon = when (item.name) {
                        "Nova Calendar" -> Icons.Default.DateRange
                        "Nova Update Centre" -> Icons.Default.Settings
                        "Nova Contacts" -> Icons.Default.Contacts
                        "Nova Share Hub" -> Icons.Default.Share
                        "Nova Storage Intelligence" -> Icons.Default.Storage
                        "Nova App Usage" -> Icons.Default.AccessTime
                        "Nova Notes" -> Icons.Default.Description
                        else -> Icons.Default.Apps
                    }
                    NovaCompactRow(item.name, item.detail, icon, Modifier.weight(1f),
                        onClick = { if (!item.open()) onUnavailable(item.name) })
                }
                if (row.size < columns) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            }
        }
    }
}

private data class UpdateSummary(val installed: String, val updatedAt: Long, val history: List<NovaObservedVersion>?)

@Composable
private fun NovaUpdateSummary(summary: UpdateSummary?, loaded: Boolean, openVerifiedUpdater: () -> Unit) {
    NovaSystemSection("Installed NovaOS") {
        Text(summary?.installed ?: if (loaded) "Installed version unavailable" else "Reading installed version…")
        summary?.updatedAt?.takeIf { it > 0 }?.let { Text("Last Android package update · ${localUpdateDate(it)}") }
        Button(onClick = openVerifiedUpdater) { Text("Open Updates & About") }
    }
    NovaSystemSection("Observed version history") {
        val log = summary?.history
        when {
            log == null -> Text(if (loaded) "Installed version history unavailable." else "Reading installed versions…")
            log.isEmpty() -> Text("No installed versions have been observed yet.")
            else -> for (item in log) Text("${item.version} · Build ${item.build} · ${localUpdateDate(item.installedAt)}")
        }
    }
}

private fun localUpdateDate(whenMs: Long): String = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    .format(Instant.ofEpochMilli(whenMs).atZone(ZoneId.systemDefault()))

private data class ScreenTimeSummary(
    val usage: NovaUsageReport?,
    val sanctuarySessions: Int,
    val sanctuaryMillis: Long,
    val lastShiftMillis: Long?,
    val appsToReview: List<NovaUsageReviewApp>,
)

internal data class NovaUsageReviewApp(val packageName: String, val label: String)

internal fun novaUsageReviewApps(
    apps: Map<String, String>,
    usage: NovaUsageReport?,
    days: Int,
    start: Long,
    installedAt: (String) -> Long?,
): List<NovaUsageReviewApp> {
    if (days != 7 || usage == null || usage.dailyMillis.isEmpty()) return emptyList()
    return apps.entries.asSequence()
        .filter { (id, _) -> id !in usage.appMillis && (installedAt(id) ?: 0L) in 1..start }
        .map { NovaUsageReviewApp(it.key, it.value) }
        .sortedWith(compareBy(NovaUsageReviewApp::label, NovaUsageReviewApp::packageName))
        .take(12)
        .toList()
}

internal fun novaLastShiftMillis(value: String?): Long? = runCatching {
    val record = JSONObject(value ?: return null)
    if (record.getInt("version") != 1) return null
    val duration = record.optJSONObject("previous")?.opt("duration")
    when (duration) {
        is Long -> duration
        is Int -> duration.toLong()
        else -> null
    }?.takeIf { it in 0..64_800_000L }
}.getOrNull()

@Composable
private fun NovaAppUsage(
    space: SpaceContext, apps: Map<String, String>, workingEnabled: Boolean, onBack: () -> Unit,
    canUse: () -> Boolean, initialDays: Int = 1,
) {
    val context = LocalContext.current
    val ownerLifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycle by ownerLifecycle.currentStateAsState()
    val resumed = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    var days by rememberSaveable { mutableIntStateOf(initialDays) }
    var permission by remember(space, context, ownerLifecycle) { mutableStateOf(SanctuaryGuardian.hasUsageAccess(context)) }
    var request by remember(space, context, ownerLifecycle) { mutableStateOf<NovaUsageReadPolicy.Request?>(null) }
    var report by remember(space, context, ownerLifecycle) { mutableStateOf<ScreenTimeSummary?>(null) }
    var reportRequest by remember(space, context, ownerLifecycle) { mutableStateOf<NovaUsageReadPolicy.Request?>(null) }
    var loading by remember(space, context, ownerLifecycle) { mutableStateOf(false) }
    var failed by remember(space, context, ownerLifecycle) { mutableStateOf(false) }
    var message by remember(space, context, ownerLifecycle) { mutableStateOf<String?>(null) }
    val showDetails = resumed && space.spaceId == "primary" && space.current() && canUse()
    val liveCanUse by rememberUpdatedState(canUse)
    val liveResumed by rememberUpdatedState(resumed)
    val liveApps by rememberUpdatedState(apps)
    val routeLive = remember(space, context, ownerLifecycle) { java.util.concurrent.atomic.AtomicBoolean(true) }
    fun retire() {
        request = null
        report = null
        reportRequest = null
        loading = false
        failed = false
    }
    fun stillCurrent(issued: NovaUsageReadPolicy.Request?): Boolean =
        routeLive.get() && issued != null && request === issued && NovaUsageReadPolicy.matches(
            issued, days, liveApps.keys, SanctuaryGuardian.hasUsageAccess(context),
            space.spaceId == "primary" && space.current() && liveResumed && ownerLifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && liveCanUse()
        )
    fun choosePeriod(value: Int) {
        if (days != value) {
            retire()
            days = value
        }
    }
    DisposableEffect(space, context, ownerLifecycle) {
        routeLive.set(true)
        val active = java.util.concurrent.atomic.AtomicBoolean(true)
        val handler = Handler(Looper.getMainLooper())
        val appOps = context.getSystemService(AppOpsManager::class.java)
        val listener = AppOpsManager.OnOpChangedListener { op, pkg ->
            if (op == AppOpsManager.OPSTR_GET_USAGE_STATS && pkg == context.packageName) {
                handler.post {
                    if (active.get()) {
                        retire()
                        permission = SanctuaryGuardian.hasUsageAccess(context)
                    }
                }
            }
        }
        val watching = runCatching {
            if (appOps == null) false else {
                appOps.startWatchingMode(AppOpsManager.OPSTR_GET_USAGE_STATS, context.packageName, listener)
                true
            }
        }.getOrDefault(false)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) retire()
        }
        ownerLifecycle.addObserver(observer)
        onDispose {
            routeLive.set(false)
            active.set(false)
            ownerLifecycle.removeObserver(observer)
            if (watching) runCatching { appOps?.stopWatchingMode(listener) }
        }
    }
    // No new read on returning from Android Settings, permission change, period selection,
    // activity pause or loss of the authenticated space. A new explicit press is required.
    LaunchedEffect(space, context, resumed, apps, showDetails) {
        if (!showDetails || !resumed) {
            retire()
            return@LaunchedEffect
        }
        while (true) {
            val granted = SanctuaryGuardian.hasUsageAccess(context)
            if (permission != granted || !liveCanUse() ||
                (request != null && !stillCurrent(request))) retire()
            permission = granted
            if (!space.current() || !liveCanUse()) break
            kotlinx.coroutines.delay(500)
        }
    }
    LaunchedEffect(space, context, request, days, showDetails, permission, apps) {
        val issued = request ?: return@LaunchedEffect
        if (!stillCurrent(issued)) { retire(); return@LaunchedEffect }
        val selectedApps = apps.toMap()
        report = null
        reportRequest = null
        failed = false
        loading = true
        try {
            val snapshot = withContext(Dispatchers.IO) {
                runCatching {
                    if (!stillCurrent(issued)) return@runCatching null
                    val zone = ZoneId.systemDefault()
                    val end = System.currentTimeMillis()
                    val start = Instant.ofEpochMilli(end).atZone(zone).toLocalDate()
                        .minusDays(issued.days() - 1L).atStartOfDay(zone).toInstant().toEpochMilli()
                    val sessions = SanctuaryStore.get(context).history().filter { it.startedAt < end && it.endedAt > start }
                    val time = sessions.sumOf { (minOf(end, it.endedAt) - maxOf(start, it.startedAt)).coerceAtLeast(0L) }
                    val exclusions = sessions.map { NovaUsageExclusion(it.startedAt, it.endedAt) }
                    val usage = if (issued.permission() && selectedApps.isNotEmpty() && stillCurrent(issued)) {
                        queryNovaUsage(context, start, end, selectedApps.keys, zone, exclusions) { stillCurrent(issued) }
                    } else null
                    val lastShift = if (workingEnabled && stillCurrent(issued)) runCatching {
                        novaLastShiftMillis(NovaSystemConfig(context, "working-mode").read())
                    }.getOrNull() else null
                    val appsToReview = if (stillCurrent(issued)) novaUsageReviewApps(selectedApps, usage, issued.days(), start) { packageName ->
                        runCatching {
                            context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
                                .firstInstallTime
                        }.getOrNull()
                    } else emptyList()
                    ScreenTimeSummary(usage, sessions.size, time, lastShift, appsToReview)
                }.getOrNull()
            }
            withContext(Dispatchers.Main.immediate) {
                if (stillCurrent(issued)) space.publishIfCurrent {
                    if (request === issued && liveResumed) {
                        report = snapshot
                        reportRequest = issued
                        failed = snapshot == null
                    }
                }
            }
        } finally { if (request === issued) loading = false }
    }
    val currentReport = report?.takeIf { showDetails && stillCurrent(reportRequest) }

    NovaUtilityWorkspaceSurface("Nova App Usage", true, onBack, Modifier.testTag("nova-app-usage")) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
            .padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            NovaSystemOverview("Activity on this device", "Foreground time and saved history", Icons.Default.DateRange)
            NovaSystemSection("On-device activity") {
                Text("Read Android foreground events on request. You can save daily totals to Primary Space.")
                if (LocalNovaPremium.current) {
                    NovaSegments(if (days == 1) "Today" else "Last 7 days", listOf(
                        NovaSegment("Today", Icons.Default.DateRange, { choosePeriod(1) }),
                        NovaSegment("Last 7 days", Icons.Default.DateRange, { choosePeriod(7) }),
                    ))
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = days == 1, onClick = { choosePeriod(1) }, label = { Text("Today") })
                        FilterChip(selected = days == 7, onClick = { choosePeriod(7) }, label = { Text("Last 7 days") })
                    }
                }
                Text(if (permission) "Android Usage Access is on." else "Android Usage Access is off.", modifier = Modifier.testTag("nova-usage-permission-status"))
                OutlinedButton(enabled = showDetails, onClick = {
                    if (!space.current() || !liveResumed || !liveCanUse()) return@OutlinedButton
                    retire()
                    if (runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }.isFailure) {
                        message = "Android Usage Access settings are unavailable."
                    } else message = null
                }) { Text(if (permission) "Manage or revoke Usage Access" else "Open Usage Access settings") }
                Button(onClick = {
                    if (space.current() && liveResumed && liveCanUse()) {
                        retire()
                        val granted = SanctuaryGuardian.hasUsageAccess(context)
                        permission = granted
                        request = NovaUsageReadPolicy.Request(days, liveApps.keys, granted)
                    }
                }, enabled = showDetails && !loading) {
                    Text(if (currentReport == null) "Read activity for this period" else "Refresh this period")
                }
                if (loading) Text("Reading activity…")
                if (request != null) TextButton(onClick = { retire() }, modifier = Modifier.testTag("nova-usage-clear-review")) { Text("Clear review") }
                if (failed) Text("Activity could not be read.")
                message?.let { Text(it) }
            }
            if (showDetails) SavedUsageTotals(space, currentReport?.usage?.dailyMillis.orEmpty(), { space.current() && liveResumed && liveCanUse() }, reportRequest) { issued ->
                reportRequest === issued && stillCurrent(issued) && issued?.permission() == true
            }
            currentReport?.let { snapshot ->
                NovaSystemSection("Screen time") {
                    when {
                        !permission -> Text("Android Usage Access is off.")
                        snapshot.usage == null -> Text("No screen-time data is available for the selected apps.")
                        snapshot.usage.dailyMillis.isEmpty() -> Text("No confirmed foreground time was observed in this period.")
                        else -> {
                            Text("${utilityDuration(snapshot.usage.dailyMillis.values.sum())} observed across visible apps")
                            Text("Android may omit events outside its retention window.", style = MaterialTheme.typography.bodySmall)
                            val daily = snapshot.usage.dailyMillis.toSortedMap()
                            val busiestDay = daily.values.maxOrNull() ?: 0L
                            if (days > 1) Text("Observed time by day", style = MaterialTheme.typography.titleSmall)
                            for ((date, time) in daily) {
                                val label = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                                if (days > 1) NovaSystemMetricBar(label, utilityDuration(time), time, busiestDay)
                                else Text("$label · ${utilityDuration(time)}")
                            }
                            val ranked = snapshot.usage.appMillis.entries.sortedByDescending { it.value }.take(12)
                            if (ranked.isNotEmpty()) Text("Most observed apps", style = MaterialTheme.typography.titleSmall)
                            for ((id, time) in ranked) {
                                NovaSystemMetricBar(apps[id] ?: id, utilityDuration(time), time, ranked.first().value)
                            }
                        }
                    }
                }
                if (permission && snapshot.appsToReview.isNotEmpty()) NovaSystemSection("Apps to review") {
                    Text("No foreground time was observed for these apps in the selected week. Android may omit activity, including background use.")
                    snapshot.appsToReview.forEach { app ->
                        Text(app.label, style = MaterialTheme.typography.titleSmall)
                        Text(app.packageName, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                        NovaPanelAction("Open app settings", Icons.Default.Settings, onClick = {
                            if (!stillCurrent(reportRequest) || !SanctuaryGuardian.hasUsageAccess(context)) return@NovaPanelAction
                            retire()
                            val settings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", app.packageName, null))
                            message = if (runCatching { context.startActivity(settings) }.isSuccess) null
                                else "Android app settings could not be opened."
                        })
                    }
                }
                NovaSystemSection("Sanctuary") {
                    Text("${snapshot.sanctuarySessions} completed sessions · ${utilityDuration(snapshot.sanctuaryMillis)}")
                }
                if (workingEnabled) NovaSystemSection("Working Mode") {
                    Text(snapshot.lastShiftMillis?.let { "Last completed shift · ${utilityDuration(it)}" }
                        ?: "Completed shift duration is unavailable.")
                }
            }
        }
    }
}

@Composable
private fun SavedUsageTotals(space: SpaceContext, daily: Map<LocalDate, Long>, canUse: () -> Boolean, review: NovaUsageReadPolicy.Request?, allowSave: (NovaUsageReadPolicy.Request?) -> Boolean) {
    val scope = rememberCoroutineScope()
    var history by remember(space) { mutableStateOf<Map<LocalDate, Long>?>(null) }
    var busy by remember(space) { mutableStateOf(true) }
    var confirmClear by remember(space) { mutableStateOf(false) }
    var message by remember(space) { mutableStateOf<String?>(null) }
    LaunchedEffect(space) {
        val result = withContext(Dispatchers.IO) { runCatching { NovaUsageHistory.read(space) } }
        // Compose test/application coroutine contexts need not resume on the Android main looper.
        // The EvidenceAccess publication fence still requires Main and rechecks live authority.
        withContext(Dispatchers.Main.immediate) {
            if (canUse()) space.publishIfCurrent {
                history = result.getOrNull()
                if (result.isFailure) message = "Saved activity history is unavailable."
                busy = false
            }
        }
    }
    fun update(clear: Boolean) {
        val selectedReview = review
        val selectedDaily = daily.toMap()
        if (busy || !canUse() || (!clear && !allowSave(selectedReview))) return
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching {
                if (clear) {
                    NovaUsageHistory.clear(space, canUse)
                    emptyMap()
                } else {
                    NovaUsageHistory.save(space, selectedDaily, allowed = {
                        canUse() && allowSave(selectedReview) && SanctuaryGuardian.hasUsageAccess(space.baseContext)
                    })
                }
            } }
            withContext(Dispatchers.Main.immediate) {
                if (canUse()) space.publishIfCurrent {
                    result.onSuccess { history = it }
                    message = when {
                        result.isFailure -> "Saved activity history could not be updated."
                        clear -> "Saved totals deleted."
                        else -> "Daily totals saved."
                    }
                    busy = false
                }
            }
        }
    }
    NovaSystemSection("Saved daily totals") {
        Text("Save up to 31 observed dates on this device. Saving again replaces the totals for those dates.")
        OutlinedButton(onClick = { update(false) }, enabled = !busy && history != null && daily.isNotEmpty() && allowSave(review)) {
            Text("Save observed totals")
        }
        history?.entries?.sortedByDescending { it.key }?.forEach { (day, millis) ->
            Text("${day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))} · ${utilityDuration(millis)}")
        }
        if (history?.isEmpty() == true) Text("No saved totals.")
        if (!history.isNullOrEmpty()) TextButton(onClick = { confirmClear = true }, enabled = !busy) {
            Text("Delete saved totals")
        }
        message?.let { Text(it) }
    }
    if (confirmClear) GalleryAlertDialog(onDismissRequest = { confirmClear = false },
        title = { Text("Delete saved daily totals?") },
        text = { Text("This clears the activity history you saved in NovaOS.") },
        confirmButton = { TextButton({ confirmClear = false; update(true) }) { Text("Delete") } },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } })
}
