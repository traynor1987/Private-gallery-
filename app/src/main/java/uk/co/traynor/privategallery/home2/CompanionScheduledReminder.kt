package uk.co.traynor.privategallery.home2

import android.content.Context
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Info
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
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
    sourceCurrent: () -> Boolean = { true },
) {
    val liveAuthorized by rememberUpdatedState(authorized)
    val liveClose by rememberUpdatedState(close)
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(true) }
    var saved by remember { mutableStateOf(false) }
    var scheduled by remember { mutableStateOf(false) }
    var undone by remember { mutableStateOf(false) }
    var retired by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Confirming your reminder after Nova Space unlock…") }
    fun current() = !retired && runCatching {
        liveAuthorized() && companionOwnerReviewAllowed(space)
    }.getOrDefault(false)
    fun retire() {
        if (!retired) {
            retired = true
            liveClose()
        }
    }
    // The receipt contains an owner-authorised action title. Never retain it in a
    // visible UI if Primary access, Sanctuary/mode policy, or host activity is lost.
    LaunchedEffect(space, task.id) {
        while (!retired && current()) delay(200)
        retire()
    }
    if (!current()) return
    LaunchedEffect(space, task.id) {
        if (!started.compareAndSet(false, true)) {
            status = "This one-time confirmation was already used. Open Tasks to check its result."
            busy = false
            return@LaunchedEffect
        }
        val result = withContext(Dispatchers.IO) {
            try {
                check(current())
                check(SystemClock.elapsedRealtime() - confirmedAt in 0L..120_000L)
                check(zone == ZoneId.systemDefault() && CompanionReminderPolicy.futureTime(task.due, task.remindAt, zone, Instant.now()))
                val library = NovaTaskLibrary(space)
                val previous = library.read()
                check(previous.tasks.none { it.id == task.id } && current() && sourceCurrent() && current())
                library.save(previous, previous.tasks + task) ?: error("Task list changed")
                // Confirm the exact task persisted separately from confirmation that
                // the delivery index and Android scheduling were successfully updated.
                val persisted = library.read()
                check(current() && persisted.tasks.singleOrNull { it.id == task.id } == task)
                val armed = current() && try {
                    NovaReminders.syncTasks(space, persisted.tasks)
                    current() && NovaReminders.taskDeliveryStates(space, listOf(task))[task.id] in
                        setOf(CompanionReminderPolicy.DeliveryState.SCHEDULED,
                            CompanionReminderPolicy.DeliveryState.DUE, CompanionReminderPolicy.DeliveryState.SNOOZED)
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { false }
                true to armed
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { false to false }
        }
        if (!current()) { retire(); return@LaunchedEffect }
        saved = result.first
        scheduled = result.second
        status = when {
            !saved -> "Reminder not confirmed. No automatic retry was made. Check Tasks if necessary."
            !scheduled -> "Reminder saved, but Android scheduling could not be confirmed."
            !NovaReminders.canNotifyPersistent(space) -> "Reminder saved and scheduled. Android notifications are blocked."
            else -> "Reminder saved and scheduled."
        }
        busy = false
    }
    BackHandler { if (!busy) retire() /* Do not interrupt the one-shot commit. */ }
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
        Surface(Modifier.align(Alignment.BottomCenter).widthIn(max = 620.dp).fillMaxWidth()
            .heightIn(max = maxHeight).testTag("companion-reminder-receipt"),
            color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shadowElevation = 10.dp, tonalElevation = 4.dp) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Nova Companion", style = MaterialTheme.typography.titleLarge)
                        Text("Authenticated Nova Space · private", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary)
                    }
                }
                // Owner-confirmed request only; no originating notification, sender
                // or protected message body is carried into this volatile receipt.
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Add this reminder", style = MaterialTheme.typography.labelMedium)
                        Text(task.title, style = MaterialTheme.typography.titleMedium)
                        Text("${task.due} · ${task.remindAt}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                    color = if ((saved && scheduled) || undone) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!busy) {
                                Icon(if ((saved && scheduled) || undone) Icons.Default.CheckCircle else Icons.Default.Info,
                                    contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                            }
                            Text(status, modifier = Modifier.weight(1f).testTag("companion-reminder-result"),
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (saved) {
                            TextButton(enabled = !busy && current(), onClick = {
                                if (busy || !saved || !current()) return@TextButton
                                busy = true
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        try {
                                            check(current())
                                            val library = NovaTaskLibrary(space)
                                            val previous = library.read()
                                            // Exact equality + CAS; don't delete edits, completions,
                                            // replacements, duplicates or a different reminder.
                                            check(previous.tasks.singleOrNull { it.id == task.id } == task && current())
                                            library.save(previous, previous.tasks.filterNot { it.id == task.id })
                                                ?: error("Task list changed")
                                            val persisted = library.read()
                                            check(current() && persisted.tasks.none { it.id == task.id })
                                            val reconciled = current() && try {
                                                NovaReminders.syncTasks(space, persisted.tasks)
                                                current() && !NovaReminders.hasTaskDeliveryEntry(space, task.id)
                                            } catch (cancel: CancellationException) { throw cancel }
                                            catch (_: Exception) { false }
                                            true to reconciled
                                        } catch (cancel: CancellationException) { throw cancel }
                                        catch (_: Exception) { false to false }
                                    }
                                    if (!current()) { retire(); return@launch }
                                    val removed = result.first
                                    scheduled = false
                                    if (removed) { saved = false; undone = result.second }
                                    status = when {
                                        !removed -> "Undo unavailable: the exact reminder changed or could not be removed."
                                        !result.second -> "Reminder removed. Android scheduling could not be reconciled; reopen Tasks."
                                        else -> "Reminder undone."
                                    }
                                    busy = false
                                }
                            }, modifier = Modifier.testTag("companion-reminder-undo")) { Text("Undo") }
                        }
                    }
                }
                Button(enabled = !busy && current(), onClick = ::retire,
                    modifier = Modifier.fillMaxWidth().testTag("companion-reminder-done")) { Text("Back to Companion") }
            }
        }
    }
}
