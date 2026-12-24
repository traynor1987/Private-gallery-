package uk.co.traynor.privategallery.home2

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.core.brain.PrimaryMemorySyncJourney
import uk.co.traynor.privategallery.core.brain.PrimaryMemoryPolicy
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Authenticated Primary-only consent review. Production stays unavailable until separate C02 admission.
 */
@Composable
internal fun PrimaryMemoryConsentReview(space: SpaceContext, fixtureJourney: PrimaryMemorySyncJourney? = null) {
    if (space.spaceId != "primary") return
    val journey = remember(space, fixtureJourney) { fixtureJourney ?: PrimaryMemorySyncJourney.production(space) }
    var live by remember(space) { mutableStateOf(space.current()) }
    var review by remember(space) { mutableStateOf(false) }
    DisposableEffect(space) {
        val main = Handler(Looper.getMainLooper())
        val retirement = space.onRetire { main.post { live = false; review = false } }
        onDispose { retirement.close() }
    }
    if (!live || !space.current()) return
    OutlinedButton(
        onClick = { if (space.current()) review = true },
        modifier = Modifier.fillMaxWidth().testTag("primary-memory-review"),
    ) { Text(if (journey == null) "Review Nova memory (unavailable)" else "Review Nova memory") }
    if (review && space.current()) {
        PanicHomeDialog(onDismissRequest = { review = false },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)) {
            Surface(shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth().testTag("primary-memory-review-dialog")) {
                Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Nova memory consent review", style = MaterialTheme.typography.titleLarge)
                    if (journey != null) PrimaryMemorySyncJourneyPanel(space, journey) else {
                    Text("Memory sync is off and unavailable. This review does not grant or store consent.")
                    Text("Eligible in a future approved flow: only individually selected preferences, tasks and conversation summaries.")
                    Text("Never included: Hidden Space, raw messages, media, health or journal records, credentials or automatic conversation history.")
                    Text("Before opt-in is available, authenticated identity, durable consent and rollback protection, a verified encrypted server connection, and review of deletion and retention must be ready.")
                    Text("Nothing is read or sent by opening or closing this review.")
                    }
                    TextButton(onClick = { review = false }, modifier = Modifier.testTag("primary-memory-review-close")) {
                        Text("Close review")
                    }
                }
            }
        }
    }
}



@Composable
private fun PrimaryMemorySyncJourneyPanel(space: SpaceContext, journey: PrimaryMemorySyncJourney) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val foreground = remember(space, lifecycle) { AtomicBoolean(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    val attached = remember(space) { AtomicBoolean(true) }
    val scope = rememberCoroutineScope()
    var phase by remember(journey) { mutableStateOf(PrimaryMemorySyncJourney.Phase.NONE_OR_UNAVAILABLE) }
    var busy by remember { mutableStateOf(true) }
    var input by remember { mutableStateOf("") }
    var reviewed by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf(PrimaryMemoryPolicy.Kind.OWNER_PREFERENCE) }
    var visibleText by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("Checking local consent state…") }
    var active by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(space, lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            val resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            foreground.set(resumed)
            if (!resumed) {
                attached.set(false)
                active?.cancel(); busy = false
                input = ""; reviewed = false; visibleText = null
                status = "Review ended; reopen memory review to check state."
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            attached.set(false); foreground.set(false); active?.cancel()
            lifecycle.removeObserver(observer)
        }
    }
    fun run(operation: (allowed: () -> Boolean) -> Pair<String, String?>) {
        if (busy || !foreground.get() || !attached.get() || !space.current()) return
        busy = true; visibleText = null; reviewed = false
        active = scope.launch {
            val job = currentCoroutineContext()[Job]
            fun allowed() = attached.get() && foreground.get() && job?.isActive == true && space.current()
            val (result, updated) = withContext(Dispatchers.IO) {
                operation(::allowed) to journey.phase(::allowed)
            }
            if (allowed()) { status = result.first; visibleText = result.second; phase = updated; busy = false }
        }
    }
    LaunchedEffect(journey) {
        val job = currentCoroutineContext()[Job]
        fun allowed() = attached.get() && foreground.get() && job?.isActive == true && space.current()
        phase = withContext(Dispatchers.IO) { journey.phase(::allowed) }
        busy = false; status = "Review each action explicitly. No automatic sync or AI call."
    }
    val enabled = !busy && attached.get() && foreground.get() && space.current()
    Text("Only an individually reviewed preference, task or conversation summary. No raw messages, media, health, journal or credentials. Same-device review only; no automatic restoration.")
    Text("Queueing requires your saved Nova Brain connection but does not contact it. Later send, remote review and remote revoke require the same saved server and credentials; a connection change never transfers the record. Local revocation remains available offline.")
    Text(when (phase) {
        PrimaryMemorySyncJourney.Phase.NONE_OR_UNAVAILABLE -> "No active verified memory record."
        PrimaryMemorySyncJourney.Phase.PENDING -> "Approved encrypted memory is waiting locally."
        PrimaryMemorySyncJourney.Phase.ACKNOWLEDGED -> "Authenticated server receipt recorded."
        PrimaryMemorySyncJourney.Phase.REVOKED -> "Local consent is revoked; remote deletion may still need confirmation."
    })
    if (phase == PrimaryMemorySyncJourney.Phase.NONE_OR_UNAVAILABLE) {
        listOf(PrimaryMemoryPolicy.Kind.OWNER_PREFERENCE to "Preference",
            PrimaryMemoryPolicy.Kind.OWNER_TASK to "Task",
            PrimaryMemoryPolicy.Kind.OWNER_CONVERSATION_SUMMARY to "Conversation summary").forEach { (value, label) ->
            Row { RadioButton(selected = kind == value, enabled = enabled, onClick = { kind = value; reviewed = false }); Text(label) }
        }
        OutlinedTextField(value = input, onValueChange = {
            if (it.length <= PrimaryMemoryPolicy.MAX_VALUE_BYTES) { input = it; reviewed = false }
        }, enabled = enabled, label = { Text("Individually reviewed memory") },
            modifier = Modifier.fillMaxWidth().testTag("memory-journey-input"))
        Row {
            Checkbox(checked = reviewed, enabled = enabled, onCheckedChange = { reviewed = it },
                modifier = Modifier.testTag("memory-journey-confirm"))
            Text("I explicitly approve this individual record for encrypted memory. It contains no excluded data.")
        }
        Button(enabled = enabled && reviewed && input.isNotBlank(), modifier = Modifier.testTag("memory-journey-queue"), onClick = {
            val chosen = kind; val exact = input; input = ""
            run { live -> (if (journey.queueFirst(chosen, exact, true, live)) "Encrypted memory queued locally; nothing sent."
                else "Unable to queue safely. Nothing was sent.") to null }
        }) { Text("Queue approved encrypted memory") }
    }
    if (phase == PrimaryMemorySyncJourney.Phase.PENDING) {
        Button(enabled = enabled, modifier = Modifier.testTag("memory-journey-send"), onClick = {
            run { live -> (if (journey.send(true, live)) "Exact authenticated receipt recorded."
                else "No verified receipt; encrypted memory was not marked sent.") to null }
        }) { Text("Send approved encrypted memory") }
    }
    if (phase == PrimaryMemorySyncJourney.Phase.PENDING || phase == PrimaryMemorySyncJourney.Phase.ACKNOWLEDGED) {
        OutlinedButton(enabled = enabled, modifier = Modifier.testTag("memory-journey-review"), onClick = {
            run { live -> val value = journey.reviewText(true, live)
                (if (value == null) "Memory unavailable." else "Reviewed memory for this session only.") to value }
        }) { Text("Review saved memory") }
        Row { Checkbox(checked = reviewed, enabled = enabled, onCheckedChange = { reviewed = it },
            modifier = Modifier.testTag("memory-journey-revoke-confirm")); Text("Revoke consent and retire the local key.") }
        OutlinedButton(enabled = enabled && reviewed, modifier = Modifier.testTag("memory-journey-revoke"), onClick = {
            run { live -> (if (journey.revokeLocal(true, live)) "Local consent revoked; remote deletion is separate."
                else "Local revocation or key retirement could not be fully verified.") to null }
        }) { Text("Revoke locally") }
    }
    if (phase == PrimaryMemorySyncJourney.Phase.REVOKED) {
        OutlinedButton(enabled = enabled, modifier = Modifier.testTag("memory-journey-remote-revoke"), onClick = {
            run { live -> (if (journey.revokeRemote(true, live)) "Authenticated remote revocation confirmed for this request."
                else "Remote revocation is not confirmed.") to null }
        }) { Text("Request remote revoke") }
    }
    visibleText?.let { Text(it, modifier = Modifier.testTag("memory-journey-reviewed-value")) }
    Text(status, modifier = Modifier.testTag("memory-journey-status"))
}
