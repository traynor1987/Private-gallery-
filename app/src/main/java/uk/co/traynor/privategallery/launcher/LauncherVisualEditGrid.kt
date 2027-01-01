package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import uk.co.traynor.privategallery.R

internal data class LauncherVisualShortcut(val index: Int, val item: LauncherItem)
private data class EditorCandidate(val rect: LauncherCellRect, val valid: Boolean)

/** Editable projection of the stored page, not another widget host. Widget content
 * stays in Home; edits are proposed here and committed through the existing
 * launcher placement APIs only after a completed gesture. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LauncherVisualEditGrid(
    geometry: LauncherHomePage,
    items: List<LauncherItem>,
    widgets: List<LauncherWidget>,
    apps: Map<String, LauncherApp>,
    appearance: LauncherAppearance,
    chosen: LauncherVisualShortcut?,
    editable: Boolean,
    widgetsEditable: Boolean,
    shortcutLabel: (LauncherItem) -> String,
    widgetLabel: (LauncherWidget) -> String,
    onShortcut: (LauncherVisualShortcut) -> Unit,
    onEmptyCell: (LauncherCell) -> Unit,
    onWidget: (LauncherWidget) -> Unit,
    onMoveShortcut: (LauncherVisualShortcut, LauncherCell) -> Unit,
    widgetSizes: (LauncherWidget) -> List<LauncherCellSpan>,
    onPlaceWidget: (LauncherWidget, LauncherCellRect) -> Unit,
    dock: List<LauncherItem>,
    showHeading: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    val rowLimit = 6
    var rowGroup by remember(geometry.grid) { mutableIntStateOf(0) }
    val first = (rowGroup * rowLimit).coerceAtMost((geometry.grid.rows - 1) / rowLimit * rowLimit)
    val last = minOf(first + rowLimit, geometry.grid.rows)
    val shortcuts = geometry.shortcuts.mapIndexedNotNull { index, rect ->
        items.getOrNull(index)?.let { rect to LauncherVisualShortcut(index, it) }
    }
    val occupied = remember(geometry) { geometry.occupied() }
    val widgetAreas = widgets.mapNotNull { widget -> geometry.widgets[widget.id]?.let { it to widget } }
        .distinctBy { (rect, _) -> rect }
    var activeWidgetId by remember(geometry, editable) { mutableStateOf<Int?>(null) }
    val activeWidget = widgets.firstOrNull { it.id == activeWidgetId }
    val sizes = remember(activeWidget, widgetsEditable) {
        if (activeWidget != null && widgetsEditable) widgetSizes(activeWidget) else emptyList()
    }
    var candidate by remember(geometry, editable) { mutableStateOf<EditorCandidate?>(null) }
    val latestMove by rememberUpdatedState(onMoveShortcut)
    val latestPlace by rememberUpdatedState(onPlaceWidget)
    val latestEditable by rememberUpdatedState(editable)

    val wallpaper = when (appearance.wallpaper) {
        LauncherWallpaper.OCEAN -> Color(0xFF19374B)
        LauncherWallpaper.PLUM -> Color(0xFF402B50)
        LauncherWallpaper.MIDNIGHT, LauncherWallpaper.DEVICE -> Color(0xFF172840)
    }
    OutlinedCard(Modifier.fillMaxWidth().testTag("launcher-edit-grid")) {
        Column(Modifier.fillMaxWidth().background(wallpaper).padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (showHeading) Box(Modifier.fillMaxWidth().height(24.dp)
                .background(Color.White.copy(alpha = .12f), shape), contentAlignment = Alignment.Center) {
                Text("Home", color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cellWidth = maxWidth / geometry.grid.columns
                val rowHeight = minOf(cellWidth * 1.12f, 66.dp)
                val cellSize = with(LocalDensity.current) { Offset(cellWidth.toPx(), rowHeight.toPx()) }
                val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                fun bounds(rect: LauncherCellRect): Modifier = Modifier
                    .offset(cellWidth * rect.column, rowHeight * (rect.row - first))
                    .size(cellWidth * rect.span.columns, rowHeight * rect.span.rows)

                fun visiblePart(rect: LauncherCellRect): LauncherCellRect? {
                    val start = maxOf(rect.row, first)
                    val end = minOf(rect.row + rect.span.rows, last)
                    return if (start < end) LauncherCellRect(rect.column, start,
                        LauncherCellSpan(rect.span.columns, end - start)) else null
                }
                Box(Modifier.fillMaxWidth().height(rowHeight * (last - first)).clipToBounds()) {
                    for (row in first until last) for (column in 0 until geometry.grid.columns) {
                        val cell = LauncherCell(column, row)
                        val rect = cell.rect()
                        if (occupied.none(rect::overlaps)) {
                            Box(bounds(rect).padding(2.dp)
                                .background(Color.White.copy(alpha = .045f), shape)
                                .border(1.dp, Color.White.copy(alpha = .15f), shape)
                                .testTag("launcher-edit-cell-$column-$row")
                                .clickable(enabled = editable && chosen != null, role = Role.Button) { onEmptyCell(cell) }
                                .semantics { contentDescription = "Empty column ${column + 1}, row ${row + 1}" })
                        }
                    }
                    shortcuts.forEach { (rect, shortcut) ->
                        if (rect.row in first until last) {
                            val isChosen = chosen == shortcut
                            val drag = if (!editable) Modifier else Modifier.pointerInput(geometry, shortcut, cellSize, rtl) {
                                var distance = Offset.Zero
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        distance = Offset.Zero
                                        activeWidgetId = null
                                        candidate = EditorCandidate(rect, true)
                                    },
                                    onDrag = { change, delta ->
                                        change.consume()
                                        distance += delta
                                        val dx = (distance.x / cellSize.x).roundToInt() * if (rtl) -1 else 1
                                        val dy = (distance.y / cellSize.y).roundToInt()
                                        val target = LauncherCellRect(rect.column + dx, rect.row + dy, rect.span)
                                        candidate = EditorCandidate(target,
                                            geometry.grid.canPlace(target, geometry.occupied(exceptShortcut = shortcut.index)))
                                    },
                                    onDragCancel = { candidate = null },
                                    onDragEnd = {
                                        val target = candidate
                                        candidate = null
                                        if (latestEditable && target?.valid == true && target.rect != rect)
                                            latestMove(shortcut, target.rect.cell)
                                    },
                                )
                            }
                            Column(bounds(rect).padding(2.dp).background(
                                if (isChosen) colors.primary.copy(alpha = .25f) else Color.Transparent, shape)
                                .border(1.dp, if (isChosen) colors.primary else Color.Transparent, shape)
                                .testTag("launcher-edit-cell-${rect.column}-${rect.row}")
                                .clickable(enabled = editable, role = Role.Button) {
                                    activeWidgetId = null
                                    onShortcut(shortcut)
                                }.then(drag)
                                .semantics { contentDescription = shortcutLabel(shortcut.item); selected = isChosen },
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                PreviewArtwork(shortcut.item, apps, appearance, Modifier.size(minOf(cellWidth, rowHeight) * .51f))
                                if (appearance.labels) Text(shortcutLabel(shortcut.item), color = Color.White,
                                    style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    widgetAreas.forEach { (rect, widget) ->
                        val part = visiblePart(rect) ?: return@forEach
                        val selectedWidget = activeWidgetId == widget.id
                        // Legacy stacked widgets share a footprint. Their individual controls
                        // remain accessible in List controls rather than silently unstacking.
                        val canDirectEdit = editable && widgetsEditable && chosen == null &&
                            widget.id !in geometry.legacyWidgetStack && part == rect
                        Box(bounds(part).padding(2.dp)
                            .background(Color.White.copy(alpha = .13f), shape)
                            .border(if (selectedWidget) 2.dp else 1.dp,
                                if (selectedWidget) colors.primary else Color.White.copy(alpha = .55f), shape)
                            .testTag("launcher-edit-widget-${widget.id}")
                            .combinedClickable(enabled = editable && widgetsEditable && chosen == null, role = Role.Button,
                                onClick = { onWidget(widget) },
                                onLongClickLabel = if (canDirectEdit) "Show resize handles" else null,
                                onLongClick = if (canDirectEdit) ({ activeWidgetId = widget.id }) else null,
                            )
                            .semantics { contentDescription = widgetLabel(widget); selected = selectedWidget },
                            contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.Widgets, null, Modifier.size(20.dp), tint = Color.White)
                                Text(widgetLabel(widget), color = Color.White, style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (selectedWidget && canDirectEdit) {
                            val handles = buildList {
                                if (rect.span in sizes) add(WidgetDrag.MOVE)
                                if (sizes.any { it.rows == rect.span.rows && it.columns != rect.span.columns })
                                    addAll(listOf(WidgetDrag.START, WidgetDrag.END))
                                if (sizes.any { it.columns == rect.span.columns && it.rows != rect.span.rows })
                                    addAll(listOf(WidgetDrag.TOP, WidgetDrag.BOTTOM))
                            }
                            val grip = 22.dp
                            val start = cellWidth * rect.column
                            val top = rowHeight * (rect.row - first)
                            val width = cellWidth * rect.span.columns
                            val height = rowHeight * rect.span.rows
                            handles.forEach { handle ->
                                val x = when (handle) {
                                    WidgetDrag.START -> start
                                    WidgetDrag.END -> start + width - grip
                                    else -> start + (width - grip) / 2
                                }
                                val y = when (handle) {
                                    WidgetDrag.TOP -> top
                                    WidgetDrag.BOTTOM -> top + height - grip
                                    else -> top + (height - grip) / 2
                                }
                                Box(Modifier.offset(x, y).size(grip).background(colors.primary, CircleShape)
                                    .border(1.dp, Color.White, CircleShape)
                                    .testTag("launcher-edit-widget-${widget.id}-${handle.name.lowercase()}")
                                    .semantics { contentDescription = handle.label }
                                    .pointerInput(geometry, rect, handle, sizes, cellSize, rtl) {
                                        var distance = Offset.Zero
                                        detectDragGestures(
                                            onDragStart = {
                                                distance = Offset.Zero
                                                candidate = EditorCandidate(rect, true)
                                            },
                                            onDrag = { change, delta ->
                                                change.consume()
                                                distance += delta
                                                val dx = (distance.x / cellSize.x).roundToInt() * if (rtl) -1 else 1
                                                val dy = (distance.y / cellSize.y).roundToInt()
                                                val target = handle.change(rect, dx, dy)
                                                candidate = target?.let { EditorCandidate(it, it.span in sizes &&
                                                    geometry.grid.canPlace(it, geometry.occupied(exceptWidget = widget.id))) }
                                            },
                                            onDragCancel = { candidate = null },
                                            onDragEnd = {
                                                val target = candidate
                                                candidate = null
                                                if (latestEditable && target?.valid == true && target.rect != rect)
                                                    latestPlace(widget, target.rect)
                                            },
                                        )
                                    }, contentAlignment = Alignment.Center) {
                                    if (handle == WidgetDrag.MOVE) Icon(Icons.Default.OpenWith, null,
                                        Modifier.size(14.dp), tint = colors.onPrimary)
                                }
                            }
                        }
                    }
                    candidate?.let { proposal ->
                        val rect = proposal.rect
                        // Avoid drawing outside the page; an invalid drop never changes state.
                        if (rect.column in 0 until geometry.grid.columns &&
                            rect.column + rect.span.columns <= geometry.grid.columns) visiblePart(rect)?.let { part ->
                            val ink = if (proposal.valid) colors.primary else colors.error
                            Box(bounds(part).padding(2.dp).background(ink.copy(alpha = .16f), shape)
                                .border(2.dp, ink, shape).testTag("launcher-edit-drop-preview"))
                        }
                    }
                }
            }
            if (appearance.dock != LauncherDock.HIDDEN && dock.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().height(44.dp).background(Color.White.copy(alpha = .12f), shape).padding(4.dp)
                    .semantics { contentDescription = "Dock preview" },
                    horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    dock.forEach { PreviewArtwork(it, apps, appearance, Modifier.size(24.dp)) }
                }
            }
            activeWidget?.let { widget ->
                TextButton(onClick = { onWidget(widget) }, enabled = editable && widgetsEditable) {
                    Text("More widget placement options", color = Color.White)
                }
            }
            if (geometry.grid.rows > rowLimit) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { rowGroup = first / rowLimit - 1 }, enabled = first > 0) {
                    Icon(Icons.Default.ExpandLess, "Previous grid rows", tint = Color.White)
                }
                Text("Rows ${first + 1}–$last", Modifier.weight(1f), color = Color.White,
                    style = MaterialTheme.typography.bodySmall)
                IconButton(onClick = { rowGroup = first / rowLimit + 1 }, enabled = last < geometry.grid.rows) {
                    Icon(Icons.Default.ExpandMore, "Next grid rows", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun PreviewArtwork(item: LauncherItem, apps: Map<String, LauncherApp>, appearance: LauncherAppearance, modifier: Modifier) {
    when (item) {
        is LauncherItem.App -> {
            val app = apps[item.component]
            if (app == null) Icon(Icons.Default.Apps, null, modifier, tint = Color.White)
            else LauncherArtworkIcon(app, appearance, modifier)
        }
        is LauncherItem.Folder, is LauncherItem.SmartFolder -> Icon(Icons.Default.Folder, null, modifier, tint = Color(0xFF9FE3FF))
        LauncherItem.Workspace -> Image(painterResource(R.drawable.nova_identity), null, modifier)
    }
}
