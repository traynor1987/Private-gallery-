package uk.co.traynor.privategallery.home2

import android.content.Context
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.companion.CompanionIncomingSignal
import uk.co.traynor.privategallery.core.companion.CompanionReminderDraft
import uk.co.traynor.privategallery.core.guardian.GuardianCapture
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore
import uk.co.traynor.privategallery.core.guardian.guardianInboxClock
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.novaos2.openNovaPrimaryPresentation

/** The generic floating signal opens a one-shot authenticated, compact reminder
 * editor. Only the opaque token travels between components, never message bodies.
 * Neither tap nor authentication alone commits a reminder. */
internal fun openCompanionIncomingReminder(context: Context, token: String, allowed: () -> Boolean): Boolean {
    if (BuildConfig.NOVAOS_TEST_EDITION || !allowed()) return false
    val app = context.applicationContext
    return openNovaPrimaryPresentation(context) { space, close, authorized ->
        CompanionIncomingReminderEditor(app, space, token, authorized, close)
    }
}

private class IncomingReminderSource(val id: String, val excerpt: String, val draft: CompanionReminderDraft)
private class IncomingReminderConfirmation(val task: NovaTask, val zone: ZoneId, val at: Long,
    val started: AtomicBoolean = AtomicBoolean(false))

@Composable
private fun CompanionIncomingReminderEditor(app: Context, space: SpaceContext, token: String,
    authorized: () -> Boolean, close: () -> Unit) {
    val liveAuthorized by rememberUpdatedState(authorized)
    val liveClose by rememberUpdatedState(close)
    var source by remember { mutableStateOf<IncomingReminderSource?>(null) }
    var confirmation by remember { mutableStateOf<IncomingReminderConfirmation?>(null) }
    var status by remember { mutableStateOf("Checking the authorised suggestion…") }
    var retired by remember { mutableStateOf(false) }
    fun current(): Boolean = !retired && runCatching {
        liveAuthorized() && space.spaceId == "primary" && companionOwnerReviewAllowed(space) &&
            CompanionIncomingSignal.allowed(app)
    }.getOrDefault(false)
    fun retire() {
        if (!retired) {
            retired = true
            source = null
            liveClose()
        }
    }
    fun exactSource(id: String): IncomingReminderSource? {
        if (!current()) return null
        val store = GuardianCaptureStore(app)
        val days = GuardianCapture.retention(app)
        fun practical() = current() && GuardianCapture.retention(app) == days &&
            store.companionIncomingReminderAvailable(id, days, guardianInboxClock(app), ::current)
        // Recheck after reading the exact allowed local suggestion; no analysis
        // request or archive mutation is ever performed by this editor.
        val suggestion = CompanionIncomingReminderAdmission.read(::current, ::practical) {
            store.companionNotificationReviewSuggestion(id, days, guardianInboxClock(app), ::current)
        } ?: return null
        return IncomingReminderSource(id, suggestion.excerpt(), CompanionReminderDraft.fromSelectedSuggestion(suggestion))
    }
    LaunchedEffect(space, token) {
        val id = CompanionIncomingSignal.claimReview(app, token, current())
        val admitted = id?.let { withContext(Dispatchers.IO) { runCatching { exactSource(it) }.getOrNull() } }
        if (!current()) { retire(); return@LaunchedEffect }
        source = admitted
        if (admitted == null) status = "This reminder suggestion is no longer available or could not be safely reviewed."
        while (current() && confirmation == null) {
            delay(1000)
            val original = source
            if (original != null && confirmation == null) {
                val refreshed = withContext(Dispatchers.IO) { runCatching { exactSource(original.id) }.getOrNull() }
                if (confirmation == null && (refreshed == null || refreshed.excerpt != original.excerpt)) {
                    source = null
                    status = "The message or its protection changed. Nothing was saved."
                }
            }
        }
    }
    LaunchedEffect(space, token, confirmation) {
        while (current()) delay(200)
        retire()
    }
    if (!current()) return
    val confirmed = confirmation
    if (confirmed != null) {
        val original = source ?: return
        CompanionScheduledReminderReceipt(space, confirmed.task, confirmed.zone, confirmed.at, confirmed.started,
            ::current, ::retire, sourceCurrent = {
                exactSource(original.id)?.excerpt == original.excerpt
            })
        return
    }
    BackHandler { retire() }
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
        Surface(Modifier.align(Alignment.BottomCenter).widthIn(max = 620.dp).fillMaxWidth()
            .heightIn(max = maxHeight).testTag("companion-incoming-reminder"),
            color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline), shadowElevation = 10.dp) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Nova Companion", style = MaterialTheme.typography.titleLarge)
                Text("Authenticated Nova Space · Private reminder suggestion",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                val suggestion = source
                if (suggestion == null) {
                    Text(status, modifier = Modifier.testTag("companion-incoming-reminder-status"))
                    TextButton(onClick = ::retire) { Text("Back to Companion") }
                } else key(suggestion) {
                    var title by remember { mutableStateOf(suggestion.draft.title) }
                    var date by remember { mutableStateOf(suggestion.draft.date?.toString().orEmpty()) }
                    var time by remember { mutableStateOf(suggestion.draft.time?.toString().orEmpty()) }
                    Text("Confirm an editable reminder. No message is sent, revealed or marked read.")
                    OutlinedTextField(title, { if (current()) title = it.take(200) }, label = { Text("Title") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().testTag("companion-reminder-title"))
                    OutlinedTextField(date, { if (current()) date = it.take(10) }, label = { Text("Date (YYYY-MM-DD)") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().testTag("companion-reminder-date"))
                    OutlinedTextField(time, { if (current()) time = it.take(5) }, label = { Text("Time (HH:MM)") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().testTag("companion-reminder-time"))
                    val valid = CompanionReminderDraft.confirmed(title, date, time)
                    if (valid == null) Text("Choose an unambiguous future date and time.")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = valid != null && current(), onClick = {
                            if (!current() || confirmation != null || source !== suggestion) return@Button
                            val zone = ZoneId.systemDefault()
                            val exact = CompanionReminderDraft.confirmed(title, date, time, zone = zone) ?: return@Button
                            confirmation = IncomingReminderConfirmation(NovaTask(UUID.randomUUID().toString(), exact.title,
                                due = exact.date, remindAt = exact.time, persistentReminder = true), zone, SystemClock.elapsedRealtime())
                        }, modifier = Modifier.weight(1f).testTag("companion-confirm-reminder")) { Text("Add reminder") }
                        OutlinedButton(onClick = ::retire) { Text("Dismiss") }
                    }
                }
            }
        }
    }
}
