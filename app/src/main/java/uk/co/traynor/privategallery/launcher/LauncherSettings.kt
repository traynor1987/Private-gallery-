package uk.co.traynor.privategallery.launcher

import uk.co.traynor.privategallery.ui.NovaFeaturePanel
import uk.co.traynor.privategallery.ui.novaPanel
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.Decision
import uk.co.traynor.privategallery.novaos2.NovaSurfaceBarAppearance
import uk.co.traynor.privategallery.ui.NovaNavigationHapticsSetting
import uk.co.traynor.privategallery.ui.navigationHaptic
import kotlin.math.abs

internal enum class LauncherSettingsCategory(
    val route: String,
    val title: String,
    val summary: String,
    val icon: ImageVector,
) {
    HOME("home", "Home & Default Launcher", "Android Home app and exit protection", Icons.Default.Home),
    LAYOUT("layout", "Home Screen & Layout", "Pages, grid, dock, widgets and Fold layouts", Icons.Default.GridView),
    GESTURES("gestures", "Gestures & Navigation", "Workspace gestures and navigation haptics", Icons.Default.Gesture),
    APPEARANCE("appearance", "Appearance & Wallpapers", "Themes, icons, wallpaper and notification bar", Icons.Default.Wallpaper),
    FOLDERS("folders", "Folders & App Library", "Folder appearance, smart folders, sorting and search", Icons.Default.Apps),
    SANCTUARY("sanctuary", "Sanctuary Integration", "Approved apps and protection outside Home", Icons.Default.Shield),
    RECOVERY("recovery", "Advanced & Recovery", "Diagnostics, layout backup and Android Home recovery", Icons.Default.Tune),
}

@Composable
internal fun LauncherSettings(
    state: NovaLauncherState,
    decisions: Map<String, Decision>,
    apps: List<LauncherApp>,
    actions: LauncherUiActions,
    defaultHome: Boolean,
    outsideProtection: Boolean,
    protectedBySanctuary: Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    category: LauncherSettingsCategory?,
    onCategory: (LauncherSettingsCategory?) -> Unit,
    onLibrarySettings: () -> Unit = {},
    onGuardianSettings: () -> Unit = {},
    onNotificationCompatibility: () -> Unit,
    defaultHomeUi: LauncherDefaultHomeUi? = null,
    wide: Boolean = false,
    showNotificationBar: Boolean = true,
    onNotificationBarChange: (Boolean) -> Unit = {},
    onNovaSystems: (() -> Unit)? = null,
    onPermissions: (() -> Unit)? = null,
    lensZoom: Float = 2f,
    onLensZoom: ((Float) -> Unit)? = null,
    armLens: (() -> Unit)? = null,
    lensHomeShortcut: Boolean? = null,
    onLensHomeShortcut: (Boolean) -> Unit = {},
    companionEnabled: Boolean? = null,
    companionAvailable: Boolean = false,
    onCompanionEnabled: (Boolean) -> Unit = {},
    reminderWidgetEnabled: Boolean? = null,
    reminderWidgetAvailable: Boolean = false,
    onReminderWidgetEnabled: (Boolean) -> Unit = {},
) {
    var confirmDockReset by remember { mutableStateOf(false) }
    var foldSetup by remember(category) { mutableStateOf<FoldLayoutSetup?>(null) }
    val tap = navigationHaptic()

    fun goBack() {
        tap()
        if (category == null) onBack() else onCategory(null)
    }
    if (category == LauncherSettingsCategory.APPEARANCE) NovaSurfaceBarAppearance()
    LauncherPanel(category?.title ?: "Launcher settings", ::goBack) {
        key(category) {
            LazyColumn(
                modifier = Modifier.align(Alignment.CenterHorizontally)
                    .widthIn(max = 680.dp).fillMaxWidth().weight(1f)
                    .testTag(if (category == null) "launcher-settings-menu" else "launcher-settings-${category.route}"),
                contentPadding = PaddingValues(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (category == null && onNovaSystems != null) item(key = "novaos2-systems") {
                    androidx.compose.material3.OutlinedButton(onClick = onNovaSystems, modifier = Modifier.fillMaxWidth()) {
                        Text("NovaOS systems")
                    }
                }
                if (category == null && onPermissions != null) item(key = "novaos2-permissions") {
                    OutlinedButton(onClick = onPermissions, modifier = Modifier.fillMaxWidth()) {
                        Text("Permissions & Access")
                    }
                }
                when (category) {
                    null -> items(LauncherSettingsCategory.entries, key = { it.route }) { entry ->
                        Surface(
                            onClick = { tap(); onCategory(entry) },
                            modifier = Modifier.fillMaxWidth().testTag("launcher-settings-category-${entry.route}"),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            Row(
                                Modifier.fillMaxWidth().novaPanel(shape = RoundedCornerShape(18.dp)).heightIn(min = 72.dp).padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                                    Icon(entry.icon, contentDescription = null, modifier = Modifier.padding(10.dp).size(22.dp),
                                        tint = MaterialTheme.colorScheme.primary)
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(entry.title, style = MaterialTheme.typography.titleMedium)
                                    Text(entry.summary, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                            }
                        }
                    }

                    LauncherSettingsCategory.HOME -> item {
                        val context = LocalContext.current
                        val current = if (defaultHomeUi == null) defaultHome else defaultHomeUi.isDefault
                        val homeApp = remember(context, current, defaultHomeUi?.windowFocused) {
                            if (current == false) resolveAndroidHome(context)?.loadLabel(context.packageManager)?.toString()
                            else null
                        }
                        Text("Current Android Home app", style = MaterialTheme.typography.titleMedium)
                        Text(if (homeApp.isNullOrBlank()) launcherDefaultHomeStatus(current) else homeApp)
                        if (defaultHomeUi != null) {
                            LauncherToggle("Ask to make NovaOS default", defaultHomeUi.ask, actions.setAskForDefaultHome)
                            OutlinedButton(onClick = actions.checkDefaultHome) { Text("Check Default Launcher") }
                        }
                        Button(onClick = actions.selectHome) { Text("Change Default Launcher") }
                        actions.configureExitProtection?.let { configure ->
                            OutlinedButton(onClick = configure) { Text("Launcher exit protection") }
                        }
                        LauncherHomeRecovery()
                    }

                    LauncherSettingsCategory.LAYOUT -> {
                        item {
                            LauncherToggle("Separate Fold layouts", state.separateDisplays) {
                                actions.save(state.copy(separateDisplays = it))
                            }
                            if (!protectedBySanctuary) {
                                Column(Modifier.fillMaxWidth().novaPanel(shape = RoundedCornerShape(18.dp)).padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Inner display setup", style = MaterialTheme.typography.titleMedium)
                                    Text("Choose how to set up the unfolded Home.", style = MaterialTheme.typography.bodySmall)
                                    FoldLayoutSetup.entries.forEach { setup ->
                                        OutlinedButton(onClick = { foldSetup = setup }, modifier = Modifier.fillMaxWidth(),
                                            enabled = state.setupInnerDisplay(setup) != null) {
                                            Text(setup.label)
                                        }
                                    }
                                    if (state.widgets.any { it.wide }) {
                                        Text("Inner widgets are bound to their current layout. Edit the existing layout to keep them.",
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            LauncherToggle("Lock Home layout", state.homeOptions.layoutLocked) { locked ->
                                actions.save(state.copy(homeOptions = state.homeOptions.copy(layoutLocked = locked)))
                            }
                            LauncherToggle("Show launcher header", state.homeOptions.showHeader) { shown ->
                                actions.save(state.copy(homeOptions = state.homeOptions.copy(showHeader = shown)))
                            }
                            if (!protectedBySanctuary) {
                                val context = LocalContext.current
                                val notifications = LauncherNotificationBadgePreference.observe(context)
                                LauncherToggle("App notification badges", notifications) {
                                    LauncherNotificationBadgePreference.set(context, it)
                                }
                                Text("Show app-reported numbers or a dot on Home, dock, folders and App Library. Uses existing Android notification access; protected Guardian messages never contribute a raw badge. Dismissed or disabled notifications stop contributing.",
                                    style = MaterialTheme.typography.bodySmall)
                                val badge = LauncherUnreadBadgePreference.observe(context)
                                LauncherToggle("Unread carrier badge (What’s Up)", badge) {
                                    LauncherUnreadBadgePreference.set(context, it)
                                }
                                Text("Shows local unread SMS/MMS Inbox items when the captured badge is off and Nova already holds Android’s SMS role and read permission. No messages are marked read.",
                                    style = MaterialTheme.typography.bodySmall)
                                val capturedBadge = LauncherCapturedUnreadBadgePreference.observe(context)
                                LauncherToggle("Captured safe unread badge (What’s Up)", capturedBadge) {
                                    LauncherCapturedUnreadBadgePreference.set(context, it)
                                }
                                Text("Shows eligible, locally captured unread messages on Home, dock, folders and App Library. On by default; turn it off here. Protected, pending, ambiguous, paused and concealed messages remain inside the authenticated reader. This replaces the carrier badge to avoid duplicates; it is not a remote unread receipt.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            LauncherToggle("Show Home clock and date", state.homeOptions.showHeading) { shown ->
                                actions.save(state.copy(homeOptions = state.homeOptions.copy(showHeading = shown)))
                            }
                            LauncherToggle("Show Sanctuary banner on Home", state.homeOptions.showSanctuaryBanner) { shown ->
                                actions.save(state.copy(homeOptions = state.homeOptions.copy(showSanctuaryBanner = shown)))
                            }
                            OutlinedButton(onClick = onEdit, enabled = !state.homeOptions.layoutLocked) {
                                Text("Edit Home pages, dock and widgets")
                            }
                            if (!protectedBySanctuary) {
                                OutlinedButton(
                                    onClick = {
                                        val inner = wide && state.separateDisplays
                                        actions.addWidgetAt?.invoke(inner, state.layout(wide).startPage) ?: actions.addWidget(inner)
                                    },
                                    enabled = !state.homeOptions.layoutLocked,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Widget Centre") }
                            }
                            if (!protectedBySanctuary) reminderWidgetEnabled?.let { enabled ->
                                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .testTag("nova-reminder-widget-setting")
                                    .toggleable(value = enabled, enabled = enabled || reminderWidgetAvailable,
                                        role = Role.Switch, onValueChange = onReminderWidgetEnabled),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text("Reminders widget on Home", Modifier.weight(1f))
                                    Switch(checked = enabled, onCheckedChange = null, enabled = enabled || reminderWidgetAvailable)
                                }
                                Text("Open private Tasks from the fixed start-page widget. No task titles, times or counts appear on Home. This device-only choice is not included in layout export.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            LauncherOptions("Grid density", LauncherGrid.entries, state.appearance.gridFor(wide), {
                                val appearance = state.appearance
                                val next = if (wide) appearance.copy(studio = appearance.studio.copy(innerGrid = it))
                                    else appearance.copy(grid = it)
                                actions.save(state.copy(appearance = next))
                            })
                            if (!protectedBySanctuary) actions.reloadWorkspaceLayout?.let { reload ->
                                WorkspaceLayoutOptions(actions.openWorkspace, reload)
                            }
                        }
                        item {
                            HorizontalDivider()
                            Text("Dock", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
                            LauncherToggle("Show Dock Icon Labels", state.dockOptions.labels) {
                                actions.save(state.copy(dockOptions = state.dockOptions.copy(labels = it)))
                            }
                            LauncherToggle("Lock Dock Layout", state.dockOptions.locked) {
                                actions.save(state.copy(dockOptions = state.dockOptions.copy(locked = it)))
                            }
                            LauncherOptions("Dock Background", LauncherDock.entries.filter { it != LauncherDock.HIDDEN },
                                state.appearance.dock, { actions.save(state.copy(appearance = state.appearance.copy(dock = it))) })
                            OutlinedButton(onClick = { confirmDockReset = true }, enabled = !protectedBySanctuary) {
                                Text("Reset Dock Layout")
                            }
                        }
                    }

                    LauncherSettingsCategory.GESTURES -> item {
                        LauncherOptions("Workspace shortcut gesture", listOf(LauncherGesture.NONE, LauncherGesture.DOUBLE_TAP),
                            state.workspaceGesture.workspaceShortcutGesture(), {
                            actions.save(state.copy(workspaceGesture = it))
                        })
                        Text("Swipe down on Home or a Nova panel title for Nova Notification Centre. In App Library, pull down on the app categories for the alphabetical list; the strip above search opens Nova notifications. The system status bar stays with Android.",
                            style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider(Modifier.padding(vertical = 12.dp))
                        NovaNavigationHapticsSetting()
                        onLensZoom?.let { onZoom ->
                            HorizontalDivider(Modifier.padding(vertical = 12.dp))
                            Text("Nova Lens", style = MaterialTheme.typography.titleMedium)
                            NovaLensZoomSetting(lensZoom, onZoom)
                            lensHomeShortcut?.let { enabled ->
                                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .testTag("nova-lens-home-available")
                                    .toggleable(value = enabled, enabled = enabled || armLens != null,
                                        role = Role.Switch, onValueChange = onLensHomeShortcut),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text("Keep Lens shortcut on Home", Modifier.weight(1f))
                                    Switch(checked = enabled, onCheckedChange = null, enabled = enabled || armLens != null)
                                }
                                Text("Hold Lens for five seconds to pause Home controls and magnify repeatedly. Hold Lens off or use Android Back to exit. Not available in other apps or on protected screens.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            if (armLens == null) {
                                Text("Available on unprotected Home when screen capture is allowed.",
                                    style = MaterialTheme.typography.bodySmall)
                            } else OutlinedButton(onClick = armLens) { Text("Magnify Home") }
                            Text("For magnification in other apps, use Android Settings → Accessibility → Magnification. Android controls its own shortcut; Nova Lens does not capture other apps.",
                                style = MaterialTheme.typography.bodySmall)
                            val settingsComponent = NovaLensSystemHandoffPolicy.select(
                                !protectedBySanctuary && armLens != null &&
                                    !uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION,
                                apps.filter { it.packageName == "com.android.settings" && it.profile == null }
                                    .map { it.component },
                            )
                            // Use the existing launcher route, not a special Settings intent:
                            // the existing app lock, platform and launch policy still apply.
                            if (settingsComponent != null) OutlinedButton(
                                onClick = { actions.launchApp(settingsComponent) },
                                modifier = Modifier.testTag("nova-lens-android-settings"),
                            ) { Text("Open Android Settings") }
                        }
                        companionEnabled?.let { enabled ->
                            HorizontalDivider(Modifier.padding(vertical = 12.dp))
                            NovaCompanionSetting(enabled, companionAvailable, onCompanionEnabled)
                            CompanionOutsideSetting(enabled,companionAvailable)
                        }
                    }

                    LauncherSettingsCategory.APPEARANCE -> {
                        item {
                            Text("Notification bar", style = MaterialTheme.typography.titleMedium)
                            LauncherToggle("Show notification bar", showNotificationBar, onNotificationBarChange)
                            Text("Show or hide the notification bar while on the Home screen.", style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = onGuardianSettings) { Text("Guardian Home") }
                            OutlinedButton(onClick = { onCategory(LauncherSettingsCategory.FOLDERS) }) { Text("Folder appearance") }
                        }
                        item {
                            HorizontalDivider(Modifier.padding(bottom = 12.dp))
                            LauncherThemesStudio(
                                appearance = state.appearance,
                                previewApps = apps.filter { decisions.forLauncherApp(it)?.canLaunch == true }.take(5),
                                onApply = { actions.save(state.copy(appearance = it)) },
                                onDeviceWallpaper = actions.chooseWallpaper,
                                enableDocuments = !protectedBySanctuary,
                                ownScroll = false,
                            )
                        }
                    }

                    LauncherSettingsCategory.FOLDERS -> {
                        item { OutlinedButton(onClick = onLibrarySettings) { Text("App Library") } }
                        item {
                            val context = LocalContext.current
                            val legacy = remember(context) { LauncherFolderAppearance.read(context) }
                            LauncherFolderAppearanceSettings(state.appearance.studio.folder ?: legacy) { next ->
                                actions.save(state.copy(appearance = state.appearance.copy(
                                    studio = state.appearance.studio.copy(folder = next),
                                )))
                            }
                        }
                        item {
                            Text("New apps", style = MaterialTheme.typography.titleMedium)
                            LauncherToggle("Add to Home automatically", state.newAppPlacement == LauncherNewAppPlacement.HOME) {
                                actions.save(state.copy(newAppPlacement = if (it) LauncherNewAppPlacement.HOME
                                    else LauncherNewAppPlacement.LIBRARY_ONLY))
                            }
                            Text("When off, add new apps to App Library only.", style = MaterialTheme.typography.bodySmall)
                        }
                        item {
                            Text("App drawer and search", style = MaterialTheme.typography.titleMedium)
                            LauncherDrawerSettings(state.drawer) { actions.save(state.copy(drawer = it)) }
                        }
                    }

                    LauncherSettingsCategory.SANCTUARY -> item {
                        LauncherPolicySummary(apps, decisions, protectedBySanctuary, outsideProtection)
                        LauncherToggle("Protect outside approved apps", outsideProtection, actions.setOutsideProtection)
                        Text("Keep the Sanctuary shield over blocked apps opened outside Nova Launcher when Android permits. Standard App Guardian remains available while this is off.",
                            style = MaterialTheme.typography.bodySmall)
                        Button(onClick = actions.openSanctuary) { Text("Open Sanctuary") }
                        OutlinedButton(onClick = actions.reviewSanctuary) { Text("Review Sanctuary approved apps") }
                        actions.configureExitProtection?.let { configure ->
                            OutlinedButton(onClick = configure) { Text("Launcher exit protection") }
                        }
                        TextButton(onClick = actions.emergencyPhone) { Text("Phone and emergency access") }
                    }

                    LauncherSettingsCategory.RECOVERY -> {
                        if (!protectedBySanctuary) item {
                            OutlinedButton(onClick = onNotificationCompatibility) { Text("Notification compatibility") }
                        }
                        item {
                            Text("Layout backup", style = MaterialTheme.typography.titleMedium)
                            Text("Export or restore ordinary launcher layouts, folders, favourites and appearance. Android requires widgets to be added again on a new device.",
                                style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = actions.exportLayout) { Text("Export layout") }
                                TextButton(onClick = actions.importLayout) { Text("Restore layout") }
                            }
                            OutlinedButton(onClick = { confirmDockReset = true }, enabled = !protectedBySanctuary) {
                                Text("Reset Dock Layout")
                            }
                            LauncherHomeRecovery()
                        }
                    }
                }
            }
        }
    }
    if (!protectedBySanctuary) foldSetup?.let { setup ->
        GuardianAlertDialog(
            onDismissRequest = { foldSetup = null },
            title = { Text("Replace inner Home layout?") },
            text = {
                val dock = if (state.dockOptions.locked) "The locked inner dock is preserved." else "The inner dock is replaced."
                Text("${setup.description} This replaces existing inner pages. $dock Add inner widgets through Edit Home.")
            },
            confirmButton = {
                TextButton(onClick = {
                    state.setupInnerDisplay(setup)?.let { if (actions.save(it)) foldSetup = null }
                }, enabled = state.setupInnerDisplay(setup) != null) { Text(setup.label) }
            },
            dismissButton = { TextButton(onClick = { foldSetup = null }) { Text("Cancel") } },
        )
    }
    if (confirmDockReset && !protectedBySanctuary) {
        GuardianAlertDialog(
            onDismissRequest = { confirmDockReset = false },
            title = { Text("Reset this dock?") },
            text = { Text("Restore the default shortcuts for this display’s dock.") },
            confirmButton = {
                TextButton(onClick = {
                    actions.save(state.withLayout(wide, state.layout(wide).copy(dock = LauncherLayout().dock)))
                    confirmDockReset = false
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmDockReset = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LauncherHomeRecovery() {
    NovaFeaturePanel {
        Text("Android Home recovery", style = MaterialTheme.typography.titleSmall)
        Text(
            "If the launcher cannot open, pull down Android Quick Settings and choose Settings → Apps → Default apps → Home app → One UI Home.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private data class LauncherFolderEdit(val index: Int?, val value: LauncherItem.Folder?)
private enum class LauncherEditSection { PAGE, DOCK }
private data class LauncherEditorDrag(val section: LauncherEditSection, val from: Int, val y: Float, val target: Int)

private fun LauncherEditSection.itemKey(index: Int): String = "${name.lowercase()}-$index"

@Composable
internal fun LauncherLayoutEditor(
    state: NovaLauncherState,
    layout: LauncherLayout,
    wide: Boolean,
    page: Int,
    apps: List<LauncherApp>,
    decisions: Map<String, Decision>,
    onEdit: (LauncherLayout) -> Unit,
    onPage: (Int) -> Unit,
    actions: LauncherUiActions,
    onBack: () -> Unit,
    protectedBySanctuary: Boolean = false,
    onDisplay: ((Boolean) -> Unit)? = null,
    onThemes: (() -> Unit)? = null,
) {
    val byComponent = remember(apps) { apps.associateBy { it.component } }
    val current = layout.pages[page]
    var folderEdit by remember(page, wide) { mutableStateOf<LauncherFolderEdit?>(null) }
    var appPicker by remember(page, wide) { mutableStateOf(false) }
    var confirmRemoval by remember(page, wide) { mutableStateOf(false) }
    var showCleanup by remember(layout.pages, wide) { mutableStateOf(false) }
    var drag by remember(page, wide) { mutableStateOf<LauncherEditorDrag?>(null) }
    val listState = rememberLazyListState()
    val display = if (!state.separateDisplays) "Shared layout" else if (wide) "Unfolded layout" else "Cover layout"
    val positioned = remember(state, wide, page) { state.positionedLayout(wide, setOf(page)) }
    val geometry = remember(state, wide, page) { state.homePage(wide, page) }
    val displayWidgets = state.widgets.filter { it.wide == (wide && state.separateDisplays) }
    var editingWidget by remember(wide) { mutableStateOf<LauncherWidget?>(null) }
    var showOptions by remember(page, wide) { mutableStateOf(false) }
    var showListControls by rememberSaveable { mutableStateOf(false) }
    var selectedShortcut by remember(page, wide) { mutableStateOf<LauncherVisualShortcut?>(null) }
    val chosen = selectedShortcut?.takeIf { current.getOrNull(it.index) == it.item }
    val editable = !protectedBySanctuary && !state.homeOptions.layoutLocked
    fun savePage(next: List<LauncherItem>) = onEdit(positioned.withItemsAt(page, next))
    fun addWidget() {
        val inner = wide && state.separateDisplays
        actions.addWidgetAt?.invoke(inner, page) ?: actions.addWidget(inner)
    }
    fun widgetLabel(widget: LauncherWidget): String = if (protectedBySanctuary) "Unavailable widget" else {
        val packageName = widget.provider.substringBefore('/')
        apps.firstOrNull { it.packageName == packageName }?.label ?: packageName
    }
    fun label(item: LauncherItem): String = when (item) {
        LauncherItem.Workspace -> "Open NovaOS"
        is LauncherItem.App -> byComponent[item.component]?.label ?: if (protectedBySanctuary) "Unavailable shortcut"
            else item.component.substringBefore('/') + " (unavailable)"
        is LauncherItem.Folder -> item.name
        is LauncherItem.SmartFolder -> item.name
    }
    fun dragHandle(section: LauncherEditSection, index: Int, count: Int, onMove: (Int) -> Unit): Modifier =
        Modifier.pointerInput(section, index, page, wide, current, layout.dock) {
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    val entry = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == section.itemKey(index) }
                    if (entry != null) {
                        drag = LauncherEditorDrag(section, index, entry.offset + entry.size / 2f, index)
                    }
                },
                onDrag = { change, amount ->
                    val currentDrag = drag
                    if (currentDrag?.section == section && currentDrag.from == index) {
                        change.consume()
                        val y = currentDrag.y + amount.y
                        val targets = listState.layoutInfo.visibleItemsInfo.associateBy { it.key }
                        val closest = (0 until count).minByOrNull { candidate ->
                            val entry = targets[section.itemKey(candidate)]
                            if (entry == null) Float.POSITIVE_INFINITY else abs(entry.offset + entry.size / 2f - y)
                        }
                        drag = currentDrag.copy(y = y, target = closest ?: index)
                    }
                },
                onDragEnd = {
                    val completed = drag
                    drag = null
                    if (completed?.section == section && completed.from == index && completed.target != index) {
                        onMove(completed.target)
                    }
                },
                onDragCancel = { drag = null },
            )
        }
    LauncherPanel("Edit Home", onBack) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("launcher-layout-editor"), state = listState,
            contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Choose a page to edit", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onBack) { Text("Done") }
                }
                if (state.separateDisplays && onDisplay != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !wide, onClick = { onDisplay(false) }, label = { Text("Cover") })
                    FilterChip(selected = wide, onClick = { onDisplay(true) }, label = { Text("Inner") })
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    layout.pages.indices.forEach { index ->
                        val geometry = remember(state, wide, index) { state.homePage(wide, index) }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            OutlinedCard(onClick = { onPage(index) }, modifier = Modifier.width(76.dp).height(110.dp)
                                .testTag("launcher-home-preview-$index"),
                                border = androidx.compose.foundation.BorderStroke(1.dp, if (index == page) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant)) {
                                LauncherPageThumbnail(geometry, state.appearance.wallpaper, Modifier.fillMaxSize()
                                    .novaPanel(emphasis = index == page, shape = MaterialTheme.shapes.medium))
                            }
                            Text(if (index == layout.startPage) "Home" else "Page ${index + 1}", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (layout.pages.size < MAX_LAUNCHER_PAGES) OutlinedCard(
                        onClick = { onEdit(layout.copy(pages = layout.pages + listOf(emptyList()))); onPage(layout.pages.size) },
                        modifier = Modifier.width(76.dp).height(110.dp).testTag("launcher-home-add-page"),
                    ) {
                        Box(Modifier.fillMaxSize().novaPanel(shape = MaterialTheme.shapes.medium).padding(5.dp),
                            contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("+", style = MaterialTheme.typography.titleLarge)
                                Text("Add page", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                Text(display, style = MaterialTheme.typography.titleMedium)
                Text("Page ${page + 1} of ${layout.pages.size}", modifier = Modifier.testTag("launcher-layout-page"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { showOptions = !showOptions }) { Text("Page options") }
                    TextButton(onClick = actions.chooseWallpaper, enabled = !protectedBySanctuary) { Text("Wallpaper") }
                    onThemes?.let { TextButton(onClick = it) { Text("Themes") } }
                }
                DropdownMenu(expanded = showOptions, onDismissRequest = { showOptions = false }) {
                    DropdownMenuItem(text = { Text("Set as Home page") }, enabled = page != layout.startPage,
                        onClick = { onEdit(layout.copy(startPage = page)); showOptions = false })
                    DropdownMenuItem(text = { Text("Move page earlier") }, enabled = page > 0, onClick = {
                        if (actions.save(state.movePage(wide, page, page - 1))) onPage(page - 1)
                        showOptions = false
                    })
                    DropdownMenuItem(text = { Text("Move page later") }, enabled = page < layout.pages.lastIndex, onClick = {
                        if (actions.save(state.movePage(wide, page, page + 1))) onPage(page + 1)
                        showOptions = false
                    })
                    DropdownMenuItem(text = { Text("Remove page") }, enabled = layout.pages.size > 1, onClick = {
                        showOptions = false
                        confirmRemoval = true
                    })
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (chosen == null) "Home grid" else "Place ${label(chosen.item)}",
                        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (chosen != null) {
                        val folder = chosen.item as? LauncherItem.Folder
                        if (folder != null) IconButton(onClick = { folderEdit = LauncherFolderEdit(chosen.index, folder) }, enabled = editable) {
                            Icon(Icons.Default.Edit, "Edit ${folder.name}")
                        }
                        IconButton(onClick = {
                            onEdit(positioned.withoutItemAt(LauncherSlot(page, chosen.index)))
                            selectedShortcut = null
                        }, enabled = editable) { Icon(Icons.Default.DeleteOutline, "Remove ${label(chosen.item)} from page") }
                        TextButton(onClick = { selectedShortcut = null }) { Text("Cancel move") }
                    }
                }
                if (editable) Text(if (chosen == null) "Select a shortcut to move it, or select a widget to resize it."
                    else "Choose an empty cell.", style = MaterialTheme.typography.bodySmall)
                LauncherVisualEditGrid(geometry, current, displayWidgets.filter { it.page == page }, byComponent,
                    state.appearance, chosen, editable, actions.widgetSizes != null, ::label, ::widgetLabel,
                    onShortcut = { selectedShortcut = if (it == chosen) null else it },
                    onEmptyCell = { cell ->
                        if (chosen != null) {
                            val slot = LauncherSlot(page, chosen.index)
                            val next = state.placeShortcut(wide, chosen.item, slot, LauncherDrop(slot, cell = cell))
                            if (next != state && actions.save(next)) selectedShortcut = null
                        }
                    },
                    onWidget = { if (actions.widgetSizes != null) editingWidget = it },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = editable && current.size < MAX_LAUNCHER_PAGE_ITEMS,
                        onClick = { appPicker = true }) { Text("Add app") }
                    TextButton(enabled = editable && state.widgets.size < MAX_LAUNCHER_WIDGETS,
                        onClick = ::addWidget) { Text("Add Android widget") }
                }
                TextButton(onClick = { showListControls = !showListControls }, modifier = Modifier.testTag("launcher-edit-list-controls")) {
                    Text(if (showListControls) "Hide list controls" else "List controls")
                }
            }
            if (showListControls) {
                item {
                    Text("Hold and drag a shortcut handle to reorder it, or use its arrow buttons.",
                        style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(enabled = page > 0, onClick = { onPage(page - 1) }) { Text("Previous page") }
                        TextButton(enabled = page < layout.pages.lastIndex, onClick = { onPage(page + 1) }) { Text("Next page") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(enabled = current.size < MAX_LAUNCHER_PAGE_ITEMS, onClick = {
                            folderEdit = LauncherFolderEdit(null, null)
                        }) { Text("Add folder") }
                        if (LauncherItem.Workspace !in current) TextButton(enabled = current.size < MAX_LAUNCHER_PAGE_ITEMS, onClick = {
                            savePage(current + LauncherItem.Workspace)
                        }) { Text("Add NovaOS") }
                    }
                }
                items(current.size, key = { LauncherEditSection.PAGE.itemKey(it) }) { index ->
                    val item = current[index]
                    val section = LauncherEditSection.PAGE
                    val move: (Int) -> Unit = { to ->
                        val cells = positioned.pageCells[page] ?: List(current.size) { null }
                        onEdit(positioned.withPageItems(page, current.movingLauncherItem(index, to), cells))
                    }
                    LauncherItemEditRow(label(item), index, current.size,
                        onMove = move,
                        dragHandle = dragHandle(section, index, current.size, move)
                            .testTag("launcher-drag-${section.itemKey(index)}"),
                        dropTarget = drag?.let { it.section == section && it.target == index } == true,
                        onDelete = { onEdit(positioned.withoutItemAt(LauncherSlot(page, index))) },
                        onEdit = if (item is LauncherItem.Folder) ({ folderEdit = LauncherFolderEdit(index, item) }) else null,
                    )
                }
                item {
                    HorizontalDivider()
                    Text("Dock", style = MaterialTheme.typography.titleMedium)
                    Text(if (state.dockOptions.locked) "Unlock the dock in Launcher settings to change shortcuts."
                        else "Long-press an app in the drawer or Home to add it to the dock.")
                    if (!state.dockOptions.locked && LauncherItem.Workspace !in layout.dock) TextButton(
                        enabled = layout.dock.size < MAX_LAUNCHER_DOCK_ITEMS,
                        onClick = { onEdit(layout.copy(dock = layout.dock + LauncherItem.Workspace)) },
                    ) { Text("Add NovaOS to dock") }
                }
                items(if (state.dockOptions.locked) 0 else layout.dock.size, key = { LauncherEditSection.DOCK.itemKey(it) }) { index ->
                    val section = LauncherEditSection.DOCK
                    val move: (Int) -> Unit = { to -> onEdit(layout.copy(dock = layout.dock.movingLauncherItem(index, to))) }
                    LauncherItemEditRow(label(layout.dock[index]), index, layout.dock.size,
                        onMove = move,
                        dragHandle = dragHandle(section, index, layout.dock.size, move)
                            .testTag("launcher-drag-${section.itemKey(index)}"),
                        dropTarget = drag?.let { it.section == section && it.target == index } == true,
                        onDelete = { onEdit(layout.copy(dock = layout.dock.filterIndexed { position, _ -> position != index })) },
                    )
                }
                item {
                    HorizontalDivider()
                    Text("Android widgets", style = MaterialTheme.typography.titleMedium)
                    Text("Select a Home page to move widgets there. Sanctuary pauses their interactive content during protection.",
                        style = MaterialTheme.typography.bodySmall)
                }
                items(displayWidgets, key = { it.id }) { widget ->
                    val widgetLabel = widgetLabel(widget)
                    ListItem(
                        headlineContent = { Text(widgetLabel) },
                        supportingContent = {
                            Column {
                                Text("Page ${widget.page + 1}")
                                if (!protectedBySanctuary && actions.widgetSizes != null) {
                                    TextButton(onClick = { editingWidget = widget }) { Text("Move or resize") }
                                }
                            }
                        },
                        trailingContent = {
                            IconButton(onClick = { actions.removeWidget(widget) }, enabled = !protectedBySanctuary) {
                                Icon(Icons.Default.DeleteOutline, "Remove $widgetLabel widget")
                            }
                        },
                    )
                }
                item {
                    HorizontalDivider()
                    Text("Clean up Home shortcuts", style = MaterialTheme.typography.titleMedium)
                    Text("Review shortcuts added during earlier setup. You can undo cleanup until the pages are edited again.",
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(
                        enabled = layout.pages.any { items -> items.any { it is LauncherItem.App } },
                        onClick = { showCleanup = true },
                    ) { Text("Review shortcuts") }
                    if (state.shortcutCleanupUndo(wide) != null) {
                        TextButton(onClick = { actions.save(state.undoShortcutCleanup(wide)) }) { Text("Undo cleanup") }
                    }
                }
            }
        }
    }
    editingWidget?.takeUnless { protectedBySanctuary }?.let { widget ->
        val sizes = actions.widgetSizes?.invoke(widget).orEmpty()
        LauncherWidgetPlacementDialog(state, widget, page, sizes, onDismiss = { editingWidget = null }) { next ->
            if (actions.save(next)) editingWidget = null
        }
    }
    if (confirmRemoval) GuardianAlertDialog(
        onDismissRequest = { confirmRemoval = false },
        title = { Text("Remove this Home page?") },
        text = { Text("Its shortcuts will be removed. Installed apps stay in the drawer. Widgets move to the nearest remaining page.") },
        dismissButton = { TextButton(onClick = { confirmRemoval = false }) { Text("Cancel") } },
        confirmButton = { TextButton(onClick = {
            confirmRemoval = false
            if (actions.save(state.withoutPage(wide, page))) onPage((page - 1).coerceAtLeast(0))
        }) { Text("Remove page") } },
    )
    if (appPicker) LauncherAppPicker(
        apps.filter { LauncherItem.App(it.component) !in current }, decisions,
        onDismiss = { appPicker = false },
        onSelect = { appPicker = false; savePage(current + LauncherItem.App(it.component)) },
    )
    folderEdit?.let { draft ->
        LauncherFolderEditor(draft.value, apps, onDismiss = { folderEdit = null }) { next ->
            val pages = current.toMutableList()
            if (draft.index == null) pages.add(next) else pages[draft.index] = next
            savePage(pages)
            folderEdit = null
        }
    }
    if (showCleanup) LauncherShortcutCleanup(
        layout, ::label, onDismiss = { showCleanup = false },
        onConfirm = { selected ->
            if (actions.save(state.cleanUpShortcuts(wide, selected))) showCleanup = false
        },
    )
}

@Composable
private fun LauncherPageThumbnail(page: LauncherHomePage, wallpaper: LauncherWallpaper, modifier: Modifier) {
    val background = when (wallpaper) {
        LauncherWallpaper.OCEAN -> Color(0xFF19374B)
        LauncherWallpaper.PLUM -> Color(0xFF402B50)
        LauncherWallpaper.MIDNIGHT, LauncherWallpaper.DEVICE -> Color(0xFF172840)
    }
    val ink = MaterialTheme.colorScheme.primary
    val accent = MaterialTheme.colorScheme.tertiary
    Canvas(modifier.background(background)) {
        val width = size.width / page.grid.columns
        val height = (size.height * .85f) / page.grid.rows
        fun paint(rect: LauncherCellRect, color: Color) {
            drawRoundRect(color, Offset(width * (rect.column + .14f), height * (rect.row + .14f)),
                Size(width * (rect.span.columns - .28f), height * (rect.span.rows - .28f)), CornerRadius(2.dp.toPx()))
        }
        page.shortcuts.forEach { paint(it, accent) }
        page.widgets.values.forEach { paint(it, ink) }
        drawRoundRect(ink.copy(alpha = .4f), Offset(size.width * .12f, size.height * .9f),
            Size(size.width * .76f, size.height * .05f), CornerRadius(2.dp.toPx()))
    }
}

@Composable
private fun LauncherItemEditRow(
    name: String,
    index: Int,
    count: Int,
    onMove: (Int) -> Unit,
    dragHandle: Modifier,
    dropTarget: Boolean,
    onDelete: () -> Unit,
    onEdit: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().background(
        if (dropTarget) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
    ), verticalAlignment = Alignment.CenterVertically) {
        if (count > 1) {
            Box(dragHandle.size(48.dp).semantics { contentDescription = "Drag $name" }, contentAlignment = Alignment.Center) {
                Icon(Icons.Default.DragHandle, contentDescription = null)
            }
        }
        Text(name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (onEdit != null) TextButton(onClick = onEdit) { Text("Edit") }
        IconButton(enabled = index > 0, onClick = { onMove(index - 1) }) {
            Icon(Icons.Default.ArrowBack, "Move $name earlier")
        }
        IconButton(enabled = index < count - 1, onClick = { onMove(index + 1) }) {
            Icon(Icons.Default.ArrowForward, "Move $name later")
        }
        IconButton(onClick = onDelete) { Icon(Icons.Default.DeleteOutline, "Remove $name shortcut") }
    }
}

@Composable
private fun LauncherShortcutCleanup(
    layout: LauncherLayout,
    label: (LauncherItem) -> String,
    onDismiss: () -> Unit,
    onConfirm: (Set<LauncherShortcutPosition>) -> Unit,
) {
    val candidates = remember(layout.pages) {
        layout.pages.flatMapIndexed { page, items ->
            items.mapIndexedNotNull { index, item ->
                (item as? LauncherItem.App)?.let { LauncherShortcutPosition(page, index) to it }
            }
        }
    }
    var selected by remember(candidates) { mutableStateOf(emptySet<LauncherShortcutPosition>()) }
    GuardianAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Review Home shortcuts") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choose the shortcuts to remove. Folders, dock shortcuts and widgets stay in place.")
                LazyColumn(Modifier.heightIn(max = 300.dp)) {
                    items(candidates) { (position, item) ->
                        val checked = position in selected
                        Row(
                            Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = {
                                selected = if (it) selected + position else selected - position
                            }).heightIn(min = 48.dp).testTag("launcher-cleanup-${position.page}-${position.item}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked, onCheckedChange = null, modifier = Modifier.padding(horizontal = 8.dp))
                            Text("Page ${position.page + 1} · ${label(item)}")
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(enabled = selected.isNotEmpty(), onClick = { onConfirm(selected) }) {
                Text(if (selected.size == 1) "Remove 1 shortcut" else "Remove ${selected.size} shortcuts")
            }
        },
    )
}

@Composable
private fun LauncherAppPicker(
    apps: List<LauncherApp>,
    decisions: Map<String, Decision>,
    onDismiss: () -> Unit,
    onSelect: (LauncherApp) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    GuardianAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add app shortcut") },
        text = {
            Column {
                OutlinedTextField(query, { query = it.take(100) }, singleLine = true, label = { Text("Find an app") })
                LazyColumn(Modifier.heightIn(max = 270.dp)) {
                    items(apps.filter { it.label.contains(query, ignoreCase = true) }, key = { it.component }) { app ->
                        TextButton(onClick = { onSelect(app) }) {
                            Text(if (decisions.forLauncherApp(app)?.canLaunch == false) "${app.label} · Blocked" else app.label)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LauncherFolderEditor(
    existing: LauncherItem.Folder?,
    apps: List<LauncherApp>,
    onDismiss: () -> Unit,
    onSave: (LauncherItem.Folder) -> Unit,
) {
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var query by remember(existing) { mutableStateOf("") }
    var selection by remember(existing) { mutableStateOf(existing?.apps.orEmpty().toSet()) }
    GuardianAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New folder" else "Edit folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(name, { name = it.take(64) }, label = { Text("Folder name") }, singleLine = true)
                OutlinedTextField(query, { query = it.take(100) }, label = { Text("Find an app") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 270.dp)) {
                    items(apps.filter { it.label.contains(query, ignoreCase = true) }, key = { it.component }) { app ->
                        val checked = app.component in selection
                        LauncherToggle(app.label, checked) { select ->
                            if (!select) selection = selection - app.component
                            else if (selection.size < MAX_LAUNCHER_FOLDER_ITEMS) selection = selection + app.component
                        }
                    }
                }
                Text("${selection.size} selected", style = MaterialTheme.typography.bodySmall)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(enabled = name.isNotBlank() && selection.isNotEmpty(), onClick = {
                onSave(LauncherItem.Folder(name.trim(), selection.toList()))
            }) { Text("Save folder") }
        },
    )
}
