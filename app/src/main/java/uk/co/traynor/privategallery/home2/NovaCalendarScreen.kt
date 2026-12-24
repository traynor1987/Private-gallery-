package uk.co.traynor.privategallery.home2

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.home2.NovaCoreApp
import uk.co.traynor.privategallery.core.home2.SpaceContext

internal enum class CalendarView(val label: String) {
    MONTH("Month"), WEEK("Week"), DAY("Day"), AGENDA("Agenda");

    fun shift(date: LocalDate, direction: Long) = when (this) {
        MONTH -> date.plusMonths(direction)
        WEEK -> date.plusWeeks(direction)
        DAY -> date.plusDays(direction)
        AGENDA -> date.plusDays(30 * direction)
    }
}

internal class NovaCalendarNavigation {
    var focus by mutableStateOf(LocalDate.now())
    var mode by mutableStateOf(CalendarView.MONTH)
    var query by mutableStateOf("")
    val agendaScroll = ScrollState(0)
}

private data class CalendarEdit(
    val event: NovaCalendarEvent,
    val date: String = event.firstDate.toString(),
    val time: String = event.time?.toString().orEmpty(),
    val zone: String = event.zone.id,
    val minutes: String = event.minutes.toString(),
    val allDay: Boolean = event.time == null,
    val reminder: String = event.reminderMinutes?.toString().orEmpty(),
) {
    fun build(): NovaCalendarEvent? = runCatching {
        check(event.title.isNotBlank())
        val day = LocalDate.parse(date)
        check(day.year in 1..9999)
        val start = if (allDay) null else LocalTime.parse(time)
        val eventZone = if (allDay) event.zone else ZoneId.of(zone.trim())
        check(start == null || eventZone.rules.getValidOffsets(day.atTime(start)).isNotEmpty())
        event.copy(title = event.title.trim(), firstDate = day, time = start, zone = eventZone,
            minutes = if (allDay) event.minutes else minutes.toInt(),
            reminderMinutes = reminder.trim().takeIf(String::isNotEmpty)?.toInt())
    }.getOrNull()
}

private enum class CalendarConfirmation { DELETE, DISCARD }

@Composable
internal fun NovaCalendarScreen(
    space: SpaceContext,
    onBack: () -> Unit,
    openEventId: String? = null,
    openDay: LocalDate? = null,
    onOpenLink: ((NovaCoreLink) -> Unit)? = null,
    sendToAndroidCalendar: ((NovaOccurrence) -> Boolean)? = null,
    navigation: NovaCalendarNavigation = remember(space) { NovaCalendarNavigation() },
) {
    val scope = rememberCoroutineScope()
    val hidden = space.spaceId == "hidden"
    val displayZone = ZoneId.systemDefault()
    var store by remember(space) { mutableStateOf<NovaCalendarLibrary?>(null) }
    var snapshot by remember(space) { mutableStateOf<NovaCalendarLibrary.Snapshot?>(null) }
    var tasks by remember(space) { mutableStateOf<List<NovaTask>>(emptyList()) }
    var taskDatesReady by remember(space) { mutableStateOf(false) }
    var editor by remember(space) { mutableStateOf<CalendarEdit?>(null) }
    var editorBaseline by remember(space) { mutableStateOf<CalendarEdit?>(null) }
    var focus by navigation::focus
    var mode by navigation::mode
    var query by navigation::query
    var status by remember(space) { mutableStateOf<String?>(null) }
    var busy by remember(space) { mutableStateOf(true) }
    var reload by remember(space) { mutableIntStateOf(0) }
    var pickNote by remember(space) { mutableStateOf(false) }
    var handoffOccurrence by remember(space) { mutableStateOf<NovaOccurrence?>(null) }
    var skipOccurrence by remember(space) { mutableStateOf<NovaOccurrence?>(null) }
    var confirmation by remember(space) { mutableStateOf<CalendarConfirmation?>(null) }

    fun showEditor(value: CalendarEdit) {
        editorBaseline = value
        editor = value
    }

    fun clearEditor() {
        editor = null
        editorBaseline = null
    }

    LaunchedEffect(space, reload, openEventId, openDay) {
        busy = true
        val (calendar, dueTasks) = withContext(Dispatchers.IO) {
            runCatching { NovaCalendarLibrary(space).let { it to it.read() } } to
                runCatching { NovaTaskLibrary(space).read().tasks }
        }
        val reminderError = withContext(Dispatchers.IO) {
            calendar.getOrNull()?.second?.let { !hidden && runCatching { NovaReminders.syncCalendar(space, it.events) }.isFailure } ?: false
        }
        if (!space.current()) return@LaunchedEffect
        calendar.onSuccess { (library, saved) ->
            store = library
            snapshot = saved
            tasks = dueTasks.getOrDefault(emptyList())
            taskDatesReady = dueTasks.isSuccess
            val requested = openEventId?.let { id -> saved.events.find { it.id == id } }
            if (requested != null) showEditor(CalendarEdit(requested))
            if (openDay != null) {
                focus = openDay
                mode = CalendarView.DAY
            }
            status = when {
                openEventId != null && requested == null -> "The linked event is unavailable."
                dueTasks.isFailure -> "Task due dates are unavailable."
                reminderError -> "Android reminders could not be updated."
                else -> null
            }
        }.onFailure { status = "Encrypted events could not be opened." }
        busy = false
    }

    fun write(events: List<NovaCalendarEvent>, successMessage: String) {
        val library = store ?: return
        val previous = snapshot ?: return
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching {
                library.save(previous, events)?.let { saved ->
                    saved to (hidden || runCatching { NovaReminders.syncCalendar(space, saved.events) }.isSuccess)
                }
            } }
            if (!space.current()) return@launch
            result.onSuccess { saved ->
                if (saved == null) status = "Events changed elsewhere. Close the editor and reload."
                else {
                    snapshot = saved.first
                    clearEditor()
                    status = if (saved.second) successMessage else "$successMessage. Android reminders could not be updated."
                }
            }.onFailure { status = "The encrypted calendar may be full or unavailable." }
            busy = false
        }
    }

    fun closeEditor() {
        val current = editor ?: return
        if (current != editorBaseline) {
            confirmation = CalendarConfirmation.DISCARD
        } else clearEditor()
    }

    BackHandler(enabled = busy || editor != null) { if (!busy) closeEditor() }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp).testTag("nova-calendar"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CoreWorkspaceHeader("Nova Calendar", enabled = !busy, onBack = { if (editor != null) closeEditor() else onBack() })
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (!busy && snapshot == null) TextButton(onClick = { reload++ }) { Text("Try again") }
        val current = editor
        val events = snapshot?.events.orEmpty()
        if (current == null) {
            NovaCoreAppActions {
                Button(enabled = !busy && snapshot != null, onClick = {
                    status = null
                    showEditor(CalendarEdit(NovaCalendarEvent(UUID.randomUUID().toString(), "", "", focus,
                        null, displayZone, 30, NovaEventRepeat.NONE)))
                }) { Text("New event") }
                if (!hidden) OutlinedButton(enabled = !busy && snapshot != null, onClick = {
                    status = null
                    showEditor(CalendarEdit(NovaCalendarEvent(UUID.randomUUID().toString(), "Work shift", "", focus,
                        null, displayZone, 30, NovaEventRepeat.NONE), minutes = "", allDay = false))
                }) { Text("Schedule shift") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CalendarView.entries.forEach { view ->
                    FilterChip(mode == view, { mode = view }, { Text(view.label) })
                }
            }
            if (snapshot != null) Column(
                Modifier.weight(1f).verticalScroll(navigation.agendaScroll),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WorkspaceSearch(query, { query = it }, "Search visible events", Modifier.fillMaxWidth(),
                enabled = !busy && snapshot != null)
                val agenda = remember(events, tasks, query) { novaCalendarVisibleAgenda(events, tasks, query) }
                val month = YearMonth.from(focus)
                val weekStart = focus.with(TemporalAdjusters.previousOrSame(WeekFields.of(Locale.getDefault()).firstDayOfWeek))
                val dates = when (mode) {
                    CalendarView.MONTH, CalendarView.DAY -> listOf(focus)
                    CalendarView.WEEK -> List(7) { weekStart.plusDays(it.toLong()) }
                    CalendarView.AGENDA -> List(30) { focus.plusDays(it.toLong()) }
                }
                val providerDates = if (mode == CalendarView.MONTH) (1..month.lengthOfMonth()).map(month::atDay) else dates
                val android = if (!hidden && sendToAndroidCalendar != null)
                    NovaAndroidCalendarRange(space, providerDates, displayZone)
                else AndroidCalendarPresentation(NovaAndroidCalendarRangePolicy.Availability.HIDDEN)
                val monthMarkers = remember(agenda, month, mode, displayZone, android.report, query) {
                    if (mode == CalendarView.MONTH)
                        mergeAndroidCalendarMarkers(agenda.monthMarkers(month, displayZone), android.report, query)
                    else emptyMap()
                }
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        CalendarDates(focus, mode, monthMarkers, android.report != null, onDate = { focus = it })
                    }
                }
                var anyVisible = false
                for (date in dates) {
                    val matches = agenda.eventsOn(date, displayZone)
                    val due = agenda.tasksByDate[date].orEmpty()
                    val device = android.report?.day(date, query)
                    val deviceVisible = device?.events?.isNotEmpty() == true
                    if (matches.isEmpty() && due.isEmpty() && !deviceVisible && device?.truncated != true) continue
                    if (matches.isNotEmpty() || due.isNotEmpty() || deviceVisible) anyVisible = true
                    Text(date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                        style = MaterialTheme.typography.titleSmall)
                    due.forEach { task ->
                        if (onOpenLink == null) Text("Task due · " + task.title)
                        else TextButton(enabled = !busy, onClick = {
                            onOpenLink(NovaCoreLink.Record(NovaCoreApp.TASKS, task.id))
                        }) { Text("Task due · " + task.title) }
                    }
                    if (device != null) NovaAndroidCalendarAgendaRows(device)
                    matches.forEach { occurrence ->
                        val event = occurrence.event
                        CoreWorkspaceCard(onClick = { status = null; showEditor(CalendarEdit(event)) },
                            enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp)) {
                                Text(event.title, style = MaterialTheme.typography.titleMedium)
                                val whenText = occurrence.start?.let {
                                    it.atZone(displayZone).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
                                } ?: "All day"
                                Text(whenText, style = MaterialTheme.typography.labelMedium)
                                if (onOpenLink != null) event.noteId?.let { id ->
                                    TextButton(enabled = !busy, onClick = {
                                        onOpenLink(NovaCoreLink.Record(NovaCoreApp.NOTES, id))
                                    }) { Text("Open linked note") }
                                }
                                if (sendToAndroidCalendar != null) {
                                    TextButton(enabled = !busy, onClick = { handoffOccurrence = occurrence }) {
                                        Text("Copy to Android calendar")
                                    }
                                }
                                if (event.repeat != NovaEventRepeat.NONE) {
                                    TextButton(enabled = !busy, onClick = {
                                        status = null
                                        showEditor(CalendarEdit(occurrence.detached()))
                                    }) { Text("Edit this occurrence") }
                                    TextButton(enabled = !busy, onClick = { skipOccurrence = occurrence }) {
                                        Text("Skip this occurrence")
                                    }
                                }
                            }
                        }
                    }
                }
                NovaCalendarEmptyNotice(anyVisible, !busy && snapshot != null && taskDatesReady, android.availability)
            }
        } else {
            val candidate = current.build()
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CalendarEditFields(current, !busy, onEdit = { editor = it })
                OutlinedTextField(current.reminder, { editor = current.copy(reminder = it.take(4)) },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Remind minutes before (optional)") },
                    supportingText = { if (current.allDay) Text("All-day reminders are based on 09:00 local time.") },
                    isError = current.reminder.isNotBlank() && current.reminder.trim().toIntOrNull() !in 0..1440,
                    singleLine = true, enabled = !busy)
                if (current.reminder.isNotBlank()) {
                    if (hidden) Text("Due reminders appear in Hidden Space.")
                    else NovaReminderPermission(space, !busy)
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(enabled = !busy, onClick = { pickNote = true }) {
                        Text(if (current.event.noteId == null) "Link a note" else "Change linked note")
                    }
                    if (current.event.noteId != null) TextButton(enabled = !busy, onClick = {
                        editor = current.copy(event = current.event.copy(noteId = null))
                    }) { Text("Unlink note") }
                }
                if (current.event.skippedDates.isNotEmpty()) {
                    Text("Skipped or edited dates")
                    current.event.skippedDates.sorted().forEach { date ->
                        val replacement = events.any { it.originalOccurrence == NovaOriginalOccurrence(current.event.id, date) }
                        TextButton(enabled = !busy, onClick = {
                            editor = current.copy(event = current.event.copy(skippedDates = current.event.skippedDates - date))
                        }) { Text(if (replacement) "Replace edited event with original on $date" else "Restore $date") }
                    }
                }
                if (candidate == null && current.event.title.isNotBlank()) {
                    Text("Check the date, time zone, duration and reminder. Reminders use a lead time of 0–1440 minutes.")
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(enabled = !busy && candidate != null, onClick = {
                        val event = candidate ?: return@Button
                        val updated = runCatching { saveNovaCalendarEvent(events, event) }.getOrNull()
                        if (updated == null) status = "The original series is unavailable. Reload the calendar."
                        else write(updated, "Event saved")
                    }) { Text("Save event") }
                    TextButton(enabled = !busy, onClick = { closeEditor() }) { Text("Back to calendar") }
                    if (events.any { it.id == current.event.id }) {
                        TextButton(enabled = !busy, onClick = { confirmation = CalendarConfirmation.DELETE }) { Text("Delete") }
                    }
                }
            }
        }
    }
    if (pickNote) NovaNotePicker(space, onChoose = { id ->
        editor = editor?.let { it.copy(event = it.event.copy(noteId = id)) }
        pickNote = false
    }, onDismiss = { pickNote = false })
    handoffOccurrence?.let { occurrence ->
        AlertDialog(
            onDismissRequest = { handoffOccurrence = null },
            title = { Text("Open your Android calendar?") },
            text = {
                Text("Your chosen calendar app will receive this occurrence’s title, description and time. " +
                    "Review it there and save it only if you want a separate copy.")
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    handoffOccurrence = null
                    if (sendToAndroidCalendar?.invoke(occurrence) != true) {
                        status = "No Android calendar opened. Check for a calendar app or try outside Sanctuary."
                    }
                }) { Text("Open calendar editor") }
            },
            dismissButton = { TextButton(onClick = { handoffOccurrence = null }) { Text("Cancel") } },
        )
    }
    skipOccurrence?.let { occurrence ->
        AlertDialog(
            onDismissRequest = { skipOccurrence = null },
            title = { Text("Skip this occurrence?") },
            text = { Text("The rest of the series will stay on your calendar.") },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    skipOccurrence = null
                    val events = snapshot?.events.orEmpty().map { event ->
                        if (event.id == occurrence.event.id) {
                            event.copy(skippedDates = event.skippedDates + occurrence.sourceDate)
                        } else event
                    }
                    write(events, "Occurrence skipped")
                }) { Text("Skip") }
            },
            dismissButton = { TextButton(onClick = { skipOccurrence = null }) { Text("Cancel") } },
        )
    }
    confirmation?.let { action ->
        val deleting = action == CalendarConfirmation.DELETE
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(if (deleting) "Delete this event and its recurrences?" else "Discard unsaved changes?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmation = null
                    if (deleting) {
                        editor?.event?.id?.let { id ->
                            write(snapshot?.events.orEmpty().filterNot {
                                it.id == id || it.originalOccurrence?.seriesId == id
                            }, "Event deleted")
                        }
                    }
                    else clearEditor()
                }) { Text(if (deleting) "Delete" else "Discard") }
            },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancel") } },
        )
    }
}

@Composable
internal fun NovaAndroidCalendarAgendaRows(day: DeviceDay) {
    day.events.forEach { event ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            Text(event.title, style = MaterialTheme.typography.titleMedium)
            Text("Android Calendar · ${event.time} · Read-only", style = MaterialTheme.typography.labelMedium)
        }
    }
    if (day.truncated) Text("More Android events exist for this date; results are incomplete.")
}

@Composable
internal fun NovaCalendarEmptyNotice(anyVisible: Boolean, localReady: Boolean,
    provider: NovaAndroidCalendarRangePolicy.Availability) {
    when (NovaAndroidCalendarRangePolicy.emptyState(anyVisible, localReady, provider)) {
        NovaAndroidCalendarRangePolicy.EmptyState.PRIVATE_ONLY -> Text("No private NovaOS events or task due dates in this view.")
        NovaAndroidCalendarRangePolicy.EmptyState.COMBINED -> Text("No matching NovaOS or Android events or task due dates in this view.")
        NovaAndroidCalendarRangePolicy.EmptyState.NONE -> Unit
    }
}

@Composable
private fun CalendarDates(
    date: LocalDate,
    mode: CalendarView,
    markers: Map<LocalDate, NovaCalendarDayMarker>,
    showAndroidMarkers: Boolean,
    onDate: (LocalDate) -> Unit,
) {
    val locale = Locale.getDefault()
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = { onDate(mode.shift(date, -1)) }) { Text("Previous") }
        TextButton(onClick = { onDate(LocalDate.now()) }) { Text("Today") }
        TextButton(onClick = { onDate(mode.shift(date, 1)) }) { Text("Next") }
    }
    if (mode == CalendarView.MONTH) {
        val startOfMonth = date.withDayOfMonth(1)
        val firstWeekday = WeekFields.of(locale).firstDayOfWeek
        val gridStart = startOfMonth.with(TemporalAdjusters.previousOrSame(firstWeekday))
        Text(date.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale)), style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth()) {
            repeat(7) { day ->
                Box(Modifier.weight(1f), contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Text(firstWeekday.plus(day.toLong()).getDisplayName(TextStyle.SHORT, locale),
                        maxLines = 1, overflow = TextOverflow.Clip)
                }
            }
        }
        val offset = java.time.temporal.ChronoUnit.DAYS.between(gridStart, startOfMonth).toInt()
        repeat((offset + date.lengthOfMonth() + 6) / 7) { week ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { day ->
                    val cell = gridStart.plusDays((7 * week + day).toLong())
                    val cellLabel = cell.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
                    if (cell.month == date.month) {
                        val marker = markers[cell]
                        val dayModifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics {
                            contentDescription = cellLabel
                            marker?.let { stateDescription = it.accessibilityLabel() }
                        }
                        if (cell == date) {
                            Button(onClick = { onDate(cell) }, modifier = dayModifier, contentPadding = PaddingValues(0.dp)) {
                                CalendarMarkedDay(cell.dayOfMonth, marker, selected = true)
                            }
                        } else {
                            TextButton(onClick = { onDate(cell) }, modifier = dayModifier, contentPadding = PaddingValues(0.dp)) {
                                CalendarMarkedDay(cell.dayOfMonth, marker, selected = false)
                            }
                        }
                    } else Spacer(Modifier.weight(1f))
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            CalendarMarkerKey(event = true, label = "Nova event")
            CalendarMarkerKey(event = false, label = "Task due")
            if (showAndroidMarkers) Row(horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                CalendarAndroidMarker(selected = false)
                Text("Android event", style = MaterialTheme.typography.labelSmall)
            }
        }
    } else {
        Text(date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun CalendarMarkedDay(day: Int, marker: NovaCalendarDayMarker?, selected: Boolean) {
    Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
        Text(day.toString())
        Row(Modifier.height(7.dp), horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            if ((marker?.eventCount ?: 0) > 0) CalendarMarker(event = true, selected = selected)
            if ((marker?.taskCount ?: 0) > 0) CalendarMarker(event = false, selected = selected)
            if ((marker?.androidEventCount ?: 0) > 0) CalendarAndroidMarker(selected)
        }
    }
}

@Composable
private fun CalendarMarker(event: Boolean, selected: Boolean) {
    val color = if (selected) MaterialTheme.colorScheme.onPrimary
        else if (event) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
    Box(Modifier.size(5.dp).background(color, if (event) CircleShape else RoundedCornerShape(1.dp)))
}

@Composable
private fun CalendarAndroidMarker(selected: Boolean) {
    val color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.secondary
    Box(Modifier.size(6.dp).border(1.dp, color, CircleShape))
}

@Composable
private fun CalendarMarkerKey(event: Boolean, label: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        CalendarMarker(event, selected = false)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun CalendarEditFields(value: CalendarEdit, enabled: Boolean, onEdit: (CalendarEdit) -> Unit) {
    OutlinedTextField(value.event.title, { onEdit(value.copy(event = value.event.copy(title = it.take(200)))) },
        modifier = Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true, enabled = enabled)
    OutlinedTextField(value.event.description, { onEdit(value.copy(event = value.event.copy(description = it.take(4096)))) },
        modifier = Modifier.fillMaxWidth(), label = { Text("Description") }, enabled = enabled)
    CoreWorkspaceDateField(value.date, "Date", enabled, onChange = { onEdit(value.copy(date = it)) })
    FilterChip(value.allDay, { onEdit(value.copy(allDay = !value.allDay)) }, { Text("All day") }, enabled = enabled)
    if (!value.allDay) {
        CoreWorkspaceTimeField(value.time, "Start time (HH:MM)", enabled,
            onChange = { onEdit(value.copy(time = it)) })
        OutlinedTextField(value.zone, { onEdit(value.copy(zone = it.take(100))) },
            modifier = Modifier.fillMaxWidth(), label = { Text("Time zone (e.g. Europe/London)") },
            singleLine = true, enabled = enabled)
        OutlinedTextField(value.minutes, { onEdit(value.copy(minutes = it.take(4))) },
            modifier = Modifier.fillMaxWidth(), label = { Text("Duration in minutes") }, singleLine = true, enabled = enabled)
    }
    if (value.event.originalOccurrence != null) {
        Text("Editing one occurrence")
    } else {
        Text("Repeat")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NovaEventRepeat.entries.forEach { repeat ->
                FilterChip(value.event.repeat == repeat, { onEdit(value.copy(event = value.event.copy(repeat = repeat))) },
                    { Text(repeat.label) }, enabled = enabled)
            }
        }
    }
}
