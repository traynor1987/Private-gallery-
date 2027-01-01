package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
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
import uk.co.traynor.privategallery.core.companion.CompanionReminderDraft

/** Inline (not a new window), ephemeral and owner requested. A suggestion confers no authority. */
@Composable
internal fun CompanionReminderReview(
    canReview: () -> Boolean,
    prepare: suspend () -> CompanionMessageReminderPolicy.Suggestion?,
    openApproved: suspend (String) -> Boolean,
    automaticOffer: Boolean = false,
    automaticAllowed: () -> Boolean = { false },
    prepareAutomatic: (suspend () -> CompanionMessageReminderPolicy.Suggestion?)? = null,
    openAutomatic: (suspend (String) -> Boolean)? = null,
    recheckAutomatic: (suspend () -> Boolean)? = null,
    // Only a caller's explicit exact-source 'Review locally' tap may request this.
    initialExplicitReview: Boolean = false,
    scheduleApproved: (suspend (String, CompanionReminderDraft, Boolean) -> Boolean)? = null,
    // Display-only intent from the existing encrypted local record; the current exact-source
    // authorisation and explicit confirmation below still control reminder creation.
    shoppingCue: Boolean = false,
) {
    val currentAllowed by rememberUpdatedState(canReview)
    val currentPrepare by rememberUpdatedState(prepare)
    val currentOpen by rememberUpdatedState(openApproved)
    val currentSchedule by rememberUpdatedState(scheduleApproved)
    val currentAutoAllowed by rememberUpdatedState(automaticAllowed)
    val currentAutoPrepare by rememberUpdatedState(prepareAutomatic)
    val currentAutoOpen by rememberUpdatedState(openAutomatic)
    val currentAutoRecheck by rememberUpdatedState(recheckAutomatic)
    val currentAutoOffer by rememberUpdatedState(automaticOffer)
    val scope = rememberCoroutineScope()
    var suggestion by remember { mutableStateOf<CompanionMessageReminderPolicy.Suggestion?>(null) }
    var busy by remember { mutableStateOf(false) }
    var request by remember { mutableStateOf<Job?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableLongStateOf(0L) }
    var automaticOrigin by remember { mutableStateOf(false) }
    fun liveAllowed(): Boolean = currentAllowed() && (!automaticOrigin || (currentAutoOffer && currentAutoAllowed()))
    suspend fun sourceStillAllowed(): Boolean {
        if (!automaticOrigin || !liveAllowed()) return false
        val check = currentAutoRecheck ?: return false
        val allowed = try { check() } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (_: Exception) { false }
        return allowed && liveAllowed()
    }
    fun retire() {
        revision++
        request?.cancel()
        request = null
        suggestion = null
        status = null
        busy = false
        automaticOrigin = false
    }
    fun startReview(automatic: Boolean) {
        if (!currentAllowed() || busy || suggestion != null ||
            (automatic && (!currentAutoOffer || !currentAutoAllowed() || currentAutoPrepare == null || currentAutoRecheck == null))) return
        automaticOrigin = automatic
        busy = true
        status = null
        val started = ++revision
        request = scope.launch {
            try {
                val result = if (automatic) currentAutoPrepare?.invoke() else currentPrepare()
                if (started != revision || !liveAllowed()) return@launch
                if (automatic && result != null && !sourceStillAllowed()) return@launch
                if (started == revision && liveAllowed()) {
                    suggestion = result
                    status = if (result == null && !automatic) "No clear reminder suggestion from this message." else null
                }
            } finally { if (started == revision) busy = false }
        }
    }
    DisposableEffect(Unit) { onDispose { revision++; request?.cancel() } }
    // Retire a displayed excerpt as soon as live authority or visibility is withdrawn.
    LaunchedEffect(suggestion, busy) {
        while (suggestion != null || busy) {
            if (!liveAllowed()) {
                retire()
                break
            }
            delay(250)
        }
    }
    // The visible suggestion is derived from a live per-source grant, not just the global
    // toggle. The host suspends for read-only archive metadata and current consent on IO.
    LaunchedEffect(suggestion, automaticOrigin) {
        val shown = suggestion ?: return@LaunchedEffect
        if (!automaticOrigin) return@LaunchedEffect
        while (suggestion === shown && automaticOrigin) {
            if (!sourceStillAllowed()) {
                if (suggestion === shown && automaticOrigin) retire()
                break
            }
            delay(750)
        }
    }
    val allowedNow = canReview()
    LaunchedEffect(allowedNow) {
        if (!allowedNow) retire()
    }
    // One-shot per composed exact source. Selection alone still performs no read,
    // and revocation never restarts the request when access becomes available again.
    LaunchedEffect(initialExplicitReview) {
        if (initialExplicitReview && currentAllowed()) startReview(false)
    }
    val autoNow = allowedNow && automaticOffer && automaticAllowed()
    LaunchedEffect(autoNow) {
        if (autoNow) startReview(true)
        else if (automaticOrigin) retire()
    }
    if (!allowedNow) return
    val shown = suggestion.takeIf { !automaticOrigin || autoNow }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (shown == null) {
            if (shoppingCue) Text("Nova suggestion · Shopping reminder",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("companion-shopping-reminder-cue"))
            TextButton(enabled = !busy, onClick = {
                startReview(false)
            }, modifier = Modifier.testTag("companion-review-reminder")) { Text(if (scheduleApproved != null) "Create reminder" else "Suggest reminder") }
        } else {
            if (scheduleApproved != null) {
                // Explicitly editable proposal, not a saved task. Schedule transfer still
                // uses the one-use authenticated Primary route; exact source is re-read.
                key(shown) {
                    val draft = remember(shown) { CompanionReminderDraft.fromSelectedSuggestion(shown) }
                    var title by remember { mutableStateOf(draft.title) }
                    var date by remember { mutableStateOf(draft.date?.toString().orEmpty()) }
                    var time by remember { mutableStateOf(draft.time?.toString().orEmpty()) }
                    Text("Confirm reminder", style = MaterialTheme.typography.labelLarge)
                    Text(shown.excerpt(), Modifier.testTag("companion-reminder-excerpt"), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(title, { title = it.take(200) }, singleLine = true, enabled = !busy,
                        label = { Text("Title") }, modifier = Modifier.fillMaxWidth().testTag("companion-message-reminder-title"))
                    OutlinedTextField(date, { date = it.take(10) }, singleLine = true, enabled = !busy,
                        label = { Text("Date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth().testTag("companion-message-reminder-date"))
                    OutlinedTextField(time, { time = it.take(5) }, singleLine = true, enabled = !busy,
                        label = { Text("Time (HH:MM)") }, modifier = Modifier.fillMaxWidth().testTag("companion-message-reminder-time"))
                    val exact = CompanionReminderDraft.confirmed(title, date, time)
                    Text("Nothing saved yet. Nova Space must authenticate before saving the scheduled reminder.", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(enabled = !busy && exact != null, onClick = {
                        val confirmed = CompanionReminderDraft.confirmed(title, date, time) ?: return@OutlinedButton
                        if (!liveAllowed() || busy || suggestion !== shown) return@OutlinedButton
                        val fromAutomatic = automaticOrigin
                        busy = true
                        val started = ++revision
                        request = scope.launch {
                            try {
                                val opened = currentSchedule?.invoke(shown.excerpt(), confirmed, fromAutomatic) == true
                                if (started == revision && liveAllowed()) {
                                    if (opened) suggestion = null else status = "Source or access changed. Nothing saved; review again."
                                }
                            } finally { if (started == revision) busy = false }
                        }
                    }, modifier = Modifier.testTag("companion-open-approved-reminder")) { Text("Confirm & unlock to save") }
                }
            } else {
            Text(if (automaticOrigin) "Nova Companion found a possible reminder" else "Possible reminder", style = MaterialTheme.typography.labelLarge)
            Text(shown.excerpt(), Modifier.testTag("companion-reminder-excerpt"))
            Text("Nothing has been saved. Transfer only this title to Nova Space, authenticate again, then choose a time and review the keep-until-completed reminder option.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedButton(enabled = !busy, onClick = {
                if (!liveAllowed() || busy || suggestion !== shown) return@OutlinedButton
                val fromAutomatic = automaticOrigin
                busy = true
                val started = ++revision
                request = scope.launch {
                    try {
                        val opened = if (fromAutomatic) currentAutoOpen?.invoke(shown.excerpt()) == true else currentOpen(shown.excerpt())
                        if (started == revision && liveAllowed()) {
                            suggestion = null
                            if (!opened) status = "The source or access changed. Review again."
                        }
                    } finally { if (started == revision) busy = false }
                }
            }, modifier = Modifier.testTag("companion-open-approved-reminder")) { Text("Review title in Nova Space") }
            }
            TextButton(enabled = !busy, onClick = { retire() }) { Text("Dismiss suggestion") }
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
