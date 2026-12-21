package uk.co.traynor.privategallery.home2

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.database.Cursor
import android.os.CancellationSignal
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
    signal: CancellationSignal): DeviceCalendarRange {
    check(space.calendarPermitted())
    require(NovaAndroidCalendarRangePolicy.validDates(dates))
    val timed = dates.associateWith { calendarDayWindow(it, zone) }
    // Android all-day boundaries are UTC midnight, including west/east of UTC.
    val allDay = dates.associateWith { calendarDayWindow(it, ZoneOffset.UTC) }
    val uri = Instances.CONTENT_URI.buildUpon().also {
        ContentUris.appendId(it, minOf(timed.getValue(dates.first()).begin, allDay.getValue(dates.first()).begin))
        ContentUris.appendId(it, maxOf(timed.getValue(dates.last()).end, allDay.getValue(dates.last()).end))
    }.build()
    val projection = arrayOf(Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.TITLE)
    val result = checkNotNull(space.contentResolver.query(uri, projection, "${Instances.VISIBLE} = ?", arrayOf("1"),
        "${Instances.BEGIN} ASC", signal)).use { rows ->
        androidCalendarRangeRows(rows, timed, allDay, zone) {
            signal.throwIfCanceled()
            space.calendarPermitted()
        }
    }
    signal.throwIfCanceled()
    check(space.calendarPermitted())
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

/** Only the preference persists. Rows are retained for one live range/read lease and never written. */
@Composable
internal fun NovaAndroidCalendarRange(space: SpaceContext, dates: List<LocalDate>, zone: ZoneId): AndroidCalendarPresentation {
    if (BuildConfig.NOVAOS_TEST_EDITION || space.spaceId != "primary")
        return AndroidCalendarPresentation(NovaAndroidCalendarRangePolicy.Availability.HIDDEN)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val resumed = lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val scope = rememberCoroutineScope()
    var requested by remember(space) { mutableStateOf<Boolean?>(null) }
    var message by remember(space, dates, zone) { mutableStateOf<String?>(null) }
    var saving by remember(space) { mutableStateOf(false) }
    var hideFailed by remember(space) { mutableStateOf(false) }
    var refresh by remember(space) { mutableStateOf(0) }
    var allowed by remember(space) { mutableStateOf(space.calendarPermitted()) }
    val permitted = allowed && resumed && space.calendarPermitted()
    val shouldRead = requested == true && permitted && !saving && !hideFailed
    val signal = remember(space, dates, zone, shouldRead, refresh) { CancellationSignal() }
    var report by remember(signal) { mutableStateOf<DeviceCalendarRange?>(null) }
    fun setVisible(show: Boolean) {
        if (saving || !space.current() || space.spaceId != "primary") return
        if (show && !space.calendarPermitted()) return
        // Immediately retire rows before writing the preference; failure cannot expose old rows.
        signal.cancel()
        saving = true
        report = null
        message = null
        scope.launch {
            val persisted = withContext(Dispatchers.IO) { AndroidCalendarVisibility.write(space, show) }
            if (space.current()) {
                if (persisted) {
                    requested = show
                    hideFailed = false
                    refresh++
                } else {
                    if (show) requested = false else hideFailed = true
                    message = "Calendar visibility could not be saved. Try again."
                }
                saving = false
            }
        }
    }
    LaunchedEffect(space) {
        requested = withContext(Dispatchers.IO) { AndroidCalendarVisibility.read(space) }
    }
    val pauseRead by rememberUpdatedState(newValue = {
        signal.cancel()
        report = null
        allowed = false
    })
    DisposableEffect(signal) { onDispose { signal.cancel() } }
    DisposableEffect(lifecycle, space) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) pauseRead()
            else if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(space, resumed) {
        while (resumed && space.current()) {
            allowed = space.calendarPermitted()
            delay(500)
        }
        allowed = false
    }
    val grant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) message = "Calendar access was declined. Local events are still available."
        else setVisible(true)
    }
    LaunchedEffect(space, dates, zone, signal, shouldRead) {
        if (!shouldRead || signal.isCanceled) return@LaunchedEffect
        message = null
        val loaded = withContext(Dispatchers.IO) { runCatching { readAndroidCalendarRange(space, dates, zone, signal) } }
        if (signal.isCanceled || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
            !space.current() || !space.calendarPermitted()) return@LaunchedEffect
        report = loaded.getOrNull()
        if (report == null) message = "Android Calendar could not be read."
    }
    val canPresent = space.spaceId == "primary" && resumed && space.current() &&
        intelligencePrivateAllowed(space.baseContext.applicationContext)
    val visibleReport = report?.takeIf { canPresent && shouldRead && !signal.isCanceled && space.calendarPermitted() }
    if (canPresent) {
        Column {
            Text("Android Calendar")
            when {
                requested == null -> Text("Loading calendar preference…")
                saving -> Text("Saving calendar preference…")
                hideFailed -> TextButton(onClick = { setVisible(false) }) { Text("Retry hiding Android Calendar") }
                requested != true -> OutlinedButton(onClick = {
                    message = null
                    if (space.calendarPermitted()) setVisible(true)
                    else grant.launch(Manifest.permission.READ_CALENDAR)
                }) { Text("Show Android Calendar") }
                else -> {
                    TextButton(onClick = { setVisible(false) }) { Text("Hide Android Calendar") }
                    if (!permitted) {
                        Text("Calendar permission is required to show Android events.")
                        TextButton(onClick = { grant.launch(Manifest.permission.READ_CALENDAR) }) { Text("Allow Calendar access") }
                    } else {
                        if (visibleReport == null && message == null) Text("Reading visible calendars…")
                        if (visibleReport?.incomplete == true) Text("Android Calendar range limit reached; results are incomplete.")
                        if (visibleReport?.days?.values?.any { it.truncated } == true)
                            Text("Some dates have more than 32 visible Android events; results are incomplete.")
                        if (visibleReport == null && message != null) TextButton(onClick = { message = null; refresh++ }) { Text("Try again") }
                        if (visibleReport != null) TextButton(onClick = { refresh++ }) { Text("Refresh Android Calendar") }
                    }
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
