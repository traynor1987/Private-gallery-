package uk.co.traynor.privategallery.home2

import android.text.format.DateFormat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Keep the original direct ISO input as an accessible alternative. The dialog uses a compact
 * single-column stepper, never a seven-column month grid, and owns only an in-memory draft.
 */
@Composable
internal fun CoreWorkspaceDateField(
    value: String,
    label: String,
    enabled: Boolean,
    onChange: (String) -> Unit,
    invalid: Boolean = false,
) {
    var picking by remember(value, enabled) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value, { onChange(it.take(10)) }, modifier = Modifier.fillMaxWidth(),
        label = { Text("$label (YYYY-MM-DD)") }, singleLine = true, enabled = enabled, isError = invalid,
        trailingIcon = {
            IconButton(enabled = enabled, onClick = { focus.clearFocus(); keyboard?.hide(); picking = true }) {
                Icon(Icons.Default.CalendarToday, "Choose ${label.lowercase(Locale.getDefault())}")
            }
        },
    )
    if (picking && enabled) {
        // Not rememberSaveable: private unsaved editor text must not enter saved instance state.
        val today = LocalDate.now()
        var draft by remember(value) { mutableStateOf(WorkspaceDateTimePolicy.initialDate(value, today)) }
        val locale = Locale.getDefault()
        val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Choose ${label.lowercase(locale)}") },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(draft.format(formatter), style = MaterialTheme.typography.titleMedium)
                    WorkspaceDateTimePolicy.DatePart.values().forEach { part ->
                        val partLabel = when (part) {
                            WorkspaceDateTimePolicy.DatePart.YEAR -> "Year"
                            WorkspaceDateTimePolicy.DatePart.MONTH -> "Month"
                            WorkspaceDateTimePolicy.DatePart.DAY -> "Day"
                        }
                        val partValue = when (part) {
                            WorkspaceDateTimePolicy.DatePart.YEAR -> draft.format(DateTimeFormatter.ofPattern("uuuu", locale))
                            WorkspaceDateTimePolicy.DatePart.MONTH -> draft.format(DateTimeFormatter.ofPattern("LLLL", locale))
                            WorkspaceDateTimePolicy.DatePart.DAY -> draft.format(DateTimeFormatter.ofPattern("d", locale))
                        }
                        val previous = WorkspaceDateTimePolicy.stepDate(draft, part, -1)
                        val next = WorkspaceDateTimePolicy.stepDate(draft, part, 1)
                        WorkspacePickerStepper(partLabel, partValue, previous != draft, next != draft,
                            onPrevious = { draft = previous }, onNext = { draft = next })
                    }
                    TextButton(onClick = { draft = today }) { Text("Today") }
                }
            },
            confirmButton = {
                TextButton(onClick = { onChange(draft.toString()); picking = false }) { Text("Use date") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        )
    }
}

/** Local clock picker shared by Calendar, Tasks and persistent-reminder drafts. */
@Composable
internal fun CoreWorkspaceTimeField(
    value: String,
    label: String,
    enabled: Boolean,
    onChange: (String) -> Unit,
    invalid: Boolean = false,
    maxLength: Int = 8,
    supportingText: (@Composable () -> Unit)? = null,
) {
    var picking by remember(value, enabled) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val locale = Locale.getDefault()
    val is24Hour = DateFormat.is24HourFormat(context)
    OutlinedTextField(
        value, { onChange(it.take(maxLength)) }, modifier = Modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = true, enabled = enabled, isError = invalid,
        supportingText = supportingText,
        trailingIcon = {
            IconButton(enabled = enabled, onClick = { focus.clearFocus(); keyboard?.hide(); picking = true }) {
                Icon(Icons.Default.Schedule, "Choose time")
            }
        },
    )
    if (picking && enabled) {
        var draft by remember(value) { mutableStateOf(WorkspaceDateTimePolicy.initialTime(value, LocalTime.now())) }
        val formatter = DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a", locale)
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Choose time") },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(draft.format(formatter), style = MaterialTheme.typography.titleMedium)
                    WorkspacePickerStepper("Hour", draft.format(DateTimeFormatter.ofPattern(
                        if (is24Hour) "HH" else "h a", locale)),
                        onPrevious = { draft = WorkspaceDateTimePolicy.stepTime(draft, -60) },
                        onNext = { draft = WorkspaceDateTimePolicy.stepTime(draft, 60) })
                    WorkspacePickerStepper("Minute", draft.format(DateTimeFormatter.ofPattern("mm", locale)),
                        onPrevious = { draft = WorkspaceDateTimePolicy.stepTime(draft, -1) },
                        onNext = { draft = WorkspaceDateTimePolicy.stepTime(draft, 1) })
                    WorkspacePickerStepper("Five minutes", draft.format(formatter),
                        onPrevious = { draft = WorkspaceDateTimePolicy.stepTime(draft, -5) },
                        onNext = { draft = WorkspaceDateTimePolicy.stepTime(draft, 5) })
                    if (!is24Hour) {
                        TextButton(onClick = { draft = WorkspaceDateTimePolicy.stepTime(draft, 720) }) {
                            Text("Switch AM/PM")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onChange(draft.toString()); picking = false }) { Text("Use time") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        )
    }
}

/** Two minimum 48dp controls around a wrapping value; no fixed-width grid or dial. */
@Composable
private fun WorkspacePickerStepper(
    label: String,
    value: String,
    canDecrease: Boolean = true,
    canIncrease: Boolean = true,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Text(label, style = MaterialTheme.typography.labelMedium)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(enabled = canDecrease, onClick = onPrevious, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Default.Remove, "Decrease ${label.lowercase(Locale.ROOT)}")
        }
        Text(value, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge)
        IconButton(enabled = canIncrease, onClick = onNext, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Default.Add, "Increase ${label.lowercase(Locale.ROOT)}")
        }
    }
}
