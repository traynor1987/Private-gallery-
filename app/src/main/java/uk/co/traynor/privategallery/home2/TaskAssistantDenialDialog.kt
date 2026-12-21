package uk.co.traynor.privategallery.home2

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.core.permissions.CapabilityDenialStore

/** Deny-only review. Opening Tasks or this dialog never writes a decision. */
@Composable
internal fun TaskAssistantDenialDialog(space: SpaceContext, onDismiss: () -> Unit) {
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
