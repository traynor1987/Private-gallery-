package uk.co.traynor.privategallery.home2

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.database.Cursor
import android.os.CancellationSignal
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicBoolean
import android.provider.CalendarContract.Instances
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed

internal data class NovaCalendarDayWindow(val begin: Long, val end: Long) {
    fun overlaps(start: Long, finish: Long) =
        NovaAndroidCalendarRangePolicy.overlaps(begin, end, start, finish)
}

internal fun calendarDayWindow(day: LocalDate, zone: ZoneId) = NovaCalendarDayWindow(
    day.atStartOfDay(zone).toInstant().toEpochMilli(),
    day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
)

internal data class DeviceOccurrence(val title: String, val time: String)
internal data class DeviceDay(val events: List<DeviceOccurrence>, val truncated: Boolean)
internal data class DeviceCalendarRange(val days: Map<LocalDate, DeviceDay>, val incomplete: Boolean) {
    fun day(day: LocalDate, query: String): DeviceDay {
        val value = days[day] ?: DeviceDay(emptyList(), false)
        return DeviceDay(value.events.filter { it.title.contains(query.trim(), ignoreCase = true) }, value.truncated)
    }
}
internal data class AndroidCalendarPresentation(
    val availability: NovaAndroidCalendarRangePolicy.Availability,
    val report: DeviceCalendarRange? = null,
)

private fun SpaceContext.calendarPermitted() =
    !BuildConfig.NOVAOS_TEST_EDITION && spaceId == "primary" && current() && intelligencePrivateAllowed(baseContext.applicationContext) &&
        checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

private fun readAndroidCalendarRange(space: SpaceContext, dates: List<LocalDate>, zone: ZoneId,
    signal: CancellationSignal, authorized: () -> Boolean): DeviceCalendarRange {
    check(authorized() && space.calendarPermitted())
    require(NovaAndroidCalendarRangePolicy.validDates(dates))
    val timed = dates.associateWith { calendarDayWindow(it, zone) }
    // Android all-day boundaries are UTC midnight, including west/east of UTC.
    val allDay = dates.associateWith { calendarDayWindow(it, ZoneOffset.UTC) }
    val uri = Instances.CONTENT_URI.buildUpon().also {
        ContentUris.appendId(it, minOf(timed.getValue(dates.first()).begin, allDay.getValue(dates.first()).begin))
        ContentUris.appendId(it, maxOf(timed.getValue(dates.last()).end, allDay.getValue(dates.last()).end))
    }.build()
    val projection = arrayOf(Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.TITLE)
    signal.throwIfCanceled()
    check(authorized() && space.calendarPermitted())
    val result = checkNotNull(space.contentResolver.query(uri, projection, "${Instances.VISIBLE} = ?", arrayOf("1"),
        "${Instances.BEGIN} ASC", signal)).use { rows ->
        androidCalendarRangeRows(rows, timed, allDay, zone) {
            signal.throwIfCanceled()
            authorized() && space.calendarPermitted()
        }
    }
    signal.throwIfCanceled()
    check(authorized() && space.calendarPermitted())
    return result
}

/** The same bounded projector is used for all visible dates; no duplicate per-day provider queries. */
internal fun androidCalendarRangeRows(
    rows: Cursor, timed: Map<LocalDate, NovaCalendarDayWindow>, allDay: Map<LocalDate, NovaCalendarDayWindow>,
    zone: ZoneId, permitted: () -> Boolean,
): DeviceCalendarRange {
    require(NovaAndroidCalendarRangePolicy.validDates(timed.keys.toList()) && timed.keys == allDay.keys)
    val events = timed.keys.associateWith { mutableListOf<DeviceOccurrence>() }
    val truncated = mutableSetOf<LocalDate>()
    val format = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    var processed = 0
    var incomplete = false
    while (rows.moveToNext()) {
        check(permitted())
        if (processed++ >= NovaAndroidCalendarRangePolicy.MAX_ROWS) { incomplete = true; break }
        if (rows.isNull(0) || rows.isNull(1) || rows.isNull(2)) { incomplete = true; continue }
        val begin = rows.getLong(0)
        val end = rows.getLong(1)
        val allDayFlag = rows.getInt(2)
        if (end < begin || allDayFlag !in 0..1) { incomplete = true; continue }
        val fullDay = allDayFlag == 1
        for ((date, window) in timed) {
            if (!(if (fullDay) allDay.getValue(date) else window).overlaps(begin, end)) continue
            val day = events.getValue(date)
            if (day.size >= NovaAndroidCalendarRangePolicy.MAX_PER_DAY) {
                truncated += date
                continue
            }
            val label = rows.getString(3)?.take(180)?.takeIf(String::isNotBlank) ?: "Untitled event"
            val time = when {
                fullDay -> "All day"
                begin < window.begin -> "Continues from earlier"
                else -> format.format(Instant.ofEpochMilli(begin).atZone(zone))
            }
            day += DeviceOccurrence(label, time)
        }
    }
    check(permitted())
    return DeviceCalendarRange(events.mapValues { (date, rows) -> DeviceDay(rows.toList(), date in truncated) }, incomplete)
}

internal fun androidCalendarRows(
    rows: Cursor, timed: NovaCalendarDayWindow, allDay: NovaCalendarDayWindow, zone: ZoneId, permitted: () -> Boolean,
): DeviceDay {
    val placeholder = LocalDate.of(2000, 1, 1)
    val range = androidCalendarRangeRows(rows, mapOf(placeholder to timed), mapOf(placeholder to allDay), zone, permitted)
    val day = range.days.getValue(placeholder)
    return day.copy(truncated = day.truncated || range.incomplete)
}

/** Device-local encrypted opt-in only; provider events are never stored or uploaded. */
internal object AndroidCalendarVisibility {
    private const val namespace = "nova_android_calendar_visibility_v1"
    private const val key = "show_visible_calendar"
    fun read(space: SpaceContext): Boolean {
        if (space.spaceId != "primary" || !space.current()) return false
        return runCatching { space.getSharedPreferences(namespace, 0).getBoolean(key, false) }.getOrDefault(false)
    }
    fun write(space: SpaceContext, show: Boolean): Boolean {
        if (space.spaceId != "primary" || !space.current()) return false
        return runCatching { space.getSharedPreferences(namespace, 0).edit().putBoolean(key, show).commit() }.getOrDefault(false)
    }
}

/** Internal provider seam for synthetic acceptance; production only uses actual Android permission and rows. */
internal interface NovaCalendarReadSource {
    fun androidGranted(space: SpaceContext): Boolean
    fun read(space: SpaceContext, dates: List<LocalDate>, zone: ZoneId, signal: CancellationSignal,
        authorized: () -> Boolean): DeviceCalendarRange
}
private object AndroidNovaCalendarReadSource : NovaCalendarReadSource {
    override fun androidGranted(space: SpaceContext) =
        space.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
    override fun read(space: SpaceContext, dates: List<LocalDate>, zone: ZoneId, signal: CancellationSignal,
        authorized: () -> Boolean) = readAndroidCalendarRange(space, dates, zone, signal, authorized)
}

/** The persisted Show preference is not a grant. A saved Always permission has a separate exact witness;
 * every actual access still has a volatile authenticated foreground review. */
@Composable
internal fun NovaAndroidCalendarRange(
    space: SpaceContext, dates: List<LocalDate>, zone: ZoneId,
    source: NovaCalendarReadSource = AndroidNovaCalendarReadSource,
): AndroidCalendarPresentation {
    // Synthetic-probe derivative only: injected fixture source has no real provider access.
    // The real production-source path remains hidden in Test Edition and its own provider guard stays intact.
    if ((BuildConfig.NOVAOS_TEST_EDITION && source === AndroidNovaCalendarReadSource) || space.spaceId != "primary")
        return AndroidCalendarPresentation(NovaAndroidCalendarRangePolicy.Availability.HIDDEN)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val resumed = lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val scope = rememberCoroutineScope()
    val gate = remember(space, lifecycle, source) { NovaCalendarLocalConsent() }
    val durableEnabled = source === AndroidNovaCalendarReadSource
    val routeLive = remember(gate) { AtomicBoolean(true) }
    val range = remember(dates, zone) { runCatching { NovaCalendarLocalConsent.Range(dates, zone) }.getOrNull() }
    val liveRange by rememberUpdatedState(range)
    fun foregroundOwner() = routeLive.get() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
        space.spaceId == "primary" && space.current() && intelligencePrivateAllowed(space.baseContext.applicationContext)
    fun androidGranted() = runCatching { source.androidGranted(space) }.getOrDefault(false)
    var token by remember(gate) { mutableStateOf<NovaCalendarLocalConsent.Token?>(null) }
    var requested by remember(gate) { mutableStateOf<Boolean?>(null) }
    var reviewOpen by remember(gate) { mutableStateOf(false) }
    var message by remember(gate) { mutableStateOf<String?>(null) }
    var saving by remember(gate) { mutableStateOf(false) }
    var pendingChoice by remember(gate) { mutableStateOf<Any?>(null) }
    var hideFailed by remember(gate) { mutableStateOf(false) }
    var refresh by remember(gate) { mutableStateOf(0) }
    var permission by remember(gate) { mutableStateOf(androidGranted()) }
    var savedStatus by remember(gate) { mutableStateOf<NovaCalendarDurableConsent.Status?>(null) }
    var savedBinding by remember(gate) { mutableStateOf<String?>(null) }
    var activeBinding by remember(gate) { mutableStateOf<String?>(null) }
    fun current(issued: NovaCalendarLocalConsent.Token?) =
        gate.current(issued, liveRange, SystemClock.elapsedRealtime(), foregroundOwner(), androidGranted())
    val permitted = permission && resumed && foregroundOwner() && androidGranted()
    val shouldRead = requested == true && permitted && !saving && !hideFailed && token != null && current(token)
    val signal = remember(gate, range, shouldRead, token, refresh) { CancellationSignal() }
    var report by remember(signal) { mutableStateOf<DeviceCalendarRange?>(null) }

    fun retire() {
        gate.revoke()
        pendingChoice = null
        token = null
        activeBinding = null
        signal.cancel()
        report = null
        reviewOpen = requested == true
    }

    fun recordChoice(choice: NovaCalendarLocalConsent.Choice, useSaved: Boolean = false) {
        if (saving || !foregroundOwner()) return
        val capturedRange = range
        val allow = choice != NovaCalendarLocalConsent.Choice.ASK && choice != NovaCalendarLocalConsent.Choice.DENY
        val persistent = choice == NovaCalendarLocalConsent.Choice.PERSISTENT
        if (allow && (capturedRange == null || !androidGranted())) return
        if (persistent && !durableEnabled) return
        // Retire visible rows before any write. The encrypted visibility preference alone never grants a read.
        retire()
        val attempt = Any()
        pendingChoice = attempt
        saving = true
        message = null
        val show = choice != NovaCalendarLocalConsent.Choice.DENY
        fun reviewCurrent() = pendingChoice === attempt && foregroundOwner() && (!allow || androidGranted())
        scope.launch {
            data class SaveResult(val visible: Boolean, val witnessOkay: Boolean,
                val status: NovaCalendarDurableConsent.Status?, val binding: String?)
            val result = withContext(Dispatchers.IO) {
                val binding = if (durableEnabled) AndroidCalendarDurableConsent.resolveScope(space) else null
                val store = if (durableEnabled) runCatching { AndroidCalendarDurableConsent(space) }.getOrNull() else null
                if (persistent) {
                    val visible = binding != null && reviewCurrent() && AndroidCalendarVisibility.write(space, true)
                    val witnessOkay = visible && store != null && reviewCurrent() &&
                        if (useSaved) store.status(binding) == NovaCalendarDurableConsent.Status.ALLOW
                        else store.decide(binding, true, true, ::reviewCurrent)
                    SaveResult(visible, witnessOkay, store?.status(binding), binding)
                } else {
                    val before = store?.status(binding)
                    val mustRevoke = durableEnabled && before != NovaCalendarDurableConsent.Status.NO_SAVED_GRANT &&
                        before != NovaCalendarDurableConsent.Status.DENY
                    // Changing to Ask/Deny/temporary access must not leave a verified saved grant active.
                    val witnessOkay = !mustRevoke || (store != null && store.decide(binding, false, true, ::reviewCurrent))
                    val visible = AndroidCalendarVisibility.write(space, show && witnessOkay)
                    SaveResult(visible, witnessOkay, store?.status(binding), binding)
                }
            }
            // EvidenceAccess publication is Android-Main-only. Compose test effects can
            // resume on another dispatcher, so revalidate authority on Main before the fence.
            withContext<Unit>(Dispatchers.Main.immediate) {
                val sameReview = pendingChoice === attempt && capturedRange == liveRange
                val fresh = foregroundOwner()
                val granted = androidGranted()
                val issued = if (result.visible && result.witnessOkay && allow && sameReview && fresh && granted)
                    gate.decide(choice, capturedRange, SystemClock.elapsedRealtime(), true, fresh, granted) else null
                var adopted = false
                space.publishIfCurrent {
                    if (routeLive.get()) {
                        val stillPending = pendingChoice === attempt
                        pendingChoice = null
                        saving = false
                        savedStatus = result.status
                        savedBinding = result.binding
                        if (result.visible) {
                            requested = show && result.witnessOkay
                            hideFailed = false
                            reviewOpen = requested == true
                            refresh++
                        } else {
                            requested = false
                            hideFailed = true
                        }
                        if (issued != null && stillPending) {
                            token = issued
                            activeBinding = result.binding.takeIf { persistent }
                            adopted = true
                        } else if (!result.witnessOkay) {
                            message = "Saved Calendar access could not be confirmed or revoked. No read is authorized. Revoke Android Calendar permission if needed."
                            reviewOpen = true
                        } else if (!result.visible) {
                            message = "Calendar visibility could not be saved. Access remains blocked; try again."
                        } else if (allow) message = "Calendar scope, permission or review changed. Review again."
                        else if (show) message = "Ask each time selected. No Calendar read is authorized."
                    }
                }
                if (!adopted) gate.revoke()
            }
        }
    }
    LaunchedEffect(gate) {
        val saved = withContext(Dispatchers.IO) {
            val visible = AndroidCalendarVisibility.read(space)
            val binding = if (durableEnabled) AndroidCalendarDurableConsent.resolveScope(space) else null
            val status = if (durableEnabled) runCatching { AndroidCalendarDurableConsent(space).status(binding) }.getOrDefault(NovaCalendarDurableConsent.Status.UNAVAILABLE) else null
            Triple(visible, binding, status)
        }
        withContext<Unit>(Dispatchers.Main.immediate) {
            space.publishIfCurrent {
                requested = saved.first
                reviewOpen = saved.first
                savedBinding = saved.second
                savedStatus = saved.third
            }
        }
    }
    val retireOnPause by rememberUpdatedState(newValue = {
        retire()
        permission = false
        message = null
    })
    val latestSignal by rememberUpdatedState(signal)
    DisposableEffect(signal) { onDispose { signal.cancel() } }
    DisposableEffect(gate) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP ||
                event == Lifecycle.Event.ON_DESTROY) retireOnPause()
            else if (event == Lifecycle.Event.ON_RESUME) permission = androidGranted()
        }
        lifecycle.addObserver(observer)
        val retirement = space.onRetire { routeLive.set(false); gate.revoke(); latestSignal.cancel() }
        onDispose {
            routeLive.set(false)
            gate.revoke()
            retirement.close()
            lifecycle.removeObserver(observer)
        }
    }
    LaunchedEffect(gate, token, range, resumed) {
        while (resumed && routeLive.get() && space.current()) {
            val granted = androidGranted()
            val live = foregroundOwner()
            if (token != null && (!granted || !live || !current(token))) {
                retire()
                message = "Calendar review ended. Choose a new local review to continue."
            }
            permission = granted
            delay(250)
        }
    }
    val grant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        retire()
        permission = androidGranted()
        reviewOpen = true
        message = if (granted && permission) "Android permission granted. Choose a NovaOS local review."
            else "Calendar access was declined. Local events remain available."
    }
    LaunchedEffect(gate, range, signal, shouldRead) {
        val issued = token ?: return@LaunchedEffect
        val selected = range ?: return@LaunchedEffect
        if (!shouldRead || signal.isCanceled) return@LaunchedEffect
        val binding = activeBinding
        val persistent = issued.choice() == NovaCalendarLocalConsent.Choice.PERSISTENT
        val claim = gate.begin(issued, selected, SystemClock.elapsedRealtime(), foregroundOwner(), androidGranted())
            ?: return@LaunchedEffect
        message = null
        fun reading() = !signal.isCanceled && gate.reading(claim, liveRange, SystemClock.elapsedRealtime(),
            foregroundOwner(), androidGranted())
        val loaded = withContext(Dispatchers.IO) {
            fun savedCurrent() = !persistent || (binding != null && AndroidCalendarDurableConsent.resolveScope(space) == binding &&
                AndroidCalendarDurableConsent(space).status(binding) == NovaCalendarDurableConsent.Status.ALLOW)
            runCatching {
                check(reading() && savedCurrent())
                val rows = source.read(space, selected.dates(), selected.zone(), signal, ::reading)
                check(reading() && savedCurrent())
                rows
            }
        }
        withContext<Unit>(Dispatchers.Main.immediate) {
            if (persistent && loaded.isFailure) {
                retire()
                savedStatus = NovaCalendarDurableConsent.Status.UNAVAILABLE
                message = "Saved Calendar access could not be confirmed. Review again."
                return@withContext
            }
            if (!reading() || !gate.finish(claim, liveRange, SystemClock.elapsedRealtime(), foregroundOwner(), androidGranted())) return@withContext
            space.publishIfCurrent {
                if (routeLive.get() && !signal.isCanceled && token === issued && liveRange == selected) {
                    report = loaded.getOrNull()
                    if (report == null) message = "Android Calendar could not be read. Begin a new review if needed."
                }
            }
        }
    }
    val canPresent = resumed && foregroundOwner()
    val visibleReport = report?.takeIf { canPresent && shouldRead && !signal.isCanceled && current(token) }
    if (canPresent) {
        Column {
            Text("Android Calendar")
            when {
                requested == null -> Text("Loading calendar preference…")
                saving -> Text("Saving calendar preference…")
                hideFailed -> TextButton(onClick = { recordChoice(NovaCalendarLocalConsent.Choice.DENY) }) { Text("Retry denying Android Calendar") }
                token != null && shouldRead -> {
                    val choice = token?.choice()
                    Text(when (choice) {
                        NovaCalendarLocalConsent.Choice.ONCE -> "Allow once: current dates only"
                        NovaCalendarLocalConsent.Choice.HOUR -> "Allow for 1 hour: this foreground Calendar view"
                        NovaCalendarLocalConsent.Choice.PERSISTENT -> "Saved Always on this device — local foreground review"
                        else -> "Always in this authenticated Calendar view"
                    })
                    TextButton(onClick = { retire() }) { Text("End Calendar review") }
                    if (choice == NovaCalendarLocalConsent.Choice.PERSISTENT)
                        TextButton(onClick = { recordChoice(NovaCalendarLocalConsent.Choice.ASK) }) { Text("Revoke saved Always access") }
                    TextButton(onClick = { recordChoice(NovaCalendarLocalConsent.Choice.DENY) }) { Text("Deny and hide Android Calendar") }
                    if (visibleReport == null && message == null) Text("Reading visible calendars…")
                    if (visibleReport?.incomplete == true) Text("Android Calendar range limit reached; results are incomplete.")
                    if (visibleReport?.days?.values?.any { it.truncated } == true)
                        Text("Some dates have more than 32 visible Android events; results are incomplete.")
                    if (choice != NovaCalendarLocalConsent.Choice.ONCE)
                        TextButton(onClick = { refresh++ }) { Text("Refresh Android Calendar") }
                }
                requested == false && !reviewOpen -> OutlinedButton(onClick = {
                    reviewOpen = true
                    message = null
                }) { Text("Show Android Calendar") }
                else -> {
                    Text("Review read-only events from this Android profile's visible calendars. Nothing is stored or shared; Android permission is separate.")
                    if (!permission) {
                        Text("Android Calendar permission is required before any local read.")
                        OutlinedButton(onClick = {
                            if (foregroundOwner()) grant.launch(Manifest.permission.READ_CALENDAR)
                        }) { Text("Allow Android Calendar access") }
                    }
                    if (permission && range != null) {
                        OutlinedButton(onClick = { recordChoice(NovaCalendarLocalConsent.Choice.ONCE) }) { Text("Allow once — current dates") }
                        OutlinedButton(onClick = { recordChoice(NovaCalendarLocalConsent.Choice.HOUR) }) { Text("Allow for 1 hour") }
                        OutlinedButton(onClick = { recordChoice(NovaCalendarLocalConsent.Choice.VIEW) }) { Text("Always in this Calendar view") }
                        if (durableEnabled && savedBinding != null) {
                            if (savedStatus == NovaCalendarDurableConsent.Status.ALLOW) {
                                OutlinedButton(onClick = { recordChoice(NovaCalendarLocalConsent.Choice.PERSISTENT, useSaved = true) }) { Text("Use saved Always access") }
                                TextButton(onClick = { recordChoice(NovaCalendarLocalConsent.Choice.ASK) }) { Text("Revoke saved Always access") }
                            } else OutlinedButton(onClick = { recordChoice(NovaCalendarLocalConsent.Choice.PERSISTENT) }) { Text("Save Always access on this device") }
                        }
                        if (durableEnabled && savedBinding == null) Text("Saved Always unavailable: Android provider identity could not be verified.")
                    }
                    TextButton(onClick = { recordChoice(NovaCalendarLocalConsent.Choice.ASK) }) { Text("Ask every time") }
                    TextButton(onClick = { recordChoice(NovaCalendarLocalConsent.Choice.DENY) }) { Text("Deny and hide Android Calendar") }
                    Text("Every live review ends on lock, pause, leaving this view, Android revoke or restart. A one-time read also ends when dates change or after 15 minutes. Saved Always is a separate local permission, usable only after opening this authenticated view with Android access. The saved proof must match the Android device key and provider identity; revoke here or in Android settings. It is never a background or assistant grant.")
                }
            }
            message?.let { Text(it) }
        }
    }
    val availability = when {
        requested == false && !saving && !hideFailed -> NovaAndroidCalendarRangePolicy.Availability.HIDDEN
        visibleReport == null -> NovaAndroidCalendarRangePolicy.Availability.PENDING
        visibleReport.incomplete || visibleReport.days.values.any { it.truncated } ->
            NovaAndroidCalendarRangePolicy.Availability.INCOMPLETE
        else -> NovaAndroidCalendarRangePolicy.Availability.READY
    }
    return AndroidCalendarPresentation(availability, visibleReport)
}
