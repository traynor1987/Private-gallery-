package uk.co.traynor.privategallery.home2

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CoreWorkspaceDateField(
    value: String,
    label: String,
    enabled: Boolean,
    onChange: (String) -> Unit,
    invalid: Boolean = false,
) {
    var picking by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, { onChange(it.take(10)) }, modifier = Modifier.fillMaxWidth(),
        label = { Text("$label (YYYY-MM-DD)") }, singleLine = true, enabled = enabled, isError = invalid,
        trailingIcon = {
            IconButton(enabled = enabled, onClick = { picking = true }) {
                Icon(Icons.Default.CalendarToday, "Choose ${label.lowercase()}")
            }
        },
    )
    if (picking && enabled) {
        val initial = runCatching { LocalDate.parse(value) }.getOrNull()?.takeIf { it.year in 1..9999 }
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = initial?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
            initialDisplayMode = DisplayMode.Input, yearRange = 1..9999,
        )
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Choose ${label.lowercase()}") },
            text = { DatePicker(picker, Modifier.fillMaxWidth(), title = null, headline = null) },
            confirmButton = {
                TextButton(enabled = picker.selectedDateMillis != null, onClick = {
                    picker.selectedDateMillis?.let { millis ->
                        onChange(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString())
                    }
                    picking = false
                }) { Text("Use date") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        )
    }
}
