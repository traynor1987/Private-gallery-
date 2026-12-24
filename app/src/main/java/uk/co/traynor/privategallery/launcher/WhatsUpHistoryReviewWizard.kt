package uk.co.traynor.privategallery.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import uk.co.traynor.privategallery.core.guardian.LocalHistoryReviewBatch
import uk.co.traynor.privategallery.core.guardian.eligibleLocalHistoryReview

internal enum class LocalHistoryScope { ALL, SERVICES, CONVERSATIONS }

internal data class LocalHistoryTargets(val ids: Set<String>, val cached: Int)

internal fun localHistoryTargets(
    entries: List<WhatsUpConversationEntry>, scope: LocalHistoryScope, selected: Set<String>,
): LocalHistoryTargets {
    val rows = entries.asSequence().filter { entry ->
        when (scope) {
            LocalHistoryScope.ALL -> true
            LocalHistoryScope.SERVICES -> entry.captureAccount?.let { it in selected } == true
            LocalHistoryScope.CONVERSATIONS -> entry.stableId in selected
        }
    }.flatMap { it.messages.asSequence() }
        .filter(::eligibleLocalHistoryReview)
        .distinctBy { it.id }.toList()
    return LocalHistoryTargets(rows.mapTo(linkedSetOf()) { it.id },
        rows.count { it.localHistoryPatterns != null })
}

@Composable
internal fun WhatsUpHistoryReviewWizard(
    entries: List<WhatsUpConversationEntry>,
    canReview: () -> Boolean,
    reviewBatch: suspend (Set<String>, () -> Boolean) -> LocalHistoryReviewBatch?,
    onBack: () -> Unit,
) {
    val jobScope = rememberCoroutineScope()
    var selectedScope by remember { mutableStateOf(LocalHistoryScope.ALL) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var confirmed by remember { mutableStateOf(false) }
    var currentRun by remember { mutableStateOf<AtomicBoolean?>(null) }
    var queue by remember { mutableStateOf(emptyList<String>()) }
    var total by remember { mutableIntStateOf(0) }
    var saved by remember { mutableIntStateOf(0) }
    var reused by remember { mutableIntStateOf(0) }
    var unavailable by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    val targets = remember(entries, selectedScope, selected) { localHistoryTargets(entries, selectedScope, selected) }
    val running = currentRun != null
    val latestCanReview by rememberUpdatedState(canReview)
    val latestBatch by rememberUpdatedState(reviewBatch)
    DisposableEffect(Unit) { onDispose { currentRun?.set(false) } }
    BackHandler {
        currentRun?.set(false)
        onBack()
    }

    fun startOrResume() {
        if (!confirmed || currentRun != null || !latestCanReview()) return
        if (queue.isEmpty()) {
            queue = targets.ids.toList()
            total = queue.size
            saved = 0
            reused = 0
            unavailable = 0
        }
        if (queue.isEmpty()) return
        val run = AtomicBoolean(true)
        currentRun = run
        status = null
        jobScope.launch {
            try {
                while (queue.isNotEmpty() && run.get() && latestCanReview()) {
                    val ids = queue.take(32).toSet()
                    val result = latestBatch(ids) { run.get() && latestCanReview() }
                    if (result == null) {
                        status = if (!run.get()) "Paused. Completed results are retained."
                            else "Could not complete this batch. Retry when access is available."
                        break
                    }
                    saved += result.saved
                    reused += result.reused
                    unavailable += result.unavailable
                    queue = queue.drop(ids.size)
                }
                if (queue.isEmpty()) status = "Local review finished."
                else if (status == null) status = "Paused. Completed results are retained."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                status = "Could not complete this batch. Retry when access is available."
            } finally {
                run.set(false)
                currentRun = null
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp).testTag("whats-up-history-wizard"),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Message Intelligence", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = { currentRun?.set(false); onBack() }) { Text("Back") }
        }
        Text("Historical review · On this device", style = MaterialTheme.typography.titleMedium)
        Text("Review readable captured messages without sending them anywhere. This detects limited wording cues, not a diagnosis. Protected, concealed, paused or unavailable messages are excluded.")
        Text("Automatic OpenAI analysis is not enabled by this wizard.", color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (queue.isEmpty() && !running) {
                items(LocalHistoryScope.entries) { scope ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selectedScope == scope, onClick = {
                            selectedScope = scope
                            selected = emptySet()
                            confirmed = false
                            status = null
                            total = 0
                        })
                        Text(when (scope) {
                            LocalHistoryScope.ALL -> "All eligible captured history"
                            LocalHistoryScope.SERVICES -> "Specific messaging services"
                            LocalHistoryScope.CONVERSATIONS -> "Specific conversations"
                        })
                    }
                }
                if (selectedScope == LocalHistoryScope.SERVICES) {
                    items(entries.mapNotNull { it.captureAccount }.distinct()) { account ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(account in selected, onCheckedChange = { checked ->
                                selected = if (checked) selected + account else selected - account
                                confirmed = false
                            })
                            Text(when (account) {
                                "MAIN_WHATSAPP" -> "WhatsApp"
                                "DUAL_MESSENGER" -> "WhatsApp FE"
                                "MESSENGER" -> "Messenger"
                                else -> account
                            })
                        }
                    }
                } else if (selectedScope == LocalHistoryScope.CONVERSATIONS) {
                    items(entries, key = { it.stableId }) { entry ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(entry.stableId in selected, onCheckedChange = { checked ->
                                selected = if (checked) selected + entry.stableId else selected - entry.stableId
                                confirmed = false
                            })
                            Text(entry.title)
                        }
                    }
                }
                item {
                    Text("${targets.ids.size} eligible messages · ${targets.cached} already reviewed",
                        Modifier.testTag("whats-up-history-count"), style = MaterialTheme.typography.titleSmall)
                }
            }
            if (total > 0) item {
                val processed = saved + reused + unavailable
                Text("$processed of $total checked", Modifier.testTag("whats-up-history-progress"))
                LinearProgressIndicator(progress = { processed.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                Text("$saved reviewed · $reused reused · $unavailable unavailable")
            }
            status?.let { message -> item { Text(message, Modifier.testTag("whats-up-history-status")) } }
        }
        if (queue.isEmpty() && !running) Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(confirmed, onCheckedChange = { confirmed = it }, modifier = Modifier.testTag("whats-up-history-consent"))
            Text("Review these captures locally and retain the result in the encrypted message archive.")
        }
        if (running) OutlinedButton(onClick = { currentRun?.set(false) }, modifier = Modifier.fillMaxWidth().testTag("whats-up-history-pause")) {
            Text("Pause")
        } else {
            Button(onClick = ::startOrResume, enabled = confirmed && (queue.isNotEmpty() || targets.ids.isNotEmpty()) && canReview(),
                modifier = Modifier.fillMaxWidth().testTag("whats-up-history-start")) {
                Text(if (queue.isNotEmpty()) "Resume local review" else "Start local review")
            }
            if (queue.isNotEmpty()) TextButton(onClick = {
                queue = emptyList()
                total = 0
                confirmed = false
                status = null
            }) { Text("Choose another scope") }
        }
        Text("No AI API charges. Saved reviews are reused after reopening this wizard; this is not a cloud analysis history.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
