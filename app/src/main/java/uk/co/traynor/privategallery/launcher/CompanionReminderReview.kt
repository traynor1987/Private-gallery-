package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicy

/** Inline (not a new window), ephemeral and owner requested. A suggestion confers no authority. */
@Composable
internal fun CompanionReminderReview(
    canReview: () -> Boolean,
    prepare: suspend () -> CompanionMessageReminderPolicy.Suggestion?,
    openApproved: suspend (String) -> Boolean,
) {
    val currentAllowed by rememberUpdatedState(canReview)
    val currentPrepare by rememberUpdatedState(prepare)
    val currentOpen by rememberUpdatedState(openApproved)
    val scope = rememberCoroutineScope()
    var suggestion by remember { mutableStateOf<CompanionMessageReminderPolicy.Suggestion?>(null) }
    var busy by remember { mutableStateOf(false) }
    var request by remember { mutableStateOf<Job?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableLongStateOf(0L) }
    fun retire() {
        revision++
        request?.cancel()
        request = null
        suggestion = null
        status = null
        busy = false
    }
    DisposableEffect(Unit) { onDispose { request?.cancel() } }
    // Retire a displayed excerpt as soon as live authority or visibility is withdrawn.
    LaunchedEffect(suggestion, busy) {
        while (suggestion != null || busy) {
            if (!currentAllowed()) {
                retire()
                break
            }
            delay(750)
        }
    }
    val allowedNow = canReview()
    LaunchedEffect(allowedNow) {
        if (!allowedNow) retire()
    }
    if (!allowedNow) return
    val shown = suggestion
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (shown == null) {
            TextButton(enabled = !busy, onClick = {
                if (!currentAllowed() || busy) return@TextButton
                busy = true
                status = null
                val started = ++revision
                request = scope.launch {
                    try {
                        val result = currentPrepare()
                        if (started == revision && currentAllowed()) {
                            suggestion = result
                            status = if (result == null) "No clear reminder suggestion from this message." else null
                        }
                    } finally { if (started == revision) busy = false }
                }
            }, modifier = Modifier.testTag("companion-review-reminder")) { Text("Suggest reminder") }
        } else {
            Text("Possible reminder", style = MaterialTheme.typography.labelLarge)
            Text(shown.excerpt(), Modifier.testTag("companion-reminder-excerpt"))
            Text("Nothing has been saved. Transfer only this title to Primary Space, authenticate again, then review and choose a reminder time.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedButton(enabled = !busy, onClick = {
                if (!currentAllowed() || busy || suggestion !== shown) return@OutlinedButton
                busy = true
                val started = ++revision
                request = scope.launch {
                    try {
                        val opened = currentOpen(shown.excerpt())
                        if (started == revision && currentAllowed()) {
                            suggestion = null
                            if (!opened) status = "The source or access changed. Review again."
                        }
                    } finally { if (started == revision) busy = false }
                }
            }, modifier = Modifier.testTag("companion-open-approved-reminder")) { Text("Review title in Primary") }
            TextButton(enabled = !busy, onClick = { retire() }) { Text("Dismiss suggestion") }
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
