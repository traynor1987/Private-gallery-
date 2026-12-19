package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy

@Composable
internal fun LauncherAppLockDialog(
    apps: List<LauncherApp>,
    locked: Set<LauncherAppLockKey>?,
    onDismiss: () -> Unit,
    onChange: (LauncherAppLockKey, Boolean) -> Unit,
    onReset: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val matching = apps.distinctBy { LauncherAppLockKey(it.packageName, it.profileSerial) }
        .filter { it.label.contains(query.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text("App Lock") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Require Android screen lock or fingerprint each time an app opens from Nova Home.")
                if (locked == null) {
                    Text("The saved rules could not be verified. Confirm your identity to reset them.",
                        color = MaterialTheme.colorScheme.error)
                } else {
                    OutlinedTextField(query, { query = it.take(120) }, Modifier.fillMaxWidth(),
                        label = { Text("Find an app") }, singleLine = true)
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                        items(matching, key = { LauncherAppLockKey(it.packageName, it.profileSerial).stored }) { app ->
                            val key = LauncherAppLockKey(app.packageName, app.profileSerial)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(app.label)
                                    app.profileLabel?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                                }
                                Checkbox(checked = key in locked, onCheckedChange = { onChange(key, it) })
                            }
                        }
                        if (matching.isEmpty()) item { Text("No matching apps.") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = {
            if (locked == null || locked.isNotEmpty()) TextButton(onClick = onReset) { Text("Reset App Lock") }
        },
    )
}
