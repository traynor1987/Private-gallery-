package uk.co.traynor.privategallery.home2

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** Compact calendar and 24-hour clock controls. Editing is local until explicit confirmation. */
@Composable
internal fun CoreWorkspaceDateField(
    value: String,
    label: String,
    enabled: Boolean,
    onChange: (String) -> Unit,
    invalid: Boolean = false,
) {
    var picking by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (!enabled) picking = false }
    OutlinedTextField(
        value, { onChange(it.take(10)) }, modifier = Modifier.fillMaxWidth(),
        label = { Text("$label (YYYY-MM-DD)") }, singleLine = true, enabled = enabled, isError = invalid,
        trailingIcon = {
            IconButton(enabled = enabled, onClick = { picking = true }, modifier = Modifier.testTag("workspace-date-open")) {
                Icon(Icons.Default.CalendarToday, "Choose ${label.lowercase()}")
            }
        },
    )
    if (picking && enabled) {
        val initial = remember(value) { runCatching { LocalDate.parse(value) }.getOrNull()?.takeIf { it.year in 1..9999 } }
        var date by remember(value) { mutableStateOf(initial) }
        var month by remember(value) { mutableStateOf(YearMonth.from(initial ?: LocalDate.now())) }
        val locale = Locale.getDefault()
        val firstDay = WeekFields.of(locale).firstDayOfWeek
        val leading = (month.atDay(1).dayOfWeek.value - firstDay.value + 7) % 7
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Choose ${label.lowercase()}") },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            enabled = month > YearMonth.of(1, 1),
                            onClick = { month = month.minusMonths(1) },
                            modifier = Modifier.testTag("workspace-date-previous"),
                        ) { Icon(Icons.Default.KeyboardArrowLeft, "Previous month") }
                        Text(month.format(DateTimeFormatter.ofPattern("LLL uuuu", locale)),
                            Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        IconButton(
                            enabled = month < YearMonth.of(9999, 12),
                            onClick = { month = month.plusMonths(1) },
                            modifier = Modifier.testTag("workspace-date-next"),
                        ) { Icon(Icons.Default.KeyboardArrowRight, "Next month") }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        repeat(7) { index ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Text(firstDay.plus(index.toLong()).getDisplayName(TextStyle.NARROW, locale),
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    repeat(6) { row ->
                        Row(Modifier.fillMaxWidth()) {
                            repeat(7) { column ->
                                val day = row * 7 + column - leading + 1
                                if (day !in 1..month.lengthOfMonth()) {
                                    Spacer(Modifier.weight(1f).height(40.dp))
                                } else {
                                    val cell = month.atDay(day)
                                    val chosen = date == cell
                                    Surface(
                                        modifier = Modifier.weight(1f).heightIn(min = 40.dp)
                                            .testTag("workspace-date-day-$cell")
                                            .semantics {
                                                selected = chosen
                                                contentDescription = cell.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))
                                            }.clickable { date = cell },
                                        shape = MaterialTheme.shapes.small,
                                        color = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                        contentColor = if (chosen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    ) {
                                        Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
                                            Text(day.toString(), style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = date != null, onClick = {
                    if (enabled) date?.let { onChange(it.toString()) }
                    picking = false
                }, modifier = Modifier.testTag("workspace-date-confirm")) { Text("Use date") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        )
    }
}

@Composable
internal fun CoreWorkspaceTimeField(
    value: String,
    label: String,
    enabled: Boolean,
    onChange: (String) -> Unit,
    invalid: Boolean = false,
    errorText: String? = null,
    maxLength: Int = 5,
) {
    var picking by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (!enabled) picking = false }
    OutlinedTextField(
        value, { onChange(it.take(maxLength)) }, modifier = Modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = true, enabled = enabled, isError = invalid,
        supportingText = if (invalid && errorText != null) ({ Text(errorText) }) else null,
        trailingIcon = {
            TextButton(enabled = enabled, onClick = { picking = true }, modifier = Modifier.testTag("workspace-time-open")) {
                Text("Choose")
            }
        },
    )
    if (picking && enabled) {
        val initial = remember(value) { runCatching { LocalTime.parse(value.trim()) }.getOrElse { LocalTime.now() } }
        var hour by remember(value) { mutableIntStateOf(initial.hour) }
        var minute by remember(value) { mutableIntStateOf(initial.minute) }
        var hoursOpen by remember { mutableStateOf(false) }
        var minutesOpen by remember { mutableStateOf(false) }
        fun digits(n: Int) = n.toString().padStart(2, '0')
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Choose time") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("24-hour time", style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) {
                            OutlinedButton(onClick = { hoursOpen = true }, modifier = Modifier.fillMaxWidth().testTag("workspace-time-hours")) {
                                Text("Hour ${digits(hour)}")
                            }
                            DropdownMenu(expanded = hoursOpen, onDismissRequest = { hoursOpen = false }) {
                                (0..23).forEach { candidate ->
                                    DropdownMenuItem(text = { Text(digits(candidate)) }, onClick = { hour = candidate; hoursOpen = false },
                                        modifier = Modifier.testTag("workspace-time-hour-$candidate"))
                                }
                            }
                        }
                        Box(Modifier.weight(1f)) {
                            OutlinedButton(onClick = { minutesOpen = true }, modifier = Modifier.fillMaxWidth().testTag("workspace-time-minutes")) {
                                Text("Minute ${digits(minute)}")
                            }
                            DropdownMenu(expanded = minutesOpen, onDismissRequest = { minutesOpen = false }) {
                                (0..59).forEach { candidate ->
                                    DropdownMenuItem(text = { Text(digits(candidate)) }, onClick = { minute = candidate; minutesOpen = false },
                                        modifier = Modifier.testTag("workspace-time-minute-$candidate"))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (enabled) onChange("${digits(hour)}:${digits(minute)}")
                    picking = false
                }, modifier = Modifier.testTag("workspace-time-confirm")) { Text("Use time") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        )
    }
}
