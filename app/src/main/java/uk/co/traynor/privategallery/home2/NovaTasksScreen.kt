package uk.co.traynor.privategallery.home2

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import uk.co.traynor.privategallery.core.companion.CompanionReminderPolicy
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.home2.NovaCoreApp
import uk.co.traynor.privategallery.core.home2.SpaceContext

private data class TaskEditor(
    val task: NovaTask, val dueText: String, val newSubtask: String = "",
    val reminderText: String = task.remindAt?.toString().orEmpty(),
    val reminderOnly: Boolean = false,
)
internal data class TaskDeliverySnapshot(
    val snapshot: NovaTaskLibrary.Snapshot,
    val states: Map<String, CompanionReminderPolicy.DeliveryState>,
) {
    fun statesFor(current: NovaTaskLibrary.Snapshot?): Map<String, CompanionReminderPolicy.DeliveryState> =
        if (snapshot == current) states else emptyMap()
}
private data class ProjectEditor(val original: String, val name: String)
private enum class TaskConfirmation { DELETE, DISCARD }

internal class NovaTaskNavigation {
    var projectFilter by mutableStateOf<String?>(null)
    var view by mutableStateOf(NovaTaskView.ALL)
    var query by mutableStateOf("")
    val listScroll = LazyListState()
    // This state is owned by the existing authenticated workspace navigation lease only.
    var companionReminderOpened = false
}

@Composable
internal fun NovaTasksScreen(
    space: SpaceContext,
    onBack: () -> Unit,
    openTaskId: String? = null,
    onOpenLink: ((NovaCoreLink) -> Unit)? = null,
    navigation: NovaTaskNavigation = remember(space) { NovaTaskNavigation() },
    initialReminderDraft: Boolean = false,
    takeApprovedReminderTitle: (() -> String?)? = null,
    transferredReminderAuthority: (() -> Boolean)? = null,
) {
    val scope = rememberCoroutineScope()
    val hidden = space.spaceId == "hidden"
    var store by remember(space) { mutableStateOf<NovaTaskLibrary?>(null) }
    var snapshot by remember(space) { mutableStateOf<NovaTaskLibrary.Snapshot?>(null) }
    var editor by remember(space) { mutableStateOf<TaskEditor?>(null) }
    var pickNote by remember(space) { mutableStateOf(false) }
    var projectFilter by navigation::projectFilter
    var projectEditor by remember(space) { mutableStateOf<ProjectEditor?>(null) }
    var removeProject by remember(space) { mutableStateOf<String?>(null) }
    var view by navigation::view
    var query by navigation::query
    var status by remember(space) { mutableStateOf<String?>(null) }
    var loading by remember(space) { mutableStateOf(true) }
    var reviewAssistantRead by remember(space) { mutableStateOf(false) }
    var reload by remember(space) { mutableIntStateOf(0) }
    var confirmation by remember(space) { mutableStateOf<TaskConfirmation?>(null) }
    var deliveryPublication by remember(space) { mutableStateOf<TaskDeliverySnapshot?>(null) }
    val deliveryStates = deliveryPublication?.statesFor(snapshot).orEmpty()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Delivery changes independently of task text (alarm dispatch and snooze); never infer it from wall time.
    LaunchedEffect(space, snapshot, lifecycle, loading) {
        val saved = snapshot ?: return@LaunchedEffect
        if (loading || hidden || saved.tasks.none { it.persistentReminder && !it.completed }) return@LaunchedEffect
        while (space.current()) {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                val result = withContext(Dispatchers.IO) {
                    runCatching { NovaReminders.taskDeliveryStates(space, saved.tasks) }
                }
                if (!space.current() || snapshot != saved) return@LaunchedEffect
                deliveryPublication = TaskDeliverySnapshot(saved, result.getOrDefault(emptyMap()))
            } else deliveryPublication = null
            delay(3_000)
        }
    }
    LaunchedEffect(space, reload, openTaskId, initialReminderDraft) {
        loading = true
        val result = withContext(Dispatchers.IO) {
            runCatching { NovaTaskLibrary(space).let { it to it.read() } }
        }
        // Read the real delivery index immediately after synchronising the authenticated snapshot.
        // Publishing both together avoids waiting for a separate polling effect on first open.
        val (reminderError, firstDelivery) = withContext(Dispatchers.IO) {
            val saved = result.getOrNull()?.second
            if (hidden || saved == null || !space.current()) false to null
            else {
                val sync = runCatching { NovaReminders.syncTasks(space, saved.tasks) }
                val states = runCatching { NovaReminders.taskDeliveryStates(space, saved.tasks) }
                (sync.isFailure || states.isFailure) to TaskDeliverySnapshot(saved, states.getOrDefault(emptyMap()))
            }
        }
        if (!space.current()) return@LaunchedEffect
        result.onSuccess { (opened, saved) ->
            store = opened
            snapshot = saved
            deliveryPublication = firstDelivery.takeIf { lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
            val requested = openTaskId?.let { id -> saved.tasks.find { it.id == id } }
            if (requested != null) editor = TaskEditor(requested, requested.due?.toString().orEmpty())
            if (CompanionReminderPolicy.mayOpenDraft(space.spaceId == "primary", space.current(), true,
                    initialReminderDraft, navigation.companionReminderOpened, openTaskId != null || editor != null)) {
                navigation.companionReminderOpened = true
                val approvedTitle = takeApprovedReminderTitle?.takeIf { transferredReminderAuthority?.invoke() == true }?.invoke()
                editor = TaskEditor(NovaTask(UUID.randomUUID().toString(), approvedTitle.orEmpty(),
                    persistentReminder = true), LocalDate.now().toString(), reminderOnly = true)
            }
            status = when {
                openTaskId != null && requested == null -> "The linked task is unavailable."
                reminderError -> "Android reminders could not be updated."
                else -> null
            }
        }.onFailure { status = "Encrypted tasks could not be opened." }
        loading = false
    }

    fun persist(tasks: List<NovaTask>, confirmationMessage: String) {
        val library = store ?: return
        val previous = snapshot ?: return
        loading = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching {
                check(transferredReminderAuthority?.invoke() != false)
                library.save(previous, tasks)?.let { saved ->
                    saved to (hidden || runCatching { NovaReminders.syncTasks(space, saved.tasks) }.isSuccess)
                }
            } }
            if (!space.current()) return@launch
            result.onSuccess { saved ->
                if (saved == null) {
                    status = "Tasks changed elsewhere. Return to the list and reload."
                } else {
                    snapshot = saved.first
                    editor = null
                    status = if (saved.second) confirmationMessage else "$confirmationMessage. Android reminders could not be updated."
                }
            }.onFailure { status = "Tasks could not be saved. Encrypted storage may be full or unavailable." }
            loading = false
        }
    }

    fun closeEditor() {
        val current = editor ?: return
        val saved = snapshot?.tasks?.find { it.id == current.task.id } ?: NovaTask(current.task.id, "")
        if (current.task != saved || current.dueText != saved.due?.toString().orEmpty() ||
            current.reminderText != saved.remindAt?.toString().orEmpty() || current.newSubtask.isNotBlank()) {
            confirmation = TaskConfirmation.DISCARD
        } else editor = null
    }

    BackHandler(enabled = loading || editor != null) {
        if (!loading) closeEditor()
    }
    val projects = snapshot?.tasks.orEmpty().map { it.project }.filter(String::isNotBlank).distinct().sorted()
    val activeProject = projectFilter?.takeIf { view == NovaTaskView.PROJECTS && it in projects }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp).testTag("nova-tasks"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CoreWorkspaceHeader("Nova Tasks", enabled = !loading, onBack = { if (editor != null) closeEditor() else onBack() })
        if (reviewAssistantRead) TaskAssistantDenialDialog(space) { reviewAssistantRead = false }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (!loading && snapshot == null) TextButton(onClick = { reload++ }) { Text("Try again") }
        val current = editor
        val displayedSnapshot = snapshot
        val savedTasks = displayedSnapshot?.tasks.orEmpty()
        if (current == null) {
            NovaCoreAppActions {
                Button(enabled = !loading && snapshot != null, onClick = {
                    status = null
                    editor = TaskEditor(NovaTask(UUID.randomUUID().toString(), ""), "")
                }) { Text("New task") }
                TextButton(enabled = !loading && snapshot != null, onClick = {
                    if (space.current()) reviewAssistantRead = true
                }) { Text("Assistant access") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NovaTaskView.entries.forEach { tab ->
                    FilterChip(view == tab, { view = tab }, { Text(tab.label) })
                }
            }
            WorkspaceSearch(query, { query = it }, "Search tasks", Modifier.fillMaxWidth(),
                enabled = !loading && snapshot != null)
            if (view == NovaTaskView.PROJECTS && projects.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(activeProject == null, { projectFilter = null }, { Text("All projects") })
                    projects.forEach { project ->
                        FilterChip(activeProject == project, { projectFilter = project }, { Text(project) })
                    }
                }
                if (activeProject != null) {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton(enabled = !loading, onClick = {
                            projectEditor = ProjectEditor(activeProject, activeProject)
                        }) { Text("Rename project") }
                        TextButton(enabled = !loading, onClick = { removeProject = activeProject }) { Text("Remove project") }
                    }
                }
            }
            val search = query.trim()
            val today = LocalDate.now()
            val matches = savedTasks.filter { task ->
                view.includes(task, today) && (activeProject == null || task.project == activeProject) && (listOf(task.title, task.description, task.project, task.tags).any { it.contains(search, true) } ||
                    task.subtasks.any { it.title.contains(search, true) })
            }
            val ordered = if (view == NovaTaskView.PROJECTS) {
                matches.sortedWith(compareBy<NovaTask> { it.project.lowercase() }.thenBy { it.completed }
                    .thenBy { it.due ?: LocalDate.MAX })
            } else matches.sortedWith(compareBy<NovaTask> { it.completed }.thenBy { it.due ?: LocalDate.MAX }
                .thenByDescending { it.priority.ordinal })
            if (!loading && snapshot != null && ordered.isEmpty()) Text("No tasks in this view")
            if (snapshot != null) LazyColumn(Modifier.weight(1f), state = navigation.listScroll,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (view == NovaTaskView.TODAY) {
                    val due = savedTasks.filter { it.due == today || (!it.completed && it.due?.isBefore(today) == true) }
                    val completed = due.count { it.completed }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            WorkspaceLabel("Today’s progress", "$completed of ${due.size} done")
                            WorkspaceTaskProgress(completed, due.size)
                        }
                    }
                }
                items(ordered, key = { it.id }) { task ->
                    CoreWorkspaceCard(
                        onClick = { editor = TaskEditor(task, task.due?.toString().orEmpty()); status = null },
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(task.completed, onCheckedChange = { completed ->
                                persist(completeNovaTask(savedTasks, task.id, completed),
                                    if (completed) "Task completed" else "Task reopened")
                            }, enabled = !loading, modifier = Modifier.testTag("task-completion"))
                            Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                                Text(task.title, style = MaterialTheme.typography.titleMedium,
                                    textDecoration = if (task.completed) TextDecoration.LineThrough else TextDecoration.None)
                                val details = listOfNotNull(
                                    task.project.takeIf { it.isNotBlank() },
                                    task.due?.toString(),
                                    task.tags.takeIf(String::isNotBlank),
                                    task.subtasks.takeIf { it.isNotEmpty() }?.let {
                                        "${it.count { item -> item.completed }}/${it.size} subtasks"
                                    },
                                    task.priority.takeUnless { it == NovaTaskPriority.NONE }?.label,
                                )
                                if (details.isNotEmpty()) Text(details.joinToString(" · "),
                                    style = MaterialTheme.typography.labelMedium)
                                if (!hidden && task.persistentReminder && !task.completed) {
                                    val delivery = deliveryStates[task.id]
                                    Text(when (delivery) {
                                        CompanionReminderPolicy.DeliveryState.DUE -> "Reminder due"
                                        CompanionReminderPolicy.DeliveryState.SNOOZED -> "Reminder snoozed"
                                        CompanionReminderPolicy.DeliveryState.SCHEDULED -> "Reminder scheduled"
                                        else -> "Reminder status unavailable"
                                    }, style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.testTag("task-reminder-delivery-state"))
                                    if (delivery == CompanionReminderPolicy.DeliveryState.DUE) {
                                        TextButton(enabled = !loading, onClick = {
                                            if (!space.current() || loading) return@TextButton
                                            loading = true
                                            scope.launch {
                                                val result = withContext(Dispatchers.IO) {
                                                    runCatching { NovaReminders.snoozeTask(space, task, 15) }
                                                }
                                                if (!space.current()) return@launch
                                                val refreshed = withContext(Dispatchers.IO) {
                                                    runCatching { NovaReminders.taskDeliveryStates(space, savedTasks) }
                                                }
                                                val activeSnapshot = snapshot
                                                if (!space.current()) return@launch
                                                if (activeSnapshot == null || activeSnapshot != displayedSnapshot) {
                                                    loading = false
                                                    return@launch
                                                }
                                                deliveryPublication = if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                                                    TaskDeliverySnapshot(activeSnapshot, refreshed.getOrDefault(emptyMap())) else null
                                                status = when {
                                                    result.isFailure -> "Reminder could not be snoozed. Reopen Tasks to refresh."
                                                    result.getOrNull() == true -> "Reminder snoozed for 15 minutes"
                                                    else -> "No current outstanding reminder to snooze."
                                                }
                                                loading = false
                                            }
                                        }, modifier = Modifier.testTag("task-reminder-snooze")) { Text("Snooze reminder 15 min") }
                                    }
                                }
                                if (onOpenLink != null) {
                                    task.noteId?.let { id ->
                                        TextButton(enabled = !loading, onClick = {
                                            onOpenLink(NovaCoreLink.Record(NovaCoreApp.NOTES, id))
                                        }) { Text("Open linked note") }
                                    }
                                    task.due?.let { date ->
                                        TextButton(enabled = !loading, onClick = {
                                            onOpenLink(NovaCoreLink.DueDay(date))
                                        }) { Text("Show due date in Calendar") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val task = current.task
            val subtaskTitle = current.newSubtask
            val date = current.dueText.trim()
            val due = date.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val invalidDate = date.isNotEmpty() && due == null
            val reminderText = current.reminderText.trim()
            val reminder = reminderText.takeIf(String::isNotEmpty)?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
            val futureReminder = CompanionReminderPolicy.futureTime(due, reminder, ZoneId.systemDefault(), Instant.now())
            val invalidReminder = if (current.reminderOnly) !futureReminder
                else reminderText.isNotEmpty() && (reminder == null || due == null)
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (current.reminderOnly) Text("New reminder · Nothing is saved until you choose Save reminder.",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("companion-reminder-draft"))
                OutlinedTextField(task.title, { editor = current.copy(task = task.copy(title = it.take(200))) },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true, enabled = !loading)
                if (current.reminderOnly && !hidden && space.current()) {
                    Text("Quick reminder: type “Remind me to buy bread tomorrow at 12:00” as the title, or choose a date and time yourself.",
                        style = MaterialTheme.typography.bodySmall)
                    val quick = CompanionReminderPolicy.quickDraft(task.title, ZoneId.systemDefault(), Instant.now()).orElse(null)
                    if (quick != null) {
                        Text("Review details: ${quick.title()} · ${quick.date() ?: "choose a date"} · ${quick.time() ?: "choose a time"}. Nothing is saved.",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("companion-quick-reminder-preview"))
                        OutlinedButton(enabled = !loading, onClick = {
                            if (editor !== current || !space.current() || space.spaceId != "primary") return@OutlinedButton
                            val fresh = CompanionReminderPolicy.quickDraft(task.title, ZoneId.systemDefault(), Instant.now()).orElse(null)
                            if (fresh == null || fresh.title() != quick.title() || fresh.date() != quick.date() || fresh.time() != quick.time()) {
                                status = "Reminder details changed. Review the date and time again."
                                return@OutlinedButton
                            }
                            editor = current.copy(task = task.copy(title = fresh.title()),
                                dueText = fresh.date()?.toString().orEmpty(), reminderText = fresh.time()?.toString().orEmpty())
                            status = null
                        }, modifier = Modifier.testTag("companion-quick-reminder-apply")) { Text("Use these details") }
                    }
                }
                if (current.reminderOnly && !hidden) {
                    CompanionOwnerTextReminder(space, task.id, enabled = !loading,
                        onApply = { title ->
                            val latest = editor
                            if (loading || latest == null || !latest.reminderOnly ||
                                latest.task.id != task.id || !companionOwnerReviewAllowed(space)) false
                            else {
                                editor = latest.copy(task = latest.task.copy(title = title))
                                true
                            }
                        })
                }
                OutlinedTextField(task.description, { editor = current.copy(task = task.copy(description = it.take(4096))) },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Description") }, enabled = !loading)
                OutlinedTextField(task.project, { editor = current.copy(task = task.copy(project = it.take(120))) },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Project") }, singleLine = true, enabled = !loading)
                CoreWorkspaceDateField(current.dueText, "Due date", !loading,
                    onChange = { editor = current.copy(dueText = it) }, invalid = invalidDate)
                CoreWorkspaceTimeField(current.reminderText,
                    if (current.reminderOnly) "Reminder time (HH:MM)" else "Reminder time (HH:MM, optional)",
                    !loading, onChange = { editor = current.copy(reminderText = it) },
                    invalid = invalidReminder, errorText = if (current.reminderOnly) "Choose an unambiguous future date and time." else "Enter a valid time and set a due date.",
                    maxLength = 8)
                if (reminder != null) {
                    if (hidden) Text("Due reminders appear in Hidden Space.")
                    else {
                        NovaReminderPermission(space, !loading, persistent = task.persistentReminder)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(task.persistentReminder, onCheckedChange = { checked ->
                                editor = current.copy(task = task.copy(persistentReminder = checked))
                            }, enabled = !loading)
                            Column {
                                Text("Keep reminder until completed")
                                Text("Notification contains no task details. Android may allow dismissal.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                OutlinedTextField(task.tags, { editor = current.copy(task = task.copy(tags = it.take(200))) },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Tags") }, singleLine = true, enabled = !loading)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(enabled = !loading, onClick = { pickNote = true }) {
                        Text(if (task.noteId == null) "Link a note" else "Change linked note")
                    }
                    if (task.noteId != null) TextButton(enabled = !loading, onClick = {
                        editor = current.copy(task = task.copy(noteId = null))
                    }) { Text("Unlink note") }
                }
                Text("Subtasks", style = MaterialTheme.typography.titleSmall)
                task.subtasks.forEach { subtask ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(subtask.completed, onCheckedChange = { completed ->
                            editor = current.copy(task = task.copy(subtasks = task.subtasks.map {
                                if (it.id == subtask.id) it.copy(completed = completed) else it
                            }))
                        }, enabled = !loading)
                        OutlinedTextField(subtask.title, { title ->
                            editor = current.copy(task = task.copy(subtasks = task.subtasks.map {
                                if (it.id == subtask.id) it.copy(title = title.take(200)) else it
                            }))
                        }, modifier = Modifier.weight(1f), label = { Text("Subtask") }, singleLine = true, enabled = !loading)
                        TextButton(enabled = !loading, onClick = {
                            editor = current.copy(task = task.copy(subtasks = task.subtasks.filterNot { it.id == subtask.id }))
                        }) { Text("Remove") }
                    }
                }
                if (task.subtasks.size < NovaTaskLibrary.MAX_SUBTASKS) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(subtaskTitle, { editor = current.copy(newSubtask = it.take(200)) }, enabled = !loading,
                            modifier = Modifier.weight(1f), label = { Text("New subtask") }, singleLine = true)
                        TextButton(enabled = !loading && subtaskTitle.isNotBlank(), onClick = {
                            val subtask = NovaSubtask(UUID.randomUUID().toString(), subtaskTitle.trim())
                            editor = current.copy(task = task.copy(subtasks = task.subtasks + subtask), newSubtask = "")
                        }) { Text("Add") }
                    }
                }
                Text("Repeat after completion")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NovaTaskRepeat.entries.forEach { repeat ->
                        FilterChip(task.repeat == repeat, { editor = current.copy(task = task.copy(repeat = repeat)) },
                            { Text(repeat.label) }, enabled = !loading)
                    }
                }
                if (task.repeat != NovaTaskRepeat.NONE && due == null) Text("Set a due date for recurring tasks.")
                Text("Priority")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NovaTaskPriority.entries.forEach { priority ->
                        FilterChip(task.priority == priority, { editor = current.copy(task = task.copy(priority = priority)) },
                            { Text(priority.label) }, enabled = !loading)
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(enabled = !loading && task.title.isNotBlank() && task.subtasks.all { it.title.isNotBlank() } &&
                        subtaskTitle.isBlank() && !invalidDate && !invalidReminder && (task.repeat == NovaTaskRepeat.NONE || due != null), onClick = {
                        if (current.reminderOnly && (!space.current() || space.spaceId != "primary" ||
                                transferredReminderAuthority?.invoke() == false ||
                                !CompanionReminderPolicy.futureTime(due, reminder, ZoneId.systemDefault(), Instant.now()))) {
                            status = "Choose an unambiguous future reminder time while Primary Space is unlocked."
                            return@Button
                        }
                        val updated = task.copy(title = task.title.trim(), project = task.project.trim(), due = due, remindAt = reminder,
                            persistentReminder = !hidden && due != null && reminder != null && task.persistentReminder,
                            subtasks = task.subtasks.map { it.copy(title = it.title.trim()) },
                            repeatDay = if (due == task.due) task.repeatDay else due?.dayOfMonth)
                        val tasks = if (savedTasks.any { it.id == task.id }) {
                            savedTasks.map { if (it.id == task.id) updated else it }
                        } else savedTasks + updated
                        persist(tasks, if (current.reminderOnly) "Reminder saved" else "Task saved")
                    }) { Text(if (current.reminderOnly) "Save reminder" else "Save task") }
                    TextButton(enabled = !loading, onClick = { closeEditor() }) { Text("Back to tasks") }
                    if (savedTasks.any { it.id == task.id }) {
                        TextButton(enabled = !loading, onClick = { confirmation = TaskConfirmation.DELETE }) { Text("Delete") }
                    }
                }
            }
        }
    }
    if (pickNote) NovaNotePicker(space, onChoose = { id ->
        editor = editor?.let { it.copy(task = it.task.copy(noteId = id)) }
        pickNote = false
    }, onDismiss = { pickNote = false })
    projectEditor?.let { project ->
        val name = project.name.trim()
        val valid = name.isNotEmpty() && name != project.original &&
            projects.none { it != project.original && it.equals(name, ignoreCase = true) }
        AlertDialog(
            onDismissRequest = { projectEditor = null },
            title = { Text("Rename project") },
            text = {
                OutlinedTextField(project.name, { projectEditor = project.copy(name = it.take(120)) },
                    singleLine = true, label = { Text("Project name") })
            },
            confirmButton = {
                TextButton(enabled = valid && !loading, onClick = {
                    projectEditor = null
                    persist(snapshot?.tasks.orEmpty().map {
                        if (it.project == project.original) it.copy(project = name) else it
                    }, "Project renamed")
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { projectEditor = null }) { Text("Cancel") } },
        )
    }
    removeProject?.let { project ->
        AlertDialog(
            onDismissRequest = { removeProject = null },
            title = { Text("Remove project?") },
            text = { Text("The tasks will be kept without this project label.") },
            confirmButton = {
                TextButton(enabled = !loading, onClick = {
                    removeProject = null
                    persist(snapshot?.tasks.orEmpty().map {
                        if (it.project == project) it.copy(project = "") else it
                    }, "Project removed")
                }) { Text("Remove project") }
            },
            dismissButton = { TextButton(onClick = { removeProject = null }) { Text("Cancel") } },
        )
    }
    confirmation?.let { action ->
        val deleting = action == TaskConfirmation.DELETE
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(if (deleting) "Delete this task?" else "Discard unsaved changes?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmation = null
                    if (deleting) persist(snapshot?.tasks.orEmpty().filterNot { it.id == editor?.task?.id }, "Task deleted")
                    else editor = null
                }) { Text(if (deleting) "Delete" else "Discard") }
            },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancel") } },
        )
    }
}
