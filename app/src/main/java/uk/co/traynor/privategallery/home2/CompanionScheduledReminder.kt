package uk.co.traynor.privategallery.home2

import android.content.Context
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.companion.CompanionReminderDraft
import uk.co.traynor.privategallery.core.companion.CompanionReminderPolicy
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.novaos2.openNovaPrimaryPresentation

/** Start only after explicit confirmation of the exact title/date/time in Companion.
 * The existing one-shot Primary presentation carries the draft in volatile process
 * memory, never Intent extras, and requires fresh workspace authentication. It is
 * a compact receipt and exact undo surface, not the Tasks settings or list. */
internal fun openCompanionScheduledReminder(context: Context, draft: CompanionReminderDraft, allowed: () -> Boolean): Boolean {
    if (BuildConfig.NOVAOS_TEST_EDITION || !allowed()) return false
    val zone = ZoneId.systemDefault()
    val confirmed = CompanionReminderDraft.confirmed(draft.title, draft.date?.toString().orEmpty(),
        draft.time?.toString().orEmpty(), zone = zone) ?: return false
    val confirmedAt = SystemClock.elapsedRealtime()
    val task = NovaTask(UUID.randomUUID().toString(), confirmed.title, due = confirmed.date,
        remindAt = confirmed.time, persistentReminder = true)
    val started = AtomicBoolean(false)
    // Single use. A recomposition/recreation cannot create another task.
    return allowed() && openNovaPrimaryPresentation(context) { space, close, authorized ->
        CompanionScheduledReminderReceipt(space, task, zone, confirmedAt, started, authorized, close)
    }
}

/** The existing encrypted Primary task CAS and reminder scheduler are reused.
 * Saving and scheduling are reported separately. */
@Composable
internal fun CompanionScheduledReminderReceipt(
    space: SpaceContext, task: NovaTask, zone: ZoneId, confirmedAt: Long, started: AtomicBoolean,
    authorized: () -> Boolean, close: () -> Unit,
) {
    val liveAuthorized by rememberUpdatedState(authorized)
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(true) }
    var saved by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Confirming your reminder after Primary unlock…") }
    fun current() = liveAuthorized() && companionOwnerReviewAllowed(space)
    if (!current()) {
        LaunchedEffect(Unit) { close() }
        return
    }
    LaunchedEffect(space, task.id) {
        if (!started.compareAndSet(false, true)) {
            status = "This one-time confirmation was already used. Open Tasks to check its result."
            busy = false
            return@LaunchedEffect
        }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                check(current())
                check(SystemClock.elapsedRealtime() - confirmedAt in 0L..120_000L)
                check(zone == ZoneId.systemDefault() && CompanionReminderPolicy.futureTime(task.due, task.remindAt, zone, Instant.now()))
                val library = NovaTaskLibrary(space)
                val previous = library.read()
                check(previous.tasks.none { it.id == task.id } && current())
                library.save(previous, previous.tasks + task) ?: error("Task list changed")
                val armed = current() && runCatching { NovaReminders.syncTasks(space, library.read().tasks) }.isSuccess
                true to armed
            }
        }
        if (!current()) { close(); return@LaunchedEffect }
        saved = result.getOrNull()?.first == true
        status = when {
            !saved -> "Reminder not confirmed. No automatic retry was made. Check Tasks if necessary."
            result.getOrNull()?.second != true -> "Reminder saved, but Android scheduling could not be confirmed."
            !NovaReminders.canNotifyPersistent(space) -> "Reminder saved and scheduled. Android notifications are blocked."
            else -> "Reminder saved and scheduled."
        }
        busy = false
    }
    BackHandler(enabled = busy) { /* Do not interrupt the one-shot commit. */ }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(20.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.Start) {
            Text("Nova Companion", style = MaterialTheme.typography.headlineSmall)
            Text(task.title, style = MaterialTheme.typography.titleLarge)
            Text("${task.due} · ${task.remindAt}")
            Text(status, modifier = Modifier.testTag("companion-reminder-result"))
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (saved) {
                OutlinedButton(enabled = !busy && current(), onClick = {
                    if (busy || !saved || !current()) return@OutlinedButton
                    busy = true
                    scope.launch {
                        val undone = withContext(Dispatchers.IO) {
                            runCatching {
                                check(current())
                                val library = NovaTaskLibrary(space)
                                val previous = library.read()
                                check(previous.tasks.singleOrNull { it.id == task.id } == task && current())
                                library.save(previous, previous.tasks.filterNot { it.id == task.id })
                                    ?: error("Task list changed")
                                val reconciled = current() && runCatching { NovaReminders.syncTasks(space, library.read().tasks) }.isSuccess
                                true to reconciled
                            }
                        }
                        if (!current()) { close(); return@launch }
                        val removed = undone.getOrNull()?.first == true
                        if (removed) saved = false
                        status = when {
                            !removed -> "Undo unavailable: the exact reminder changed or could not be removed."
                            undone.getOrNull()?.second != true -> "Reminder removed. Android scheduling could not be reconciled; reopen Tasks."
                            else -> "Reminder undone."
                        }
                        busy = false
                    }
                }, modifier = Modifier.testTag("companion-reminder-undo")) { Text("Undo reminder") }
            }
            Button(enabled = !busy, onClick = close, modifier = Modifier.testTag("companion-reminder-done")) { Text("Back to Companion") }
        }
    }
}
