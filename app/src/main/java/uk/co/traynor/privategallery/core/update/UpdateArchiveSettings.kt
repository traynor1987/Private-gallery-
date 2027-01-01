package uk.co.traynor.privategallery.core.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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

@Composable
internal fun UpdateArchiveSettings(model: NovaUpdateModel,
    onOpen: () -> Unit = {},
    trigger: (@Composable (Boolean, () -> Unit) -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    val review = model.archiveReview
    var selected by remember(review, open) { mutableStateOf(emptySet<UpdateArchive>()) }
    val available = !model.archiveBusy && !model.state.busy
    val openReview: () -> Unit = { onOpen(); open = true; model.reviewArchives() }
    if (trigger != null) trigger(available, openReview)
    else OutlinedButton(onClick = openReview, enabled = available,
        modifier = Modifier.fillMaxWidth()) { Text("Review older update packages") }
    model.archiveCleanupMessage?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("NovaOS update storage") },
        text = {
            Column(
                Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    model.archiveBusy -> Text("Checking verified update packages…")
                    review == null -> Text(model.archiveCleanupMessage ?: "Update storage is unavailable.")
                    else -> {
                        review.recovery?.let { Text("Recovery copy kept · Build ${it.version} · ${updateMegabytes(it.bytes)} MB") }
                        if (review.obsolete.isEmpty()) Text("No older update packages to remove.")
                        review.obsolete.forEach { entry ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = entry in selected,
                                    onCheckedChange = { checked ->
                                        selected = if (checked) selected + entry else selected - entry
                                    },
                                )
                                Text("Build ${entry.version} · ${updateMegabytes(entry.bytes)} MB")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { model.removeArchives(selected); open = false },
                enabled = available && selected.isNotEmpty(),
            ) { Text("Remove selected · ${updateMegabytes(selected.sumOf { it.bytes })} MB") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Close") } },
    )
}
