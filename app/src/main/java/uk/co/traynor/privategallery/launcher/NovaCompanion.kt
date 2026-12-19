package uk.co.traynor.privategallery.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.core.companion.CompanionPolicy

/** No message content, credentials, conversation data or privilege lives in this floating UI. */
@Composable
internal fun NovaCompanion(
    canNavigate: (CompanionPolicy.Destination) -> Boolean,
    onDestination: (CompanionPolicy.Destination) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    BackHandler(expanded) { expanded = false }
    Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (expanded) {
            Card(Modifier.widthIn(max = 280.dp).testTag("nova-companion-panel")) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Nova Companion", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { expanded = false }) { Text("Close") }
                    }
                    Text("Open a Nova tool. Chat and protection actions keep their existing approvals.",
                        style = MaterialTheme.typography.bodySmall)
                    val destinations = listOf(
                        "Ask Nova" to CompanionPolicy.Destination.ASK_NOVA,
                        "Guardian" to CompanionPolicy.Destination.GUARDIAN,
                        "Notes" to CompanionPolicy.Destination.NOTES,
                        "Tasks" to CompanionPolicy.Destination.TASKS,
                    )
                    destinations.forEach { (label, destination) ->
                        OutlinedButton(modifier = Modifier.fillMaxWidth(),
                            enabled = canNavigate(destination),
                            onClick = {
                                expanded = false
                                if (canNavigate(destination)) onDestination(destination)
                            }) { Text(label) }
                    }
                }
            }
        }
        FloatingActionButton(onClick = { expanded = !expanded },
            modifier = Modifier.size(56.dp).testTag("nova-companion-bubble")
                .semantics { contentDescription = if (expanded) "Close Nova Companion" else "Open Nova Companion" }) {
            Text("✦", style = MaterialTheme.typography.headlineMedium)
        }
    }
}

@Composable
internal fun NovaCompanionSetting(enabled: Boolean, available: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Nova Companion", style = MaterialTheme.typography.titleMedium)
            Text("Floating shortcut on Nova Home only. No other-app access or automatic actions.",
                style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.size(12.dp))
        Switch(checked = enabled, onCheckedChange = onChange, enabled = available,
            modifier = Modifier.testTag("nova-companion-setting").semantics { contentDescription = "Enable Nova Companion on Home" })
    }
}
