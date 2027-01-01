package uk.co.traynor.privategallery.launcher

import uk.co.traynor.privategallery.ui.NovaFeaturePanel
import uk.co.traynor.privategallery.ui.NovaCompactCard
import uk.co.traynor.privategallery.ui.NovaCompactSection
import uk.co.traynor.privategallery.ui.NovaCompactRow
import uk.co.traynor.privategallery.ui.NovaCompactDivider
import uk.co.traynor.privategallery.ui.NovaCompactStatus
import uk.co.traynor.privategallery.ui.novaPanel
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.Decision
import uk.co.traynor.privategallery.novaos2.NovaSurfaceBarAppearance
import uk.co.traynor.privategallery.ui.NovaNavigationHapticsSetting
import uk.co.traynor.privategallery.ui.navigationHaptic
import kotlin.math.abs
import kotlin.math.roundToInt
import uk.co.traynor.privategallery.R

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
    statusMode: LauncherStatusMode = if (showNotificationBar) LauncherStatusMode.ONE_UI else LauncherStatusMode.HIDDEN,
    onStatusModeChange: ((LauncherStatusMode) -> Unit)? = null,
    onRequestHomeSignalAccess: (() -> Unit)? = null,
) {
    var confirmDockReset by remember { mutableStateOf(false) }
    var foldSetup by remember(category) { mutableStateOf<FoldLayoutSetup?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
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
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (category) {
                    null -> {
                        val systemsMatch = onNovaSystems != null && launcherSettingsSearchMatches(query, "NovaOS systems control centre utilities")
                        val accessMatch = onPermissions != null && launcherSettingsSearchMatches(query, "Permissions & Access Android permission notification access")
                        val matches = LauncherSettingsCategory.entries.filter { launcherSettingsSearchMatches(query, it.searchTerms()) }
                        item(key = "settings-search") {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it.take(100) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("launcher-settings-search"),
                                shape = RoundedCornerShape(24.dp),
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                trailingIcon = if (query.isNotEmpty()) {
                                    { IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear settings search") } }
                                } else null,
                                placeholder = { Text("Search settings") },
                            )
                        }
                        if (systemsMatch || accessMatch) item(key = "system-settings") {
                            NovaCompactSection("NovaOS") {
                                if (systemsMatch && onNovaSystems != null) {
                                    NovaCompactRow("NovaOS systems", icon = Icons.Default.Apps, onClick = { tap(); onNovaSystems() })
                                }
                                if (systemsMatch && accessMatch) NovaCompactDivider()
                                if (accessMatch && onPermissions != null) {
                                    NovaCompactRow("Permissions & Access", icon = Icons.Default.Lock, onClick = { tap(); onPermissions() })
                                }
                            }
                        }
                        if (matches.isNotEmpty()) item(key = "launcher-settings-categories") {
                            NovaCompactSection("Launcher") {
                                matches.forEachIndexed { index, entry ->
                                    if (index > 0) NovaCompactDivider()
                                    NovaCompactRow(entry.title, entry.summary, entry.icon,
                                        modifier = Modifier.testTag("launcher-settings-category-${entry.route}"),
                                        onClick = { tap(); onCategory(entry) })
                                }
                            }
                        }
                        if (!systemsMatch && !accessMatch && matches.isEmpty()) item(key = "settings-no-results") {
                            Text("No matching settings.", style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    LauncherSettingsCategory.HOME -> {
                        item {
                            val context = LocalContext.current
                            val current = if (defaultHomeUi == null) defaultHome else defaultHomeUi.isDefault
                            val homeApp = remember(context, current, defaultHomeUi?.windowFocused) {
                                if (current == false) resolveAndroidHome(context)?.loadLabel(context.packageManager)?.toString()
                                else null
                            }
                            NovaCompactStatus(
                                "Current Android Home app",
                                if (homeApp.isNullOrBlank()) launcherDefaultHomeStatus(current) else homeApp,
                                Icons.Default.Home,
                                accent = if (current == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        item {
                            NovaCompactSection("Default launcher") {
                                if (defaultHomeUi != null) {
                                    LauncherSettingsSwitch("Ask to make NovaOS default", defaultHomeUi.ask, onChange = actions.setAskForDefaultHome)
                                    NovaCompactDivider()
                                    NovaCompactRow("Check Default Launcher", icon = Icons.Default.Home, onClick = actions.checkDefaultHome)
                                    NovaCompactDivider()
                                }
                                NovaCompactRow("Change Default Launcher", icon = Icons.Default.Tune, onClick = actions.selectHome)
                            }
                        }
                        actions.configureExitProtection?.let { configure -> item {
                            NovaCompactCard {
                                NovaCompactRow("Launcher exit protection", "Control protected launcher changes", Icons.Default.Shield, onClick = configure)
                            }
                        } }
                        item { LauncherHomeRecovery() }
                    }

                    LauncherSettingsCategory.LAYOUT -> {
                        item {
                            NovaCompactSection("Fold displays") {
                                LauncherSettingsSwitch("Separate Fold layouts", state.separateDisplays, onChange = {
                                    actions.save(state.copy(separateDisplays = it))
                                })
                                if (!protectedBySanctuary) {
                                    NovaCompactDivider()
                                    var setupOpen by remember { mutableStateOf(false) }
                                    Box(Modifier.fillMaxWidth()) {
                                        NovaCompactRow("Inner display setup", "Copy Cover, start blank, or arrange the inner display", Icons.Default.GridView,
                                            onClick = { setupOpen = true }, trailing = { Icon(Icons.Default.ArrowDropDown, null) })
                                        DropdownMenu(expanded = setupOpen, onDismissRequest = { setupOpen = false }) {
                                            FoldLayoutSetup.entries.forEach { setup ->
                                                DropdownMenuItem(text = { Text(setup.label) }, enabled = state.setupInnerDisplay(setup) != null,
                                                    onClick = { setupOpen = false; foldSetup = setup })
                                            }
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            LauncherPageThumbnail(state.homePage(false, state.layout(false).startPage), state.appearance.wallpaper,
                                                Modifier.size(width = 45.dp, height = 76.dp))
                                            Text("Cover", style = MaterialTheme.typography.labelSmall)
                                        }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            LauncherPageThumbnail(state.homePage(true, state.layout(true).startPage), state.appearance.wallpaper,
                                                Modifier.size(width = 88.dp, height = 62.dp))
                                            Text("Inner", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    if (state.widgets.any { it.wide }) {
                                        LauncherSettingsHelp("Inner widget information", "Inner widgets are bound to their current layout. Edit the existing layout to keep them.")
                                    }
                                }
                            }
                        }
                        item {
                            NovaCompactSection("Home") {
                                LauncherSettingsSwitch("Lock Home layout", state.homeOptions.layoutLocked) { locked ->
                                    actions.save(state.copy(homeOptions = state.homeOptions.copy(layoutLocked = locked)))
                                }
                                NovaCompactDivider()
                                LauncherSettingsSwitch("Show launcher header", state.homeOptions.showHeader) { shown ->
                                    actions.save(state.copy(homeOptions = state.homeOptions.copy(showHeader = shown)))
                                }
                                NovaCompactDivider()
                                LauncherSettingsSwitch("Show Home clock and date", state.homeOptions.showHeading) { shown ->
                                    actions.save(state.copy(homeOptions = state.homeOptions.copy(showHeading = shown)))
                                }
                                NovaCompactDivider()
                                LauncherSettingsSwitch("Show Sanctuary banner on Home", state.homeOptions.showSanctuaryBanner) { shown ->
                                    actions.save(state.copy(homeOptions = state.homeOptions.copy(showSanctuaryBanner = shown)))
                                }
                                NovaCompactDivider()
                                LauncherSettingsOption("Grid density", LauncherGrid.entries, state.appearance.gridFor(wide), {
                                    val appearance = state.appearance
                                    val next = if (wide) appearance.copy(studio = appearance.studio.copy(innerGrid = it))
                                        else appearance.copy(grid = it)
                                    actions.save(state.copy(appearance = next))
                                })
                                NovaCompactDivider()
                                NovaCompactRow("Edit Home pages, dock and widgets", icon = Icons.Default.Edit,
                                    onClick = onEdit, enabled = !state.homeOptions.layoutLocked)
                                if (!protectedBySanctuary) {
                                    NovaCompactDivider()
                                    NovaCompactRow("Widget Centre", icon = Icons.Default.GridView,
                                        enabled = !state.homeOptions.layoutLocked, onClick = {
                                            val inner = wide && state.separateDisplays
                                            actions.addWidgetAt?.invoke(inner, state.layout(wide).startPage) ?: actions.addWidget(inner)
                                        })
                                }
                            }
                        }
                        if (!protectedBySanctuary) item {
                            NovaCompactSection("Music widget") {
                                LauncherMusicSettings(wide, protectedBySanctuary)
                            }
                        }
                        if (!protectedBySanctuary) item {
                            NovaCompactSection("Notifications & badges") {
                                val context = LocalContext.current
                                val notifications = LauncherNotificationBadgePreference.observe(context)
                                LauncherSettingsSwitch("App notification badges", notifications) { LauncherNotificationBadgePreference.set(context, it) }
                                LauncherSettingsHelp("How app badges work", "Show app-reported numbers or a dot on Home, dock, folders and App Library. Uses existing Android notification access; protected Guardian messages never contribute a raw badge. Dismissed or disabled notifications stop contributing.")
                                NovaCompactDivider()
                                val badge = LauncherUnreadBadgePreference.observe(context)
                                LauncherSettingsSwitch("Unread carrier badge (What’s Up)", badge) { LauncherUnreadBadgePreference.set(context, it) }
                                LauncherSettingsHelp("Carrier badge details", "Shows local unread SMS/MMS Inbox items when the captured badge is off and Nova already holds Android’s SMS role and read permission. No messages are marked read.")
                                NovaCompactDivider()
                                val capturedBadge = LauncherCapturedUnreadBadgePreference.observe(context)
                                LauncherSettingsSwitch("Captured safe unread badge (What’s Up)", capturedBadge) { LauncherCapturedUnreadBadgePreference.set(context, it) }
                                LauncherSettingsHelp("Captured badge details", "Shows eligible, locally captured unread messages on Home, dock, folders and App Library. On by default; turn it off here. Protected, pending, ambiguous, paused and concealed messages remain inside the authenticated reader. This replaces the carrier badge to avoid duplicates; it is not a remote unread receipt.")
                            }
                        }
                        item {
                            NovaCompactSection("Dock") {
                                LauncherSettingsSwitch("Show Dock Icon Labels", state.dockOptions.labels) {
                                    actions.save(state.copy(dockOptions = state.dockOptions.copy(labels = it)))
                                }
                                NovaCompactDivider()
                                LauncherSettingsSwitch("Lock Dock Layout", state.dockOptions.locked) {
                                    actions.save(state.copy(dockOptions = state.dockOptions.copy(locked = it)))
                                }
                                NovaCompactDivider()
                                LauncherSettingsOption("Dock Background", LauncherDock.entries.filter { it != LauncherDock.HIDDEN },
                                    state.appearance.dock, { actions.save(state.copy(appearance = state.appearance.copy(dock = it))) })
                                NovaCompactDivider()
                                NovaCompactRow("Reset Dock Layout", icon = Icons.Default.Tune,
                                    enabled = !protectedBySanctuary, onClick = { confirmDockReset = true })
                            }
                        }
                        if (!protectedBySanctuary && reminderWidgetEnabled != null) item {
                            NovaCompactSection("Reminders widget") {
                                LauncherSettingsSwitch("Reminders widget on Home", reminderWidgetEnabled, onChange = onReminderWidgetEnabled,
                                    enabled = reminderWidgetEnabled || reminderWidgetAvailable,
                                    modifier = Modifier.testTag("nova-reminder-widget-setting"))
                                LauncherSettingsHelp("Widget privacy", "Open private Tasks from the fixed start-page widget. No task titles, times or counts appear on Home. This device-only choice is not included in layout export.")
                            }
                        }
                        if (!protectedBySanctuary) actions.reloadWorkspaceLayout?.let { reload -> item {
                            NovaCompactCard { WorkspaceLayoutOptions(actions.openWorkspace, reload) }
                        } }
                    }

                    LauncherSettingsCategory.GESTURES -> {
                        item {
                            NovaCompactSection("Navigation") {
                                LauncherSettingsOption("Workspace shortcut gesture", listOf(LauncherGesture.NONE, LauncherGesture.DOUBLE_TAP),
                                    state.workspaceGesture.workspaceShortcutGesture(), { actions.save(state.copy(workspaceGesture = it)) })
                                NovaCompactDivider()
                                NovaNavigationHapticsSetting()
                                NovaCompactDivider()
                                LauncherSettingsHelp("Nova Notification Centre", "Swipe down on Home or a Nova panel title for Nova Notification Centre. In App Library, pull down on the app categories for the alphabetical list; the strip above search opens Nova notifications. The system status bar stays with Android.")
                            }
                        }
                        onLensZoom?.let { onZoom -> item {
                            NovaCompactSection("Nova Lens") {
                                NovaLensZoomSetting(lensZoom, onZoom)
                                lensHomeShortcut?.let { enabled ->
                                    NovaCompactDivider()
                                    LauncherSettingsSwitch("Keep Lens shortcut on Home", enabled, onChange = onLensHomeShortcut,
                                        enabled = enabled || armLens != null, modifier = Modifier.testTag("nova-lens-home-available"))
                                    LauncherSettingsHelp("Using Lens on Home", "Hold Lens for five seconds to pause Home controls and magnify repeatedly. Hold Lens off or use Android Back to exit. Not available in other apps or on protected screens.")
                                }
                                if (armLens == null) {
                                    Text("Available on unprotected Home when screen capture is allowed.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                                } else NovaCompactRow("Magnify Home", icon = Icons.Default.Search, onClick = armLens)
                                val settingsComponent = NovaLensSystemHandoffPolicy.select(
                                    !protectedBySanctuary && armLens != null &&
                                        !uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION,
                                    apps.filter { it.packageName == "com.android.settings" && it.profile == null }
                                        .map { it.component },
                                )
                                if (settingsComponent != null) NovaCompactRow("Open Android Settings", "Android magnification", Icons.Default.Search,
                                    modifier = Modifier.testTag("nova-lens-android-settings"), onClick = { actions.launchApp(settingsComponent) })
                                LauncherSettingsHelp("Android magnification", "For magnification in other apps, use Android Settings → Accessibility → Magnification. Android controls its own shortcut; Nova Lens does not capture other apps.")
                            }
                        } }
                        companionEnabled?.let { enabled -> item {
                            NovaCompactSection("Nova Companion") {
                                NovaCompanionSetting(enabled, companionAvailable, onCompanionEnabled)
                                CompanionOutsideSetting(enabled, companionAvailable)
                            }
                        } }
                    }

                    LauncherSettingsCategory.APPEARANCE -> {
                        item {
                            NovaCompactSection("Appearance") {
                                if (onStatusModeChange != null) {
                                    LauncherSettingsOption("Home status mode", LauncherStatusMode.entries, statusMode, onStatusModeChange)
                                    if (statusMode == LauncherStatusMode.NOVAOS && onRequestHomeSignalAccess != null && !protectedBySanctuary) {
                                        NovaCompactRow("Mobile signal access", "Optional Android permission for SIM signal levels only", Icons.Default.Phone,
                                            onClick = onRequestHomeSignalAccess)
                                    }
                                    LauncherSettingsHelp("Home status mode", "One UI shows Android's status bar. NovaOS integrates available device status into the Home clock; on other pages or when the clock is off Android status remains visible. Hidden hides Home status. Android notification access remains available by swiping down.")
                                } else {
                                    LauncherSettingsSwitch("Show notification bar", showNotificationBar, onChange = onNotificationBarChange)
                                    LauncherSettingsHelp("Notification bar", "Show or hide the notification bar while on the Home screen.")
                                }
                                NovaCompactDivider()
                                NovaCompactRow("Guardian Home", icon = Icons.Default.Shield, onClick = onGuardianSettings)
                                NovaCompactDivider()
                                NovaCompactRow("Folder appearance", icon = Icons.Default.Apps, onClick = { onCategory(LauncherSettingsCategory.FOLDERS) })
                            }
                        }
                        item {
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
                        item { NovaCompactCard { NovaCompactRow("App Library", "Manage categories and suggestions", Icons.Default.Apps, onClick = onLibrarySettings) } }
                        item {
                            val context = LocalContext.current
                            val legacy = remember(context) { LauncherFolderAppearance.read(context) }
                            NovaCompactCard {
                                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    LauncherFolderAppearanceSettings(state.appearance.studio.folder ?: legacy) { next ->
                                        actions.save(state.copy(appearance = state.appearance.copy(
                                            studio = state.appearance.studio.copy(folder = next),
                                        )))
                                    }
                                }
                            }
                        }
                        item {
                            NovaCompactSection("New apps") {
                                LauncherSettingsSwitch("Add to Home automatically", state.newAppPlacement == LauncherNewAppPlacement.HOME) {
                                    actions.save(state.copy(newAppPlacement = if (it) LauncherNewAppPlacement.HOME
                                        else LauncherNewAppPlacement.LIBRARY_ONLY))
                                }
                                Text("When off, add new apps to App Library only.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                            }
                        }
                        item {
                            NovaCompactSection("App drawer and search") {
                                LauncherSettingsDrawer(state.drawer) { actions.save(state.copy(drawer = it)) }
                            }
                        }
                    }

                    LauncherSettingsCategory.SANCTUARY -> {
                        item { LauncherPolicySummary(apps, decisions, protectedBySanctuary, outsideProtection) }
                        item {
                            NovaCompactSection("Sanctuary protection") {
                                LauncherSettingsSwitch("Protect outside approved apps", outsideProtection, onChange = actions.setOutsideProtection)
                                LauncherSettingsHelp("Persistent shield", "Keep the Sanctuary shield over blocked apps opened outside Nova Launcher when Android permits. Standard App Guardian remains available while this is off.")
                                NovaCompactDivider()
                                NovaCompactRow("Open Sanctuary", icon = Icons.Default.Shield, onClick = actions.openSanctuary)
                                NovaCompactDivider()
                                NovaCompactRow("Review Sanctuary approved apps", icon = Icons.Default.Apps, onClick = actions.reviewSanctuary)
                                actions.configureExitProtection?.let { configure ->
                                    NovaCompactDivider()
                                    NovaCompactRow("Launcher exit protection", icon = Icons.Default.Lock, onClick = configure)
                                }
                                NovaCompactDivider()
                                NovaCompactRow("Phone and emergency access", icon = Icons.Default.Phone, onClick = actions.emergencyPhone)
                            }
                        }
                    }

                    LauncherSettingsCategory.RECOVERY -> {
                        if (!protectedBySanctuary) item {
                            NovaCompactCard { NovaCompactRow("Notification compatibility", icon = Icons.Default.Notifications, onClick = onNotificationCompatibility) }
                        }
                        item {
                            NovaCompactSection("Layout backup") {
                                LauncherSettingsHelp("Export and restore details", "Export or restore ordinary launcher layouts, folders, favourites and appearance. Android requires widgets to be added again on a new device.")
                                NovaCompactRow("Export layout", icon = Icons.Default.ArrowForward, onClick = actions.exportLayout)
                                NovaCompactDivider()
                                NovaCompactRow("Restore layout", icon = Icons.Default.ArrowBack, onClick = actions.importLayout)
                                NovaCompactDivider()
                                NovaCompactRow("Reset Dock Layout", icon = Icons.Default.Tune,
                                    enabled = !protectedBySanctuary, onClick = { confirmDockReset = true })
                            }
                        }
                        item { LauncherHomeRecovery() }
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
    NovaCompactCard {
        LauncherSettingsHelp("Android Home recovery",
            "If the launcher cannot open, pull down Android Quick Settings and choose Settings → Apps → Default apps → Home app → One UI Home.")
    }
}

private fun LauncherSettingsCategory.searchTerms(): String = "$title $summary " + when (this) {
    LauncherSettingsCategory.HOME -> "default Home ask change check exit protection PIN phrase recovery"
    LauncherSettingsCategory.LAYOUT -> "Fold cover inner display pages grid density lock clock date dock widgets music YouTube playback artwork progress notification badges unread SMS MMS reminders Sanctuary banner workspace layout"
    LauncherSettingsCategory.GESTURES -> "workspace shortcut double tap swipe notification centre navigation haptics Lens magnification Android settings Companion floating voice outside app sessions"
    LauncherSettingsCategory.APPEARANCE -> "Themes Studio wallpaper light dark palette schedule snowfall icon pack font typography icon size labels grid animation widget framing"
    LauncherSettingsCategory.FOLDERS -> "App Library folder layout tiles preview colour sorting app drawer search suggestions smart app tracking pins exclusions new apps"
    LauncherSettingsCategory.SANCTUARY -> "Sanctuary shield approved apps protection blocked phone emergency exit protection"
    LauncherSettingsCategory.RECOVERY -> "notification compatibility listener diagnosis backup export restore reset dock Android Home recovery"
}

internal fun launcherSettingsSearchMatches(query: String, index: String): Boolean =
    query.trim().split(Regex("\\s+")).all { it.isBlank() || index.contains(it, ignoreCase = true) }

@Composable
internal fun LauncherSettingsSwitch(
    title: String, checked: Boolean,
    enabled: Boolean = true, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = .5f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

// Explanatory-only disclosure. No consent, acknowledgement or policy action is performed.
@Composable
internal fun LauncherSettingsHelp(title: String, body: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    NovaCompactRow(title, icon = Icons.Default.Tune, onClick = { expanded = !expanded },
        modifier = Modifier.semantics { contentDescription = if (expanded) "$title, collapse details" else "$title, expand details" },
        trailing = { Icon(if (expanded) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, null) })
    if (expanded) Text(body, style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp))
}

private fun <T : Enum<T>> launcherSettingsOptionLabel(choice: T): String = when (choice) {
    LauncherGesture.NOTIFICATIONS -> "Swipe down · Nova Notification Centre"
    LauncherGesture.SWIPE_DOWN -> "Swipe down · Workspace"
    LauncherGesture.DOUBLE_TAP -> "Double tap · Workspace"
    is LauncherGrid -> "${choice.columns(false)} × ${choice.rows}"
    is LauncherIconStyle -> choice.label
    is LauncherLook -> choice.label
    is LauncherStatusMode -> choice.label
    is LauncherExitMode -> choice.toString()
    else -> choice.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
}

@Composable
internal fun <T : Enum<T>> LauncherSettingsOption(title: String, choices: List<T>, selected: T, change: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().testTag("launcher-options-$title")) {
        NovaCompactRow(title, launcherSettingsOptionLabel(selected), onClick = { open = true },
            trailing = { Icon(Icons.Default.ArrowDropDown, null) })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(launcherSettingsOptionLabel(choice)) },
                    modifier = Modifier.testTag("launcher-option-$title-${choice.name}"),
                    leadingIcon = { RadioButton(selected = choice == selected, onClick = null) },
                    onClick = { open = false; change(choice) },
                )
            }
        }
    }
}

@Composable
private fun LauncherSettingsDrawer(value: LauncherDrawerOptions, change: (LauncherDrawerOptions) -> Unit) {
    LauncherSettingsOption("Drawer direction", LauncherDrawerOrientation.entries, value.orientation, { change(value.copy(orientation = it)) })
    NovaCompactDivider()
    LauncherSettingsOption("Search placement", LauncherSearchPlacement.entries, value.search, { change(value.copy(search = it)) })
    NovaCompactDivider()
    LauncherSettingsOption("Sort apps", LauncherSort.entries, value.sort, { change(value.copy(sort = it)) })
    NovaCompactDivider()
    LauncherSettingsSwitch("Show folders in drawer", value.folders) { change(value.copy(folders = it)) }
    NovaCompactDivider()
    LauncherSettingsSwitch("Show frequently used apps", value.frequent) { change(value.copy(frequent = it)) }
    NovaCompactDivider()
    LauncherSettingsSwitch("Search Android app shortcuts", value.shortcutSearch) { change(value.copy(shortcutSearch = it)) }
    if (value.shortcutSearch) LauncherSettingsHelp("Android shortcut access",
        "Android grants shortcut access when Nova Launcher is the default Home app. Shortcut search pauses during Sanctuary protection.")
}

private data class LauncherFolderEdit(val index: Int?, val value: LauncherItem.Folder?)
private enum class LauncherEditSection { PAGE, DOCK }
private data class LauncherEditorDrag(val section: LauncherEditSection, val from: Int, val y: Float, val target: Int)
private data class LauncherPageDrag(val from: Int, val distance: Float, val target: Int)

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
    onSettings: (() -> Unit)? = null,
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
    val chosen = selectedShortcut?.takeIf { !protectedBySanctuary && !state.homeOptions.layoutLocked && current.getOrNull(it.index) == it.item }
    val editable = !protectedBySanctuary && !state.homeOptions.layoutLocked
    val mayEdit by rememberUpdatedState(editable)
    val currentState by rememberUpdatedState(state)
    val currentPage by rememberUpdatedState(page)
    var pageDrag by remember(state, wide, editable) { mutableStateOf<LauncherPageDrag?>(null) }
    LaunchedEffect(editable) {
        if (!editable) {
            confirmRemoval = false; showOptions = false; folderEdit = null; appPicker = false
            showCleanup = false; editingWidget = null; selectedShortcut = null; drag = null
        }
    }
    fun moveHomePage(from: Int, to: Int) {
        if (!mayEdit || currentState != state || from == to || from !in layout.pages.indices || to !in layout.pages.indices) return
        if (actions.save(state.movePage(wide, from, to))) onPage(to)
    }
    fun savePage(next: List<LauncherItem>) { if (mayEdit) onEdit(positioned.withItemsAt(page, next)) }
    fun addWidget() {
        if (!mayEdit) return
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
                    Text("Home pages", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onBack) { Text("Done") }
                }
                if (state.separateDisplays && onDisplay != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !wide, onClick = { onDisplay(false) }, label = { Text("Cover") })
                    FilterChip(selected = wide, onClick = { onDisplay(true) }, label = { Text("Inner") })
                }
                val tileWidth = if (wide) 148.dp else 100.dp
                val tileHeight = if (wide) 132.dp else 146.dp
                val spacing = 12.dp
                val scroll = rememberScrollState()
                val step = with(LocalDensity.current) { (tileWidth + spacing).toPx() }
                val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                LaunchedEffect(page, wide, layout.pages.size) {
                    // Leave the previous tile visible where possible, and bring newly added pages into view.
                    scroll.scrollTo(((page - 1).coerceAtLeast(0) * step).roundToInt().coerceAtMost(scroll.maxValue))
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(scroll).testTag("launcher-home-carousel"),
                    horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    layout.pages.indices.forEach { index ->
                        val previewGeometry = remember(state, wide, index) { state.homePage(wide, index) }
                        val target = pageDrag?.target == index && pageDrag?.from != index
                        val dragging = pageDrag?.from == index
                        val dragModifier = if (editable && layout.pages.size > 1) Modifier.pointerInput(state, wide, index, rtl, step) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { if (mayEdit && currentState == state) pageDrag = LauncherPageDrag(index, 0f, index) },
                                onDrag = { change, amount ->
                                    val active = pageDrag
                                    if (active?.from == index && mayEdit) {
                                        change.consume()
                                        val distance = active.distance + (if (rtl) -amount.x else amount.x)
                                        val to = (index + (distance / step).roundToInt()).coerceIn(layout.pages.indices)
                                        pageDrag = active.copy(distance = distance, target = to)
                                    }
                                },
                                onDragCancel = { pageDrag = null },
                                onDragEnd = {
                                    val completed = pageDrag
                                    pageDrag = null
                                    if (completed?.from == index) moveHomePage(index, completed.target)
                                },
                            )
                        } else Modifier
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            OutlinedCard(
                                onClick = { onPage(index) },
                                modifier = Modifier.width(tileWidth).height(tileHeight)
                                    .testTag("launcher-home-preview-$index")
                                    .semantics {
                                        selected = index == page
                                        contentDescription = if (index == layout.startPage) "Page ${index + 1}, default Home" else "Page ${index + 1}"
                                    }.then(dragModifier),
                                border = androidx.compose.foundation.BorderStroke(
                                    if (index == page || target || dragging) 2.dp else 1.dp,
                                    if (target) MaterialTheme.colorScheme.tertiary else if (index == page || dragging)
                                        MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                ),
                            ) {
                                LauncherVisualPageThumbnail(previewGeometry, state.appearance,
                                    if (protectedBySanctuary) emptyList() else layout.pages[index],
                                    if (protectedBySanctuary) emptyList() else layout.dock, byComponent,
                                    showHeading = !protectedBySanctuary && state.homeOptions.showHeading && index == layout.startPage,
                                    showWidgetFootprints = !protectedBySanctuary,
                                    modifier = Modifier.fillMaxSize())
                            }
                            Text(if (index == layout.startPage) "Home" else "Page ${index + 1}",
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (layout.pages.size < MAX_LAUNCHER_PAGES) OutlinedCard(
                        enabled = editable,
                        onClick = {
                            if (mayEdit && currentState == state &&
                                actions.save(state.withLayout(wide, layout.copy(pages = layout.pages + listOf(emptyList())))))
                                onPage(layout.pages.size)
                        },
                        modifier = Modifier.width(tileWidth).height(tileHeight).testTag("launcher-home-add-page"),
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
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Page ${page + 1} of ${layout.pages.size}", modifier = Modifier.weight(1f).testTag("launcher-layout-page"))
                    IconButton(onClick = {
                        if (mayEdit && currentState == state)
                            actions.save(state.withLayout(wide, layout.copy(startPage = page)))
                    }, enabled = editable && page != layout.startPage,
                        modifier = Modifier.testTag("launcher-home-set-default")) {
                        Icon(Icons.Default.Home, "Set as Home page")
                    }
                    IconButton(onClick = { confirmRemoval = true }, enabled = editable && layout.pages.size > 1,
                        modifier = Modifier.testTag("launcher-home-remove-page")) {
                        Icon(Icons.Default.DeleteOutline, "Remove page")
                    }
                    TextButton(onClick = { showOptions = !showOptions }, enabled = editable) { Text("Page options") }
                }
                if (editable && layout.pages.size > 1) {
                    val moving = pageDrag
                    Text(if (moving == null) "Hold and drag a page to reorder it." else
                        "Move page ${moving.from + 1} to ${moving.target + 1}",
                        style = MaterialTheme.typography.labelSmall)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = actions.chooseWallpaper, enabled = !protectedBySanctuary,
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 2.dp)) { Text("Wallpaper", maxLines = 1) }
                    onThemes?.let { route -> TextButton(onClick = route, enabled = !protectedBySanctuary,
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 2.dp)) { Text("Themes", maxLines = 1) } }
                    TextButton(onClick = ::addWidget, enabled = editable && state.widgets.size < MAX_LAUNCHER_WIDGETS,
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 2.dp)) { Text("Widgets", maxLines = 1) }
                    onSettings?.let { route -> TextButton(onClick = route,
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 2.dp)) { Text("Settings", maxLines = 1) } }
                }
                DropdownMenu(expanded = showOptions && editable, onDismissRequest = { showOptions = false }) {
                    DropdownMenuItem(text = { Text("Set as Home page") }, enabled = editable && page != layout.startPage,
                        onClick = {
                            if (mayEdit && currentState == state) actions.save(state.withLayout(wide, layout.copy(startPage = page)))
                            showOptions = false
                        })
                    DropdownMenuItem(text = { Text("Move page earlier") }, enabled = editable && page > 0, onClick = {
                        moveHomePage(page, page - 1)
                        showOptions = false
                    })
                    DropdownMenuItem(text = { Text("Move page later") }, enabled = editable && page < layout.pages.lastIndex, onClick = {
                        moveHomePage(page, page + 1)
                        showOptions = false
                    })
                    DropdownMenuItem(text = { Text("Remove page") }, enabled = editable && layout.pages.size > 1, onClick = {
                        showOptions = false
                        confirmRemoval = true
                    })
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (chosen == null) "Page preview" else "Place ${label(chosen.item)}",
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
                if (editable) Text(if (chosen == null) "Hold and drag an app or folder. Hold a widget to show move and resize handles."
                    else "Choose an empty cell.", style = MaterialTheme.typography.bodySmall)
                if (!protectedBySanctuary) LauncherVisualEditGrid(geometry, current, displayWidgets.filter { it.page == page }, byComponent,
                    state.appearance, chosen, editable, actions.widgetSizes != null, ::label, ::widgetLabel,
                    onShortcut = { selectedShortcut = if (it == chosen) null else it },
                    onEmptyCell = { cell ->
                        if (chosen != null && mayEdit && currentState == state && currentPage == page) {
                            val slot = LauncherSlot(page, chosen.index)
                            val next = state.placeShortcut(wide, chosen.item, slot, LauncherDrop(slot, cell = cell))
                            if (next != state && actions.save(next)) selectedShortcut = null
                        }
                    },
                    onWidget = { if (mayEdit && actions.widgetSizes != null) editingWidget = it },
                    onMoveShortcut = { shortcut, cell ->
                        if (mayEdit && currentState == state && currentPage == page &&
                            current.getOrNull(shortcut.index) == shortcut.item) {
                            val slot = LauncherSlot(page, shortcut.index)
                            val next = state.placeShortcut(wide, shortcut.item, slot, LauncherDrop(slot, cell = cell))
                            if (next != state && actions.save(next)) selectedShortcut = null
                        }
                    },
                    widgetSizes = { widget -> actions.widgetSizes?.invoke(widget).orEmpty() },
                    onPlaceWidget = { widget, rect ->
                        if (mayEdit && currentState == state && currentPage == page && widget.page == page &&
                            rect.span in actions.widgetSizes?.invoke(widget).orEmpty()) {
                            state.placeWidget(widget, page, rect.span, rect.cell)?.takeIf { it != state }
                                ?.let { actions.save(it) }
                        }
                    },
                    dock = if (protectedBySanctuary) emptyList() else layout.dock,
                    showHeading = state.homeOptions.showHeading && page == layout.startPage,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = editable && current.size < MAX_LAUNCHER_PAGE_ITEMS,
                        onClick = { appPicker = true }) { Text("Add app") }
                    TextButton(enabled = editable && state.widgets.size < MAX_LAUNCHER_WIDGETS,
                        onClick = ::addWidget) { Text("Add Android widget") }
                }
                TextButton(onClick = { showListControls = !showListControls }, enabled = editable,
                    modifier = Modifier.testTag("launcher-edit-list-controls")) {
                    Text(if (showListControls) "Hide list controls" else "List controls")
                }
            }
            if (showListControls && editable) {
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
    editingWidget?.takeIf { editable }?.let { widget ->
        val sizes = actions.widgetSizes?.invoke(widget).orEmpty()
        LauncherWidgetPlacementDialog(state, widget, page, sizes, onDismiss = { editingWidget = null }) { next ->
            if (mayEdit && actions.save(next)) editingWidget = null
        }
    }
    if (confirmRemoval && editable) GuardianAlertDialog(
        onDismissRequest = { confirmRemoval = false },
        title = { Text("Remove this Home page?") },
        text = { Text("Its shortcuts will be removed. Installed apps stay in the drawer. Widgets move to the nearest remaining page.") },
        dismissButton = { TextButton(onClick = { confirmRemoval = false }) { Text("Cancel") } },
        confirmButton = { TextButton(onClick = {
            confirmRemoval = false
            if (mayEdit && currentState == state && currentPage == page && actions.save(state.withoutPage(wide, page)))
                onPage((page - 1).coerceAtLeast(0))
        }) { Text("Remove page") } },
    )
    if (appPicker && editable) LauncherAppPicker(
        apps.filter { LauncherItem.App(it.component) !in current }, decisions,
        onDismiss = { appPicker = false },
        onSelect = { appPicker = false; savePage(current + LauncherItem.App(it.component)) },
    )
    folderEdit?.takeIf { editable }?.let { draft ->
        LauncherFolderEditor(draft.value, apps, onDismiss = { folderEdit = null }) { next ->
            val pages = current.toMutableList()
            if (draft.index == null) pages.add(next) else pages[draft.index] = next
            savePage(pages)
            folderEdit = null
        }
    }
    if (showCleanup && editable) LauncherShortcutCleanup(
        layout, ::label, onDismiss = { showCleanup = false },
        onConfirm = { selected ->
            if (mayEdit && actions.save(state.cleanUpShortcuts(wide, selected))) showCleanup = false
        },
    )
}

/** Live layout geometry and permitted app artwork only. Native widget content is never
 * re-hosted or captured in edit thumbnails; the stored footprints are drawn instead. */
@Composable
private fun LauncherVisualPageThumbnail(
    geometry: LauncherHomePage,
    appearance: LauncherAppearance,
    items: List<LauncherItem>,
    dock: List<LauncherItem>,
    apps: Map<String, LauncherApp>,
    showHeading: Boolean,
    showWidgetFootprints: Boolean,
    modifier: Modifier,
) {
    val background = when (appearance.wallpaper) {
        LauncherWallpaper.OCEAN -> Color(0xFF19374B)
        LauncherWallpaper.PLUM -> Color(0xFF402B50)
        LauncherWallpaper.MIDNIGHT, LauncherWallpaper.DEVICE -> Color(0xFF172840)
    }
    @Composable
    fun miniature(item: LauncherItem, icon: Modifier) {
        when (item) {
            is LauncherItem.App -> apps[item.component]?.let { LauncherArtworkIcon(it, appearance, icon) }
            is LauncherItem.Folder, is LauncherItem.SmartFolder -> Icon(Icons.Default.Folder, null, icon, tint = Color(0xFF9FE3FF))
            LauncherItem.Workspace -> Image(painterResource(R.drawable.nova_identity), null, icon)
        }
    }
    BoxWithConstraints(modifier.background(background).padding(4.dp).clipToBounds()) {
        val footer = if (appearance.dock == LauncherDock.HIDDEN || dock.isEmpty()) 0.dp else maxHeight * .14f
        val header = if (showHeading) maxHeight * .14f else 0.dp
        val cellWidth = maxWidth / geometry.grid.columns
        val cellHeight = (maxHeight - footer - header) / geometry.grid.rows
        if (showHeading) Box(Modifier.fillMaxWidth().height(header * .8f)
            .background(Color.White.copy(alpha = .13f), RoundedCornerShape(4.dp)))
        fun cellBounds(rect: LauncherCellRect) = Modifier
            .offset(x = cellWidth * rect.column, y = header + cellHeight * rect.row)
            .size(cellWidth * rect.span.columns, cellHeight * rect.span.rows)
        if (showWidgetFootprints) geometry.widgets.values.distinct().forEach { rect ->
            Box(cellBounds(rect).padding(2.dp)
                .background(Color.White.copy(alpha = .12f), RoundedCornerShape(4.dp))
                .border(1.dp, Color.White.copy(alpha = .32f), RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Default.GridView, null, Modifier.size(minOf(cellWidth, cellHeight) * .65f),
                    tint = Color(0xFF9FE3FF))
            }
        }
        items.forEachIndexed { index, item ->
            geometry.shortcuts.getOrNull(index)?.let { rect ->
                Box(cellBounds(rect), contentAlignment = Alignment.Center) {
                    miniature(item, Modifier.size(minOf(cellWidth, cellHeight) * .7f * appearance.iconSize.previewScale))
                }
            }
        }
        val previewWidth = maxWidth
        if (footer > 0.dp) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(footer)
            .background(Color.White.copy(alpha = .09f), RoundedCornerShape(6.dp)).padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            val iconSize = minOf(previewWidth / dock.size, footer) * .7f
            dock.forEach { item -> miniature(item, Modifier.size(iconSize)) }
        }
    }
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
