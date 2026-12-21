package uk.co.traynor.privategallery.novaos2

import uk.co.traynor.privategallery.ui.novaPanel
import android.content.pm.ApplicationInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.home2.Wallpaper
import uk.co.traynor.privategallery.home2.WallpaperSurface
import uk.co.traynor.privategallery.launcher.LauncherApp
import uk.co.traynor.privategallery.launcher.LauncherAppIcon
import uk.co.traynor.privategallery.launcher.LauncherBuiltIn
import uk.co.traynor.privategallery.launcher.forLauncherApp
import uk.co.traynor.privategallery.novaos2.desktop.*

@Composable
internal fun NovaDesktopHome(host: NovaSystemHost, onExit: () -> Unit) {
    NovaDesktopMode(host, desktopExit = onExit)
}

private fun workspaceShortcuts(apps: List<LauncherApp>, preset: DesktopPreset, packageName: String): List<LauncherApp> {
    val builtIns = when (preset) {
        DesktopPreset.PRODUCTIVITY -> listOf(LauncherBuiltIn.FILES, LauncherBuiltIn.NOTES, LauncherBuiltIn.TASKS, LauncherBuiltIn.CALENDAR)
        DesktopPreset.DEVELOPMENT -> listOf(LauncherBuiltIn.FILES, LauncherBuiltIn.CLIPBOARD, LauncherBuiltIn.CALCULATOR)
        DesktopPreset.GAMING -> listOf(LauncherBuiltIn.ARCADE)
    }
    val available = apps.associateBy { it.component }
    val tools = builtIns.mapNotNull { available[it.app(packageName).component] }
    val installed = when (preset) {
        DesktopPreset.PRODUCTIVITY -> apps.filter { it.category == ApplicationInfo.CATEGORY_PRODUCTIVITY }
        DesktopPreset.DEVELOPMENT -> apps.filter { app ->
            listOf("github", "termux", "androidide", "acode").any { app.packageName.contains(it, true) }
        }
        DesktopPreset.GAMING -> apps.filter { it.category == ApplicationInfo.CATEGORY_GAME }
    }
    return (tools + installed.take(8)).distinctBy { it.component }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DesktopSurface(
    host: NovaSystemHost,
    settings: DesktopSettings,
    pinnedApps: List<Pair<String, LauncherApp?>>,
    personalApps: List<LauncherApp>,
    externalDisplays: List<Pair<Int, String>>,
    busy: Boolean,
    notice: String?,
    focus: FocusRequester,
    onSave: (DesktopSettings) -> Unit,
    onOpen: (LauncherApp) -> Unit,
    onPlacement: (DesktopPlacement) -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val preset = settings.preset
    val layout = settings.current
    val apps = remember(host.apps, host.decisions) {
        host.apps.filter { host.decisions.forLauncherApp(it)?.canLaunch != false }
    }
    val pins = pinnedApps.mapNotNull { it.second }.filter { it in apps }
    val shortcuts = remember(apps, preset, pins) {
        (pins + workspaceShortcuts(apps, preset, context.packageName)).distinctBy { it.component }
    }
    var start by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var workspaces by remember { mutableStateOf(false) }
    var placement by remember { mutableStateOf(false) }
    var shortcutMenu by remember(preset) { mutableStateOf<String?>(null) }
    var movingShortcut by remember(preset, host.wide) { mutableStateOf<String?>(null) }
    var dragTarget by remember(preset, host.wide, movingShortcut) { mutableStateOf<Int?>(null) }
    val desktopGrid = rememberLazyGridState()
    val currentForeground = rememberUpdatedState(host.foregroundAllowed)
    val currentSave = rememberUpdatedState(onSave)
    fun open(app: LauncherApp) {
        start = false
        onOpen(app)
    }
    fun switch(next: DesktopPreset) {
        workspaces = false
        start = false
        onSave(settings.copy(preset = next))
    }
    BackHandler(enabled = start || movingShortcut != null) {
        if (movingShortcut != null) movingShortcut = null else start = false
    }
    Box(Modifier.fillMaxSize().testTag("desktop-workspace").focusRequester(focus).onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyUp || !host.foregroundAllowed()) return@onPreviewKeyEvent false
        when {
            event.key == Key.Escape && start -> start = false
            !event.isAltPressed -> return@onPreviewKeyEvent false
            event.key == Key.One -> switch(DesktopPreset.PRODUCTIVITY)
            event.key == Key.Two -> switch(DesktopPreset.DEVELOPMENT)
            event.key == Key.Three -> switch(DesktopPreset.GAMING)
            event.key == Key.Spacebar -> start = !start
            else -> return@onPreviewKeyEvent false
        }
        true
    }.focusable()) {
        val wallpaper = when (preset) {
            DesktopPreset.PRODUCTIVITY -> "Aurora"
            DesktopPreset.DEVELOPMENT -> "Midnight"
            DesktopPreset.GAMING -> "Dusk"
        }
        WallpaperSurface(Wallpaper(builtin = wallpaper), context.filesDir, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .23f)).safeDrawingPadding().imePadding()) {
            val movingApp = shortcuts.firstOrNull { it.component == movingShortcut }
            if (movingApp != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Drag ${movingApp.label} or tap a destination", Modifier.weight(1f), color = Color.White)
                    TextButton(onClick = { movingShortcut = null }) { Text("Cancel") }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val columns = if (host.wide) 6 else 3
                val byComponent = shortcuts.associateBy(LauncherApp::component)
                val occupied = layout.occupiedCells(byComponent.keys.toList(), host.wide)
                val lastCell = occupied.keys.maxOrNull() ?: 0
                val rows = maxOf(2, ((maxHeight - 24.dp) / 100.dp).toInt(), lastCell / columns + 1)
                val cellCount = (rows * columns).coerceAtMost(DESKTOP_MAX_CELLS)
                val sourceCell = occupied.entries.firstOrNull { it.value == movingApp?.component }?.key
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns), state = desktopGrid,
                    modifier = Modifier.fillMaxSize().testTag("desktop-move-grid"),
                    contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(cellCount) { cell ->
                        val app = occupied[cell]?.let(byComponent::get)
                        if (movingApp != null && sourceCell != null) {
                            val allowed = !busy && cell != sourceCell &&
                                (app == null || canPlaceDesktopShortcut(app.component))
                            val moveGesture = if (cell == sourceCell && !busy) Modifier.pointerInput(
                                movingApp.component, sourceCell, layout, host.wide,
                            ) {
                                var point: Offset? = null
                                fun targetAt(position: Offset?): Int? {
                                    if (position == null) return null
                                    return desktopGrid.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                        position.x >= info.offset.x && position.x < info.offset.x + info.size.width &&
                                            position.y >= info.offset.y && position.y < info.offset.y + info.size.height
                                    }?.index?.takeIf { target ->
                                        target != sourceCell && target in 0 until cellCount &&
                                            (occupied[target] == null || canPlaceDesktopShortcut(checkNotNull(occupied[target])))
                                    }
                                }
                                detectDragGestures(
                                    onDragStart = { local ->
                                        point = desktopGrid.layoutInfo.visibleItemsInfo.firstOrNull { it.index == sourceCell }
                                            ?.let { Offset(it.offset.x.toFloat(), it.offset.y.toFloat()) + local }
                                        dragTarget = null
                                    },
                                    onDrag = { change, delta ->
                                        change.consume()
                                        point = point?.plus(delta)
                                        dragTarget = targetAt(point)
                                    },
                                    onDragCancel = { point = null; dragTarget = null },
                                    onDragEnd = {
                                        val target = targetAt(point)
                                        point = null
                                        dragTarget = null
                                        if (target != null && currentForeground.value()) {
                                            currentSave.value(settings.update(layout.moveShortcut(movingApp.component, target, occupied, host.wide)))
                                            movingShortcut = null
                                        }
                                    },
                                )
                            } else Modifier
                            OutlinedButton(
                                modifier = moveGesture.padding(2.dp).height(96.dp)
                                    .then(if (dragTarget == cell) Modifier.background(Color.White.copy(alpha = .18f), RoundedCornerShape(12.dp))
                                        else Modifier)
                                    .testTag("desktop-cell-$cell"),
                                enabled = allowed,
                                onClick = {
                                    if (host.foregroundAllowed()) {
                                        onSave(settings.update(layout.moveShortcut(
                                            movingApp.component, cell, occupied, host.wide)))
                                        movingShortcut = null
                                    }
                                },
                                contentPadding = PaddingValues(4.dp),
                            ) {
                                Text(app?.label ?: "Empty", maxLines = 2, color = Color.White)
                            }
                            return@items
                        }
                        if (app == null) {
                            Spacer(Modifier.height(96.dp))
                            return@items
                        }
                        val pinned = layout.pins.indexOf(app.component)
                        val visibleOrder = pins.indexOf(app)
                        Box(Modifier.height(96.dp)) {
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .testTag("desktop-shortcut-${app.component}")
                                .combinedClickable(onClick = { open(app) }, onLongClick = {
                                    if (!busy && host.foregroundAllowed()) shortcutMenu = app.component
                                }, onLongClickLabel = "Shortcut options").padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                LauncherAppIcon(app, Modifier.size(48.dp))
                                Text(app.label, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                            }
                            DropdownMenu(expanded = shortcutMenu == app.component,
                                onDismissRequest = { shortcutMenu = null }) {
                                if (canPlaceDesktopShortcut(app.component)) {
                                    DropdownMenuItem(enabled = !busy, text = { Text("Move to position") }, onClick = {
                                        shortcutMenu = null
                                        if (host.foregroundAllowed()) movingShortcut = app.component
                                    })
                                }
                                if (pinned >= 0) {
                                    listOf(visibleOrder - 1 to "Move earlier", visibleOrder + 1 to "Move later")
                                        .forEach { (target, label) ->
                                            val neighbour = pins.getOrNull(target)
                                            DropdownMenuItem(enabled = !busy && neighbour != null,
                                                text = { Text(label) }, onClick = {
                                                    shortcutMenu = null
                                                    val index = neighbour?.let { layout.pins.indexOf(it.component) } ?: -1
                                                    if (index >= 0 && host.foregroundAllowed()) {
                                                        onSave(settings.update(layout.reorder(app.component, index - pinned)))
                                                    }
                                                })
                                        }
                                    DropdownMenuItem(enabled = !busy, text = { Text("Unpin shortcut") }, onClick = {
                                        shortcutMenu = null
                                        if (host.foregroundAllowed()) onSave(settings.update(layout.copy(pins = layout.pins - app.component)))
                                    })
                                } else if (app in personalApps) {
                                    DropdownMenuItem(enabled = !busy && layout.pins.size < DESKTOP_MAX_PINS,
                                        text = { Text("Pin to this workspace") }, onClick = {
                                            shortcutMenu = null
                                            if (host.foregroundAllowed()) onSave(settings.update(layout.pin(app.component)))
                                        })
                                }
                            }
                        }
                    }
                }
                if (start) {
                    Box(Modifier.fillMaxSize().clickable { start = false })
                    Surface(Modifier.align(Alignment.BottomStart).padding(8.dp).widthIn(max = 432.dp)
                        .fillMaxWidth().heightIn(max = 520.dp).testTag("desktop-start-menu"),
                        shape = RoundedCornerShape(20.dp), shadowElevation = 10.dp,
                        color = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                        Column(Modifier.padding(12.dp)) {
                            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                                leadingIcon = { Icon(Icons.Default.Search, null) }, placeholder = { Text("Search apps") })
                            val results = apps.filter { it.label.contains(query.trim(), ignoreCase = true) }
                            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                                if (results.isEmpty()) item { Text("No matching apps", Modifier.padding(12.dp)) }
                                items(results, key = LauncherApp::component) { app ->
                                    Row(Modifier.fillMaxWidth().clickable { open(app) }.padding(vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        LauncherAppIcon(app, Modifier.size(36.dp))
                                        Text(listOfNotNull(app.label, app.profileLabel).joinToString(" · "),
                                            Modifier.weight(1f).padding(10.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (app in personalApps) {
                                            val pinned = app.component in layout.pins
                                            IconButton(enabled = !busy && (pinned || layout.pins.size < DESKTOP_MAX_PINS),
                                                onClick = {
                                                    val next = if (pinned) layout.copy(pins = layout.pins - app.component)
                                                        else layout.pin(app.component)
                                                    onSave(settings.update(next))
                                                }) {
                                                Icon(if (pinned) Icons.Default.RemoveCircleOutline else Icons.Default.PushPin,
                                                    if (pinned) "Unpin ${app.label}" else "Pin ${app.label}")
                                            }
                                        }
                                    }
                                }
                                items(pinnedApps.filter { it.second == null }) { (id, _) ->
                                    TextButton(enabled = !busy, onClick = { onSave(settings.update(layout.copy(pins = layout.pins - id))) }) {
                                        Text("Unpin unavailable app")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            notice?.let { Text(it, Modifier.padding(8.dp), color = Color.White) }
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = .97f),
                contentColor = MaterialTheme.colorScheme.onSurface) {
                Row(Modifier.fillMaxWidth().testTag("desktop-taskbar").novaPanel().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { start = !start }) { Icon(Icons.Default.Apps, "Start menu", tint = MaterialTheme.colorScheme.primary) }
                    Box {
                        TextButton(onClick = { workspaces = true }) {
                            Text(preset.label, maxLines = 1)
                            Icon(Icons.Default.ArrowDropDown, null)
                        }
                        DropdownMenu(expanded = workspaces, onDismissRequest = { workspaces = false }) {
                            DesktopPreset.entries.forEachIndexed { index, workspace ->
                                DropdownMenuItem(text = { Text(workspace.label) }, enabled = !busy,
                                    trailingIcon = { Text("Alt+${index + 1}") }, onClick = { switch(workspace) })
                            }
                        }
                    }
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                        for (app in pins.ifEmpty { shortcuts.take(3) }) {
                            IconButton(onClick = { open(app) }, modifier = Modifier.semantics {
                                contentDescription = "Open ${app.label} from taskbar"
                            }) { LauncherAppIcon(app, Modifier.size(34.dp)) }
                        }
                    }
                    Box {
                        IconButton(onClick = { placement = true }) { Icon(Icons.Default.ViewWeek, "Multitasking") }
                        DropdownMenu(expanded = placement, onDismissRequest = { placement = false }) {
                            DropdownMenuItem(text = { Text("Open beside Nova") }, onClick = {
                                placement = false
                                onPlacement(DesktopPlacement.Adjacent)
                            })
                            externalDisplays.forEach { (id, name) ->
                                DropdownMenuItem(text = { Text("Open on $name") }, onClick = {
                                    placement = false
                                    onPlacement(DesktopPlacement.External(id))
                                })
                            }
                        }
                    }
                    IconButton(onClick = onExit) { Icon(Icons.Default.ExitToApp, "Exit desktop") }
                }
            }
        }
    }
}
