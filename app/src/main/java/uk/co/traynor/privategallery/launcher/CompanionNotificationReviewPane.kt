package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay
import uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicy
import uk.co.traynor.privategallery.core.guardian.GuardianInboxRow

/** Exact owner-selected notification review. The pane receives metadata and a derived title,
 * never the notification body; no list or title appears while Guardian authentication is absent.
 */
@Composable
internal fun CompanionNotificationReviewPane(
    authenticated: Boolean,
    canReview: () -> Boolean,
    unlock: () -> Unit,
    close: () -> Unit,
    sourceLabel: (GuardianInboxRow) -> String,
    load: suspend () -> List<GuardianInboxRow>,
    prepare: suspend (GuardianInboxRow, () -> Boolean) -> CompanionMessageReminderPolicy.Suggestion?,
    open: (CompanionMessageReminderPolicy.Suggestion, () -> Boolean) -> Boolean,
) {
    val currentAllowed by rememberUpdatedState(canReview)
    val currentLoad by rememberUpdatedState(load)
    val currentPrepare by rememberUpdatedState(prepare)
    val currentOpen by rememberUpdatedState(open)
    var rows by remember { mutableStateOf<List<GuardianInboxRow>>(emptyList()) }
    var selected by remember { mutableStateOf<String?>(null) }
    var active by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf(false) }
    LaunchedEffect(authenticated) {
        while (authenticated) {
            if (!currentAllowed()) {
                rows = emptyList(); selected = null; active = false; checked = false
                delay(250)
                continue
            }
            active = true
            val result = currentLoad()
            if (currentAllowed()) {
                rows = result
                if (selected != null && result.none { it.id == selected }) selected = null
                checked = true
            } else {
                rows = emptyList(); selected = null; active = false; checked = false
            }
            delay(1_000)
        }
        rows = emptyList(); selected = null; active = false; checked = false
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Message reminders", style = MaterialTheme.typography.headlineMedium)
        TextButton(onClick = close) { Text("Close") }
        if (!authenticated) {
            Text("Unlock Guardian to inspect an eligible captured notification. No message previews appear here.")
            Button(onClick = unlock, modifier = Modifier.testTag("companion-notification-unlock")) { Text("Unlock Guardian") }
        } else if (active && currentAllowed()) {
            Text("Select one eligible notification to inspect locally for a possible reminder. Only a proposed task title is shown.")
            val date = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
            val row = rows.singleOrNull { it.id == selected }
            if (row == null) {
                if (checked && rows.isEmpty()) Text("No currently eligible notifications.")
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(rows, key = { it.id }) { item ->
                        OutlinedButton(onClick = {
                            if (currentAllowed() && rows.any { it.id == item.id }) selected = item.id
                        }, modifier = Modifier.fillMaxWidth().testTag("companion-notification-select")) {
                            Text("${sourceLabel(item)} · ${date.format(Date(item.arrivedAt))}")
                        }
                    }
                }
            } else key(row.id) {
                fun stillSelected(): Boolean = currentAllowed() && selected == row.id && rows.any { it.id == row.id }
                Text("${sourceLabel(row)} · ${date.format(Date(row.arrivedAt))}")
                CompanionReminderReview(
                    canReview = ::stillSelected,
                    prepare = { currentPrepare(row, ::stillSelected) },
                    openApproved = { excerpt ->
                        val fresh = currentPrepare(row, ::stillSelected)
                        fresh != null && fresh.excerpt() == excerpt && stillSelected() &&
                            currentOpen(fresh, ::stillSelected)
                    },
                )
                TextButton(onClick = { selected = null }) { Text("Choose another notification") }
            }
        } else Text("Message reminder review is unavailable under current protection or capture settings.")
    }
}
