package uk.co.traynor.privategallery.home2

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.core.permissions.CapabilityDenialStore

/** Primary exact local owner review; Hidden retains its existing restrictive-only dialog. */
@Composable
internal fun TaskAssistantDenialDialog(space: SpaceContext, onDismiss: () -> Unit) {
    if (space.spaceId == "primary") PrimaryTaskLocalReviewDialog(space, onDismiss)
    else RestrictedTaskAssistantDenialDialog(space, onDismiss)
}

@Composable
private fun RestrictedTaskAssistantDenialDialog(space: SpaceContext, onDismiss: () -> Unit) {
    val review = remember(space) { runCatching { space.taskAssistantDenialReview() }.getOrNull() }
    if (review == null) {
        LaunchedEffect(space) { onDismiss() }
        return
    }
    val scope = rememberCoroutineScope()
    var status by remember(review) { mutableStateOf<CapabilityDenialStore.Status?>(null) }
    var saving by remember(review) { mutableStateOf(false) }
    var failed by remember(review) { mutableStateOf(false) }
    DisposableEffect(review) { onDispose { review.close() } }
    LaunchedEffect(review) {
        val result = withContext(Dispatchers.IO) { review.status() }
        review.publishIfCurrent { status = result }
    }
    val recorded = status == CapabilityDenialStore.Status.RECORDED_DENY
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Assistant access to Nova Tasks") },
        text = {
            Text(
                "Assistant/integration task reads are blocked in this Space. Local assistant briefings and Find exclude Tasks. Direct authenticated Nova Tasks and your owner agenda remain available. " +
                "Recording Deny saves a local restriction for future built-in integration review, not permission to read or share tasks. " +
                when {
                    saving -> "Saving the restriction…"
                    failed -> "Could not confirm the save. Close and reopen to check; access remains blocked."
                    status == null -> "Checking whether a restriction was recorded…"
                    recorded -> "Deny recorded in encrypted local storage."
                    else -> "A recorded restriction could not be confirmed. Access remains blocked."
                }
            )
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Close") } },
        confirmButton = {
            TextButton(
                enabled = status != null && !recorded && !saving && !failed,
                onClick = {
                    if (!space.current() || saving || failed || recorded || status == null) return@TextButton
                    saving = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { runCatching { review.recordExplicitDeny() } }
                        review.publishIfCurrent {
                            saving = false
                            failed = result.isFailure
                            status = result.getOrDefault(CapabilityDenialStore.Status.UNAVAILABLE_DENY)
                        }
                    }
                },
            ) { Text("Record Deny") }
        },
    )
}

/** Existing permission surface, not the conversational assistant. All source work stays on IO. */
@Composable
private fun PrimaryTaskLocalReviewDialog(space: SpaceContext, onDismiss: () -> Unit) {
    val legacy = remember(space) { runCatching { space.taskAssistantDenialReview() }.getOrNull() }
    if (legacy == null) {
        LaunchedEffect(space) { onDismiss() }
        return
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val foreground = remember(space, lifecycle) { AtomicBoolean(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    val controller = remember(space, legacy, foreground) { TaskAssistantLocalReview(space, legacy, foreground::get) }
    val epoch = remember(controller) { AtomicLong(0) }
    val scope = rememberCoroutineScope()
    var resumed by remember(controller) { mutableStateOf(foreground.get()) }
    var state by remember(controller) { mutableStateOf<TaskAssistantLocalReview.State?>(null) }
    var result by remember(controller) { mutableStateOf<TaskAssistantLocalReview.Result?>(null) }
    var title by remember(controller) { mutableStateOf("") }
    var busy by remember(controller) { mutableStateOf(false) }
    var message by remember(controller) { mutableStateOf<String?>(null) }

    fun owner() = foreground.get() && space.current() && space.spaceId == "primary"
    fun retire() {
        epoch.incrementAndGet()
        controller.retireView()
        result = null
        title = ""
        busy = false
        message = null
    }
    fun refresh() {
        val generation = epoch.get()
        scope.launch {
            val checked = withContext(Dispatchers.IO) { controller.state() }
            withContext(Dispatchers.Main.immediate) {
                if (epoch.get() == generation && owner()) space.publishIfCurrent {
                    if (epoch.get() == generation && owner()) state = checked
                }
            }
        }
    }
    DisposableEffect(controller, lifecycle) {
        val disposed = AtomicBoolean(false)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && !disposed.get()) {
                foreground.set(space.current())
                resumed = foreground.get()
                refresh()
            } else if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_DESTROY) {
                foreground.set(false)
                resumed = false
                retire()
                state = null
            }
        }
        lifecycle.addObserver(observer)
        val retirement = space.onRetire {
            foreground.set(false)
            controller.retireView()
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (!disposed.get()) {
                    resumed = false
                    retire()
                    state = TaskAssistantLocalReview.State.UNAVAILABLE
                }
            }
        }
        if (owner()) refresh()
        onDispose {
            disposed.set(true)
            foreground.set(false)
            epoch.incrementAndGet()
            controller.close()
            legacy.close()
            retirement.close()
            lifecycle.removeObserver(observer)
        }
    }

    fun decide(action: (() -> Boolean) -> Boolean) {
        if (!owner() || busy) return
        retire()
        busy = true
        val generation = epoch.get()
        fun live() = epoch.get() == generation && owner()
        scope.launch {
            val (accepted, checked) = withContext(Dispatchers.IO) {
                runCatching { action(::live) }.getOrDefault(false) to controller.state()
            }
            withContext(Dispatchers.Main.immediate) {
                if (!live()) return@withContext
                space.publishIfCurrent {
                    if (live()) {
                        busy = false
                        state = checked
                        message = if (accepted) null else "The permission change could not be confirmed. No read was authorized."
                    }
                }
            }
        }
    }
    fun readSelected() {
        val exact = title.trim()
        val prior = state
        if (!owner() || busy || prior !in setOf(TaskAssistantLocalReview.State.ASK,
                TaskAssistantLocalReview.State.HOUR, TaskAssistantLocalReview.State.ALWAYS) || exact.isBlank()) return
        retire()
        busy = true
        val generation = epoch.get()
        val readEpoch = controller.captureReadEpoch()
        fun live() = epoch.get() == generation && owner() && controller.captureReadEpoch() == readEpoch
        scope.launch {
            val checked = withContext(Dispatchers.IO) {
                val found = if (prior == TaskAssistantLocalReview.State.ASK)
                    controller.readExact(exact, true, readEpoch, ::live)
                else controller.readGranted(exact, true, readEpoch, ::live)
                found?.takeIf { live() && controller.resultCurrent(it) }
            }
            withContext(Dispatchers.Main.immediate) {
                if (epoch.get() != generation || !owner()) return@withContext
                space.publishIfCurrent {
                    if (epoch.get() == generation && owner()) {
                        busy = false
                        result = checked.takeIf { live() }
                        if (result == null) message = "Access could not be confirmed. No task is displayed."
                    }
                }
            }
        }
    }
    LaunchedEffect(resumed, state) {
        if (state != TaskAssistantLocalReview.State.HOUR) return@LaunchedEffect
        while (owner() && state == TaskAssistantLocalReview.State.HOUR) {
            delay(5_000)
            if (busy || !owner()) continue
            val generation = epoch.get()
            val checked = withContext(Dispatchers.IO) { controller.state() }
            if (checked != TaskAssistantLocalReview.State.HOUR && owner() && epoch.get() == generation) {
                retire()
                state = checked
            }
        }
    }
    LaunchedEffect(result) {
        val visible = result ?: return@LaunchedEffect
        while (result === visible && owner()) {
            if (!withContext(Dispatchers.IO) { controller.resultCurrent(visible) }) break
            delay(250)
        }
        if (result === visible) {
            withContext(Dispatchers.Main.immediate) {
                retire()
                message = "The task review ended. Request fresh access."
                if (owner()) refresh()
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) { retire(); onDismiss() } },
        title = { Text("Local Tasks permission") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Nova Space-only local exact task title lookup. A duration grants only this built-in Tasks review, never background, conversation, history or provider access. Each lookup requires you to be here, authenticated, and deliberately select a title. Nothing is sent or added to chat.")
                message?.let { Text(it) }
                if (!resumed || !owner()) Text("Authenticate and return to review local access.")
                else when (state) {
                    null -> Text("Checking local restriction…")
                    TaskAssistantLocalReview.State.LEGACY_DENY_REQUIRED -> {
                        Text("No verified existing restriction. Record Deny first; this grants no access.")
                        OutlinedButton(enabled = !busy, onClick = { decide { controller.recordLegacyDeny(true, it) } }) { Text("Record Deny") }
                    }
                    TaskAssistantLocalReview.State.MIGRATION_REQUIRED -> {
                        Text("Verified Deny exists. Establish separate rollback-protected Deny before any reset.")
                        OutlinedButton(enabled = !busy, onClick = { decide { controller.migrateDeny(true, it) } }) { Text("Migrate restrictive Deny") }
                    }
                    TaskAssistantLocalReview.State.DENY -> {
                        Text("Don’t allow. The independent local restriction is verified.")
                        OutlinedButton(enabled = !busy, onClick = { decide { controller.resetToAsk(true, it) } }) { Text("Reset to Ask every time") }
                    }
                    TaskAssistantLocalReview.State.ASK, TaskAssistantLocalReview.State.HOUR, TaskAssistantLocalReview.State.ALWAYS -> {
                        Text(when (state) {
                            TaskAssistantLocalReview.State.HOUR -> "Allow for one hour on this authenticated local Tasks scope. Reboot ends access; an unavailable device clock blocks access."
                            TaskAssistantLocalReview.State.ALWAYS -> "Always allow on this local Tasks scope only, while you are authenticated. You can revoke at any time."
                            else -> "Ask every time. Each exact lookup requires permission."
                        })
                        if (result == null) {
                            OutlinedTextField(title, { title = it.take(200) }, label = { Text("Exact task title") },
                                enabled = !busy, singleLine = true, modifier = Modifier.testTag("task-local-exact-title"))
                            OutlinedButton(enabled = !busy && title.isNotBlank(), onClick = ::readSelected,
                                modifier = Modifier.testTag(if (state == TaskAssistantLocalReview.State.ASK)
                                    "task-local-allow-once" else "task-local-granted-read")) {
                                Text(if (state == TaskAssistantLocalReview.State.ASK) "Allow this exact read once" else "Read exact title")
                            }
                        } else {
                            Text("Local result · clears in one minute, at grant expiry, or when you leave.")
                            val shown = result
                            if (shown?.rows.isNullOrEmpty()) Text("No exact match.")
                            else shown?.rows?.forEach { row ->
                                Text(row.title, modifier = Modifier.testTag("task-local-result"))
                                Text(listOfNotNull(if (row.completed) "Completed" else "Open", row.due?.let { "Due $it" }).joinToString(" · "))
                            }
                            TextButton(onClick = { retire() }) { Text("Hide result") }
                        }
                        if (state == TaskAssistantLocalReview.State.ASK && result == null) {
                            OutlinedButton(enabled = !busy, onClick = {
                                decide { controller.grantDuration(NovaTaskLocalDurableConsent.Mode.HOUR, true, it) }
                            }, modifier = Modifier.testTag("task-local-allow-hour")) { Text("Allow local Tasks for 1 hour") }
                            OutlinedButton(enabled = !busy, onClick = {
                                decide { controller.grantDuration(NovaTaskLocalDurableConsent.Mode.ALWAYS, true, it) }
                            }, modifier = Modifier.testTag("task-local-allow-always")) { Text("Always allow local Tasks") }
                        }
                        if (state != TaskAssistantLocalReview.State.ASK) {
                            OutlinedButton(enabled = !busy, onClick = { decide { controller.returnDurationToAsk(true, it) } }) {
                                Text("Ask every time instead")
                            }
                        }
                        OutlinedButton(enabled = !busy, onClick = { decide { controller.revoke(true, it) } },
                            modifier = Modifier.testTag("task-local-revoke")) { Text("Don’t allow — revoke local review") }
                    }
                    TaskAssistantLocalReview.State.HOUR_EXPIRED -> {
                        Text("The hour expired, the device rebooted, or the monotonic clock could not be verified. No lookup is permitted.")
                        OutlinedButton(enabled = !busy, onClick = { decide { controller.returnDurationToAsk(true, it) } }) {
                            Text("Reset to Ask every time")
                        }
                        OutlinedButton(enabled = !busy, onClick = { decide { controller.revoke(true, it) } }) { Text("Don’t allow") }
                    }
                    TaskAssistantLocalReview.State.UNAVAILABLE -> Text("Restriction or witness is unavailable. No read is permitted. Corrupt or replayed state is not reset.")
                }
                if (busy) Text("Checking the exact local permission…")
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(enabled = !busy, onClick = { retire(); onDismiss() }) { Text("Close") } },
    )
}
