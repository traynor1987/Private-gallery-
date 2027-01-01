package uk.co.traynor.privategallery.launcher

import uk.co.traynor.privategallery.ui.novaPanel
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal data class LauncherWidgetChoice(val id: String, val label: String, val appLabel: String)

/** Match every term against actual provider metadata, never any widget contents. */
internal fun launcherWidgetSearch(choices: List<LauncherWidgetChoice>, query: String): List<LauncherWidgetChoice> {
    val terms = query.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
    return choices.filter { choice -> terms.all { term ->
        choice.label.contains(term, ignoreCase = true) || choice.appLabel.contains(term, ignoreCase = true) ||
            choice.id.substringBefore('/').contains(term, ignoreCase = true)
    } }
}

/** First show distinct providers; then fill the bounded gallery from the remaining matches. */
internal fun launcherWidgetPreviewChoices(matches: List<LauncherWidgetChoice>): List<LauncherWidgetChoice> =
    (matches.distinctBy { it.id.substringBefore('/') } + matches).distinctBy(LauncherWidgetChoice::id).take(4)

@Composable
internal fun LauncherWidgetStudio(
    page: LauncherHomePage,
    choices: List<LauncherWidgetChoice>,
    sizes: (LauncherWidgetChoice) -> List<LauncherCellSpan>,
    artwork: (LauncherWidgetChoice, Boolean) -> ImageBitmap?,
    onBack: () -> Unit,
    onPlace: (LauncherWidgetChoice, LauncherCellSpan, LauncherCell) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selection by remember(choices) { mutableStateOf(choices.firstOrNull()) }
    val term = query.trim()
    val matches = remember(choices, term) { launcherWidgetSearch(choices, term) }
    val previews = remember(matches) { launcherWidgetPreviewChoices(matches) }
    val listState = rememberLazyListState()
    var selectionRequest by remember { mutableIntStateOf(0) }
    fun choose(choice: LauncherWidgetChoice) { selection = choice; selectionRequest++ }
    LaunchedEffect(selectionRequest) {
        // An explicit preview or provider-row selection brings its real size/position editor into view.
        if (selectionRequest > 0 && previews.isNotEmpty() && selection?.let { it in matches } == true) listState.scrollToItem(2)
    }
    val providers = remember(matches) {
        matches.groupBy { it.id.substringBefore('/') }.toList().sortedBy { (_, widgets) ->
            widgets.first().appLabel.lowercase()
        }
    }
    var expandedProviders by remember(providers, term) {
        mutableStateOf(if (term.isNotEmpty()) providers.map { it.first }.toSet()
            else emptySet<String>())
    }
    val selected = selection?.takeIf { it in matches }
    val options = selected?.let(sizes).orEmpty()
    val previewImage by produceState<ImageBitmap?>(null, selected) {
        value = null
        value = selected?.let { withContext(Dispatchers.IO) { artwork(it, true) } }
    }
    var selectedSpan by remember(selected) { mutableStateOf<LauncherCellSpan?>(null) }
    val span = selectedSpan?.takeIf { it in options } ?: options.firstOrNull()
    var anchor by remember(selected) { mutableStateOf<LauncherCell?>(null) }
    val occupied = page.occupied()
    val destination = span?.let { footprint ->
        anchor?.takeIf { page.grid.canPlace(it.rect(footprint), occupied) }
            ?: page.grid.firstVacancy(footprint, occupied)?.cell
    }
    LauncherPanel("Widget Centre", onBack) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("launcher-widget-studio"),
            state = listState, verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
            item {
                OutlinedTextField(query, { query = it.take(100) }, Modifier.fillMaxWidth().testTag("launcher-widget-search"),
                    label = { Text("Find a widget") }, singleLine = true)
            }
            if (previews.isNotEmpty()) item("widget-previews") {
                Column(Modifier.fillMaxWidth().testTag("launcher-widget-preview-gallery"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    previews.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { choice ->
                                LauncherWidgetPreviewCard(choice, choice == selected, sizes(choice), artwork,
                                    Modifier.weight(1f), { choose(choice) })
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            if (selected != null) item("widget-placement") {
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().novaPanel().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Size and placement", style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.testTag("launcher-widget-placement-editor"))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Widgets, null, Modifier.size(20.dp))
                            Text(selected.label, Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text(selected.appLabel, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        }
                        if (previewImage != null) Image(previewImage!!, "Provider preview", Modifier.fillMaxWidth().height(78.dp),
                            contentScale = ContentScale.Fit)
                        else Text("Provider preview unavailable", style = MaterialTheme.typography.labelMedium)
                        if (span == null) Text("This widget has no supported size for this display.")
                        else {
                            Text("Grid size", style = MaterialTheme.typography.labelLarge)
                            LauncherWidgetSizeChoices(options, span) { selectedSpan = it }
                            WidgetTargetGrid(page.grid, occupied, span, destination, options,
                                onSelect = { anchor = it }, onChange = { rect -> selectedSpan = rect.span; anchor = rect.cell })
                            if (destination == null) Text("This size needs more free space on this page.")
                        }
                    }
                }
            }
            if (matches.isEmpty()) item { Text("No matching widgets") }
            if (providers.isNotEmpty()) item { Text("Widget providers", style = MaterialTheme.typography.titleMedium) }
            providers.forEach { (app, appWidgets) ->
                val expanded = app in expandedProviders
                item("provider:$app") {
                    val icon by produceState<ImageBitmap?>(null, app, appWidgets.first()) {
                        value = null
                        value = withContext(Dispatchers.IO) { artwork(appWidgets.first(), false) }
                    }
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                            expandedProviders = if (expanded) expandedProviders - app else expandedProviders + app
                        }.heightIn(min = 56.dp).padding(horizontal = 12.dp).testTag("launcher-widget-provider:$app"),
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (icon == null) Icon(Icons.Default.Widgets, null, Modifier.size(32.dp))
                            else Image(icon!!, null, Modifier.size(32.dp))
                            Text(appWidgets.first().appLabel, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text("${appWidgets.size}", style = MaterialTheme.typography.labelLarge)
                            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                if (expanded) "Collapse widgets" else "Expand widgets")
                        }
                    }
                }
                if (expanded) items(appWidgets, key = LauncherWidgetChoice::id) { choice ->
                    val thumbnail by produceState<ImageBitmap?>(null, choice) {
                        value = null
                        value = withContext(Dispatchers.IO) { artwork(choice, true) }
                    }
                    val supportedSizes = sizes(choice)
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().selectable(choice == selected, onClick = { choose(choice) }, role = Role.RadioButton)
                            .novaPanel(emphasis = choice == selected).heightIn(min = 72.dp).padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (thumbnail == null) Icon(Icons.Default.Widgets, null,
                                Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                            else Image(thumbnail!!, "Provider preview", Modifier.size(88.dp, 56.dp),
                                contentScale = ContentScale.Fit)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(choice.label, style = MaterialTheme.typography.bodyLarge)
                                Text(if (supportedSizes.isEmpty()) "Unavailable on this display" else
                                    supportedSizes.joinToString(" · ") { "${it.columns} × ${it.rows}" },
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (choice == selected) Text("Selected", style = MaterialTheme.typography.labelMedium)
                        }
                    }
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
private fun LauncherWidgetPreviewCard(
    choice: LauncherWidgetChoice,
    selected: Boolean,
    sizes: List<LauncherCellSpan>,
    artwork: (LauncherWidgetChoice, Boolean) -> ImageBitmap?,
    modifier: Modifier,
    onSelect: () -> Unit,
) {
    val thumbnail by produceState<ImageBitmap?>(null, choice) {
        value = null
        value = withContext(Dispatchers.IO) { artwork(choice, true) }
    }
    OutlinedCard(modifier) {
        Column(Modifier.fillMaxWidth().selectable(selected, onClick = onSelect, role = Role.RadioButton)
            .testTag("launcher-widget-preview:${choice.id}").novaPanel(emphasis = selected).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.fillMaxWidth().height(76.dp), contentAlignment = Alignment.Center) {
                if (thumbnail != null) Image(thumbnail!!, "Provider preview", Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit)
                else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.Widgets, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("Preview unavailable", style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(choice.label, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(choice.appLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val first = sizes.firstOrNull()
            Text(if (first == null) "Unavailable on this display" else if (sizes.size == 1) "${first.columns} × ${first.rows}"
                else "${first.columns} × ${first.rows} · ${sizes.size} sizes",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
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
    val pages = state.layout(widget.wide).pages.indices
    var requestedPage by remember(widget, page) { mutableIntStateOf(page) }
    val destinationPage = requestedPage.coerceIn(pages)
    var span by remember(widget, options) { mutableStateOf(current?.span?.takeIf { it in options } ?: options.firstOrNull()) }
    val selected = span
    val target = state.homePage(widget.wide, destinationPage)
    val occupied = target.occupied(exceptWidget = widget.id)
    var cell by remember(widget, destinationPage) {
        mutableStateOf(if (widget.page == destinationPage) current?.cell else null)
    }
    val anchor = selected?.let { size -> cell?.takeIf { target.grid.canPlace(it.rect(size), occupied) } }
    val next = if (selected == null || anchor == null) null else state.placeWidget(widget, destinationPage, selected, anchor)
    GuardianAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move or resize widget") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { requestedPage = destinationPage - 1 }, enabled = destinationPage > pages.first) { Text("Previous") }
                    Text("Page ${destinationPage + 1} of ${pages.count()}")
                    TextButton(onClick = { requestedPage = destinationPage + 1 }, enabled = destinationPage < pages.last) { Text("Next") }
                }
                if (selected == null) Text("This widget is unavailable.") else {
                    LauncherWidgetSizeChoices(options, selected) { span = it }
                    WidgetTargetGrid(target.grid, occupied, selected, anchor, options,
                        onSelect = { cell = it }, onChange = { rect -> span = rect.span; cell = rect.cell })
                    if (anchor == null) Text(
                        if (target.grid.firstVacancy(selected, occupied) == null) "This size needs more free space on this page."
                        else "Choose a free position for this widget.",
                        color = MaterialTheme.colorScheme.error,
                    )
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
    sizes: List<LauncherCellSpan>,
    onSelect: (LauncherCell) -> Unit,
    onChange: (LauncherCellRect) -> Unit,
) {
    val preview = destination?.rect(span)
    val colors = MaterialTheme.colorScheme
    val rows = maxOf(minOf(grid.rows, 6), (preview?.row ?: 0) + span.rows)
    val firstRow = (destination?.row ?: 0).coerceAtMost(rows - minOf(rows, 6)).coerceAtLeast(0)
    val lastRow = minOf(grid.rows, firstRow + 6)
    val rowHeight = 28.dp
    BoxWithConstraints(Modifier.fillMaxWidth().background(colors.surfaceContainerLow, RoundedCornerShape(8.dp)).padding(4.dp)) {
        Column {
            for (row in firstRow until lastRow) Row(Modifier.fillMaxWidth()) {
                for (column in 0 until grid.columns) {
                    val cell = LauncherCell(column, row)
                    val unit = cell.rect()
                    val available = grid.canPlace(cell.rect(span), occupied)
                    val background = when {
                        preview?.overlaps(unit) == true -> colors.primaryContainer
                        occupied.any(unit::overlaps) -> colors.surfaceVariant
                        else -> colors.surfaceContainerLow
                    }
                    Box(Modifier.weight(1f).height(rowHeight).padding(1.dp)
                        .background(background, RoundedCornerShape(4.dp))
                        .border(1.dp, colors.outlineVariant, RoundedCornerShape(4.dp))
                        .clickable(enabled = available, role = Role.Button, onClick = { onSelect(cell) })
                        .semantics { contentDescription = "Column ${column + 1}, row ${row + 1}" })
                }
            }
        }
        if (preview == null || preview.row < firstRow || preview.row + span.rows > lastRow) return@BoxWithConstraints
        val cellWidth = maxWidth / grid.columns
        val start = cellWidth * preview.column
        val top = rowHeight * (preview.row - firstRow)
        val width = cellWidth * span.columns
        val height = rowHeight * span.rows
        val rightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl
        val density = LocalDensity.current
        val cellSize = with(density) { Offset(cellWidth.toPx(), rowHeight.toPx()) }
        val latestPreview by rememberUpdatedState(preview)
        val latestChange by rememberUpdatedState(onChange)
        val latestSelect by rememberUpdatedState(onSelect)
        val handles = buildList {
            add(WidgetDrag.MOVE)
            if (sizes.any { it.rows == span.rows && it.columns != span.columns }) addAll(listOf(WidgetDrag.START, WidgetDrag.END))
            if (sizes.any { it.columns == span.columns && it.rows != span.rows }) addAll(listOf(WidgetDrag.TOP, WidgetDrag.BOTTOM))
        }
        handles.forEach { handle ->
            val horizontal = when (handle) {
                WidgetDrag.START -> start
                WidgetDrag.END -> start + width - 16.dp
                else -> start + width / 2 - 8.dp
            }
            val vertical = when (handle) {
                WidgetDrag.TOP -> top
                WidgetDrag.BOTTOM -> top + height - 16.dp
                else -> top + height / 2 - 8.dp
            }
            Box(Modifier.offset(horizontal, vertical).size(16.dp)
                .background(colors.primary, CircleShape)
                .semantics { contentDescription = handle.label }
                // A grip overlays the cell below it. Preserve taps on that cell while
                // reserving actual drags for the move and resize gesture detector.
                .pointerInput(horizontal, vertical, firstRow, grid, occupied, span, cellSize, rightToLeft) {
                    detectTapGestures { point ->
                        val x = horizontal.toPx() + if (rightToLeft) this.size.width - point.x else point.x
                        val y = vertical.toPx() + point.y
                        if (x < 0f || y < 0f) return@detectTapGestures
                        val cell = LauncherCell((x / cellSize.x).toInt(), firstRow + (y / cellSize.y).toInt())
                        if (grid.canPlace(cell.rect(span), occupied)) latestSelect(cell)
                    }
                }
                .pointerInput(handle, grid, occupied, sizes, cellSize, rightToLeft) {
                    var original = latestPreview
                    var distance = Offset.Zero
                    detectDragGestures(
                        onDragStart = { original = latestPreview; distance = Offset.Zero },
                        onDrag = { change, delta ->
                            change.consume()
                            distance += delta
                            val dx = (distance.x / cellSize.x).roundToInt() * if (rightToLeft) -1 else 1
                            val dy = (distance.y / cellSize.y).roundToInt()
                            val candidate = handle.change(original, dx, dy)
                            if (candidate != null && candidate.span in sizes && grid.canPlace(candidate, occupied)) latestChange(candidate)
                        },
                    )
                }, contentAlignment = Alignment.Center) {
                if (handle == WidgetDrag.MOVE) Icon(Icons.Default.OpenWith, null, Modifier.size(13.dp), tint = colors.onPrimary)
            }
        }
    }
}

internal enum class WidgetDrag(val label: String) {
    MOVE("Drag widget"), START("Resize from start"), END("Resize from end"), TOP("Resize from top"), BOTTOM("Resize from bottom");

    fun change(rect: LauncherCellRect, columns: Int, rows: Int): LauncherCellRect? {
        val width = rect.span.columns + when (this) { START -> -columns; END -> columns; else -> 0 }
        val height = rect.span.rows + when (this) { TOP -> -rows; BOTTOM -> rows; else -> 0 }
        if (width <= 0 || height <= 0) return null
        val x = rect.column + if (this == MOVE || this == START) columns else 0
        val y = rect.row + if (this == MOVE || this == TOP) rows else 0
        return LauncherCellRect(x, y, LauncherCellSpan(width, height))
    }
}

