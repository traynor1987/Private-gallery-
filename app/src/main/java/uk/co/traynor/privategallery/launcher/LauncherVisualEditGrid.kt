package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.R

internal data class LauncherVisualShortcut(val index: Int, val item: LauncherItem)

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
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(9.dp)
    val rowLimit = 6
    var rowGroup by remember { mutableIntStateOf(0) }
    val first = (rowGroup * rowLimit).coerceAtMost((geometry.grid.rows - 1) / rowLimit * rowLimit)
    val last = minOf(first + rowLimit, geometry.grid.rows)
    val shortcuts = geometry.shortcuts.mapIndexed { index, rect -> rect.cell to LauncherVisualShortcut(index, items[index]) }.toMap()
    val widgetAreas = widgets.mapNotNull { widget -> geometry.widgets[widget.id]?.let { it to widget } }
        .distinctBy { (rect, _) -> rect }
    OutlinedCard(Modifier.fillMaxWidth().testTag("launcher-edit-grid")) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (row in first until last) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (column in 0 until geometry.grid.columns) {
                    val cell = LauncherCell(column, row)
                    val shortcut = shortcuts[cell]
                    val area = widgetAreas.firstOrNull { (rect, _) -> rect.overlaps(cell.rect()) }
                    val widget = area?.second
                    val widgetStart = area?.first?.let { column == it.column && row == maxOf(first, it.row) } == true
                    val isChosen = shortcut != null && chosen == shortcut
                    val hint = when {
                        shortcut != null -> shortcutLabel(shortcut.item)
                        widget != null -> widgetLabel(widget)
                        else -> "Empty column ${column + 1}, row ${row + 1}"
                    }
                    val background = when {
                        isChosen -> colors.primaryContainer
                        widget != null -> colors.secondaryContainer
                        shortcut != null -> colors.surfaceContainerHigh
                        else -> colors.surfaceContainerLow
                    }
                    Box(Modifier.weight(1f).height(46.dp).background(background, shape)
                        .border(1.dp, if (isChosen) colors.primary else colors.outlineVariant, shape)
                        .testTag(if (widget != null && widgetStart) "launcher-edit-widget-${widget.id}" else "launcher-edit-cell-$column-$row")
                        .clickable(enabled = editable && (shortcut != null || if (widget != null) chosen == null && widgetsEditable else chosen != null), role = Role.Button) {
                            when {
                                shortcut != null -> onShortcut(shortcut)
                                widget != null && chosen == null -> onWidget(widget)
                                widget == null -> onEmptyCell(cell)
                            }
                        }
                        .semantics { contentDescription = hint; selected = isChosen }, contentAlignment = Alignment.Center) {
                        when (val item = shortcut?.item) {
                            is LauncherItem.App -> {
                                val app = apps[item.component]
                                if (app == null) Icon(Icons.Default.Apps, null, Modifier.size(22.dp))
                                else LauncherArtworkIcon(app, appearance, Modifier.size(27.dp))
                            }
                            is LauncherItem.Folder, is LauncherItem.SmartFolder -> Icon(Icons.Default.Folder, null, Modifier.size(24.dp))
                            LauncherItem.Workspace -> Image(painterResource(R.drawable.nova_identity), null, Modifier.size(25.dp))
                            null -> if (widgetStart) Icon(Icons.Default.Widgets, null, Modifier.size(23.dp))
                        }
                    }
                }
            }
            if (geometry.grid.rows > rowLimit) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { rowGroup = first / rowLimit - 1 }, enabled = first > 0) {
                    Icon(Icons.Default.ExpandLess, "Previous grid rows")
                }
                Text("Rows ${first + 1}–$last", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                IconButton(onClick = { rowGroup = first / rowLimit + 1 }, enabled = last < geometry.grid.rows) {
                    Icon(Icons.Default.ExpandMore, "Next grid rows")
                }
            }
        }
    }
}
