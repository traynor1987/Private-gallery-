package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal data class LauncherWidgetChoice(val id: String, val label: String)

@Composable
internal fun LauncherWidgetStudio(
    page: LauncherHomePage,
    choices: List<LauncherWidgetChoice>,
    sizes: (LauncherWidgetChoice) -> List<LauncherCellSpan>,
    preview: (LauncherWidgetChoice) -> ImageBitmap?,
    onBack: () -> Unit,
    onPlace: (LauncherWidgetChoice, LauncherCellSpan, LauncherCell) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selection by remember(choices) { mutableStateOf(choices.firstOrNull()) }
    val selected = selection
    val options = selected?.let(sizes).orEmpty()
    val previewImage = remember(selected) { selected?.let(preview) }
    var selectedSpan by remember(selected) { mutableStateOf<LauncherCellSpan?>(null) }
    val span = selectedSpan?.takeIf { it in options } ?: options.firstOrNull()
    var anchor by remember(selected, span) { mutableStateOf<LauncherCell?>(null) }
    val occupied = page.occupied()
    val destination = span?.let { footprint ->
        anchor?.takeIf { page.grid.canPlace(it.rect(footprint), occupied) }
            ?: page.grid.firstVacancy(footprint, occupied)?.cell
    }
    LauncherPanel("Widget Studio", onBack) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("launcher-widget-studio"),
            verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
            item {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Find a widget") }, singleLine = true)
            }
            if (selected != null) item {
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Widgets, null, Modifier.size(20.dp))
                            Text(selected.label, Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text("Preview", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        }
                        if (previewImage != null) Image(previewImage, "Provider preview", Modifier.fillMaxWidth().height(78.dp),
                            contentScale = ContentScale.Fit)
                        if (span == null) Text("This widget has no supported size for this display.")
                        else {
                            Text("Grid size", style = MaterialTheme.typography.labelLarge)
                            LauncherWidgetSizeChoices(options, span) { selectedSpan = it }
                            WidgetTargetGrid(page.grid, occupied, span, destination, onSelect = { anchor = it })
                            if (destination == null) Text("This size needs more free space on this page.")
                        }
                    }
                }
            }
            val matches = choices.filter { it.label.contains(query.trim(), ignoreCase = true) ||
                it.id.substringBefore('/').contains(query.trim(), ignoreCase = true) }
            if (matches.isEmpty()) item { Text("No matching widgets") }
            items(matches, key = LauncherWidgetChoice::id) { choice ->
                OutlinedCard(onClick = { selection = choice }, modifier = Modifier.fillMaxWidth()) {
                    ListItem(headlineContent = { Text(choice.label) }, supportingContent = { Text(choice.id.substringBefore('/')) },
                        leadingContent = { Icon(Icons.Default.Widgets, null) })
                }
            }
        }
        Button(onClick = { if (selected != null && span != null && destination != null) onPlace(selected, span, destination) },
            enabled = selected != null && span != null && destination != null,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("launcher-widget-place")) {
            Text("Place widget")
        }
    }
}

@Composable
internal fun LauncherWidgetPlacementDialog(
    state: NovaLauncherState,
    widget: LauncherWidget,
    page: Int,
    options: List<LauncherCellSpan>,
    onDismiss: () -> Unit,
    onApply: (NovaLauncherState) -> Unit,
) {
    val current = state.homePage(widget.wide, widget.page).widgets[widget.id]
    var span by remember(widget, options) { mutableStateOf(current?.span?.takeIf { it in options } ?: options.firstOrNull()) }
    val selected = span
    val target = state.homePage(widget.wide, page)
    val occupied = target.occupied(exceptWidget = widget.id)
    var cell by remember(widget, page, selected) { mutableStateOf(current?.cell?.takeIf { widget.page == page }) }
    val anchor = selected?.let { size ->
        cell?.takeIf { target.grid.canPlace(it.rect(size), occupied) } ?: target.grid.firstVacancy(size, occupied)?.cell
    }
    val next = if (selected == null || anchor == null) null else state.placeWidget(widget, page, selected, anchor)
    GuardianAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move or resize widget") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Page ${page + 1}")
                if (selected == null) Text("This widget is unavailable.") else {
                    LauncherWidgetSizeChoices(options, selected) { span = it }
                    WidgetTargetGrid(target.grid, occupied, selected, anchor) { cell = it }
                    if (anchor == null) Text("This size needs more free space on this page.")
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (next != null) onApply(next) }, enabled = next != null) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LauncherWidgetSizeChoices(options: List<LauncherCellSpan>, span: LauncherCellSpan, onSize: (LauncherCellSpan) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { size ->
            FilterChip(selected = size == span, onClick = { onSize(size) },
                label = { Text("${size.columns} × ${size.rows}") })
        }
    }
}

@Composable
private fun WidgetTargetGrid(
    grid: LauncherCellGrid,
    occupied: List<LauncherCellRect>,
    span: LauncherCellSpan,
    destination: LauncherCell?,
    onSelect: (LauncherCell) -> Unit,
) {
    val preview = destination?.rect(span)
    val colors = MaterialTheme.colorScheme
    val rows = maxOf(minOf(grid.rows, 6), (preview?.row ?: 0) + span.rows)
    val firstRow = (destination?.row ?: 0).coerceAtMost(rows - minOf(rows, 6)).coerceAtLeast(0)
    Column(Modifier.fillMaxWidth().background(colors.surfaceContainerLow, RoundedCornerShape(8.dp)).padding(4.dp)) {
        for (row in firstRow until minOf(grid.rows, firstRow + 6)) Row(Modifier.fillMaxWidth()) {
            for (column in 0 until grid.columns) {
                val cell = LauncherCell(column, row)
                val unit = cell.rect()
                val available = grid.canPlace(cell.rect(span), occupied)
                val background = when {
                    preview?.overlaps(unit) == true -> colors.primaryContainer
                    occupied.any(unit::overlaps) -> colors.surfaceVariant
                    else -> colors.surfaceContainerLow
                }
                Box(Modifier.weight(1f).height(26.dp).padding(1.dp)
                    .background(background, RoundedCornerShape(4.dp))
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(4.dp))
                    .clickable(enabled = available, role = Role.Button, onClick = { onSelect(cell) })
                    .semantics { contentDescription = "Column ${column + 1}, row ${row + 1}" })
            }
        }
    }
}
