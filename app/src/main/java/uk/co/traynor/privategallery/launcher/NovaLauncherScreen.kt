package uk.co.traynor.privategallery.launcher

import uk.co.traynor.privategallery.ui.NovaCompactCard
import uk.co.traynor.privategallery.ui.NovaCompactSection
import uk.co.traynor.privategallery.ui.NovaCompactRow
import uk.co.traynor.privategallery.ui.NovaCompactDivider

import uk.co.traynor.privategallery.core.update.NovaInstalledUpdate
import uk.co.traynor.privategallery.core.companion.CompanionPolicy
import uk.co.traynor.privategallery.core.companion.CompanionPlacementStore
import uk.co.traynor.privategallery.core.companion.CompanionSurfaceOwnership
import uk.co.traynor.privategallery.intelligence.IntelligenceTab
import uk.co.traynor.privategallery.intelligence.IntelligenceDestination
import uk.co.traynor.privategallery.ui.LocalNovaPremium
import uk.co.traynor.privategallery.ui.novaPanel
import uk.co.traynor.privategallery.ui.novaScene
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.border
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uk.co.traynor.privategallery.R
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryAppVisibility
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryMode
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.Decision
import uk.co.traynor.privategallery.home2.Wallpaper
import uk.co.traynor.privategallery.home2.WallpaperSurface
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import uk.co.traynor.privategallery.intelligence.IntelligenceApp
import uk.co.traynor.privategallery.intelligence.IntelligenceConversation
import uk.co.traynor.privategallery.intelligence.IntelligenceScreen
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed
import uk.co.traynor.privategallery.novaos2.LauncherNovaSystemsActions
import uk.co.traynor.privategallery.novaos2.LauncherEnvironment
import uk.co.traynor.privategallery.novaos2.NovaDesktopHome
import uk.co.traynor.privategallery.novaos2.NovaDrivingHome
import uk.co.traynor.privategallery.novaos2.NovaSystemHost
import uk.co.traynor.privategallery.novaos2.NovaSystemId
import uk.co.traynor.privategallery.novaos2.NovaSurfaceBarAppearance
import uk.co.traynor.privategallery.novaos2.NovaSystemsPanel
import uk.co.traynor.privategallery.novaos2.novaSystemFeatures

internal const val LauncherExpandedWidth = 600

private fun LauncherItem.visibleOnHome(
    isAppVisible: (String) -> Boolean,
    recents: Boolean,
    suggestions: Boolean,
): Boolean = when (this) {
    is LauncherItem.App -> isAppVisible(component)
    is LauncherItem.Folder -> apps.any(isAppVisible)
    is LauncherItem.SmartFolder -> when (category) {
        LauncherCategory.RECENTLY_USED -> recents
        LauncherCategory.SUGGESTIONS -> suggestions
        else -> true
    }
    LauncherItem.Workspace -> true
}

/** Android launcher presentation. Only the platform callbacks can launch apps or enter NovaOS. */
@Composable
internal fun NovaLauncherScreen(
    state: NovaLauncherState,
    apps: List<LauncherApp>,
    shortcuts: List<LauncherShortcut>,
    decisions: Map<String, Decision>,
    isDefaultHome: Boolean,
    outsideProtection: Boolean,
    actions: LauncherUiActions,
    homeGeneration: Int = 0,
    launcherProtected: Boolean = false,
    sanctuaryStatus: LauncherSanctuaryStatus? = null,
    smartState: LauncherSmartState? = null,
    smartSettings: (@Composable (List<LauncherApp>) -> Unit)? = null,
    defaultHomeUi: LauncherDefaultHomeUi? = null,
    smartFolderPresentation: LauncherSmartFolderPresentation = LauncherSmartFolderPresentation.AUTOMATIC,
    appVisibility: SanctuaryAppVisibility = SanctuaryAppVisibility(hideBlockedApps = state.hideBlocked,
        hideFromSearch = state.hideBlocked, hideFromSuggestions = state.hideBlocked, hideFromRecentlyUsed = state.hideBlocked),
    showNotificationBar: Boolean = true,
    onNotificationBarChange: (Boolean) -> Unit = {},
    onHomeSurfaceVisible: (Boolean) -> Unit = {},
    intelligence: LauncherIntelligenceActions? = null,
    novaSystems: LauncherNovaSystemsActions? = null,
    updateWelcome: NovaInstalledUpdate? = null,
    acknowledgeUpdateWelcome: (NovaInstalledUpdate) -> Boolean = { false },
    statusMode: LauncherStatusMode = if (showNotificationBar) LauncherStatusMode.ONE_UI else LauncherStatusMode.HIDDEN,
    onStatusModeChange: ((LauncherStatusMode) -> Unit)? = null,
    onRequestHomeSignalAccess: (() -> Unit)? = null,
) {
    LauncherStudioTheme(state.appearance) {
        if (!state.configured) {
            val eligible = if (launcherProtected && appVisibility.hideBlockedApps)
                apps.filter { decisions.forLauncherApp(it)?.canLaunch == true } else apps
            LauncherSetup(state, eligible, decisions, actions, isDefaultHome, outsideProtection, launcherProtected)
        } else {
            LauncherRuntime(state, apps, shortcuts, decisions, actions, isDefaultHome, outsideProtection,
                launcherProtected, homeGeneration, sanctuaryStatus, smartState, smartSettings, defaultHomeUi, smartFolderPresentation, appVisibility,
                showNotificationBar, onNotificationBarChange, onHomeSurfaceVisible, intelligence, novaSystems,
                updateWelcome, acknowledgeUpdateWelcome, statusMode, onStatusModeChange, onRequestHomeSignalAccess)
        }
    }
}

private enum class LauncherSurface { HOME, DRAWER, LIBRARY, SETTINGS, GUARDIAN_SETTINGS, GUARDIAN_DIAGNOSTICS, LIBRARY_SETTINGS, EDIT, SYSTEMS }
private enum class LauncherLibraryEntry { PAGER, DRAWER }

private data class OpenLauncherFolder(val item: LauncherItem.Folder, val slot: LauncherSlot?, val inner: Boolean)

private val openLauncherFolderSaver = listSaver<OpenLauncherFolder?, String>(
    save = { opened ->
        opened?.let {
            listOf(it.item.name, it.inner.toString(), it.slot?.page?.toString().orEmpty(),
                it.slot?.index?.toString().orEmpty()) + it.item.apps
        }.orEmpty()
    },
    restore = { fields ->
        fields.firstOrNull()?.let { name ->
            val slot = fields[3].toIntOrNull()?.let { LauncherSlot(fields[2].toIntOrNull(), it) }
            OpenLauncherFolder(LauncherItem.Folder(name, fields.drop(4)), slot, fields[1].toBoolean())
        }
    },
)

private val openSmartFolderSaver = listSaver<LauncherItem.SmartFolder?, String>(
    save = { folder -> folder?.let { listOf(it.category.name, it.customName.orEmpty()) + it.included }.orEmpty() },
    restore = { fields -> fields.firstOrNull()?.let { category ->
        LauncherItem.SmartFolder(LauncherCategory.valueOf(category), fields[1].ifEmpty { null }, fields.drop(2))
    } },
)

@Composable
private fun LauncherRuntime(
    state: NovaLauncherState,
    apps: List<LauncherApp>,
    shortcuts: List<LauncherShortcut>,
    policy: Map<String, Decision>,
    actions: LauncherUiActions,
    isDefaultHome: Boolean,
    outsideProtection: Boolean,
    launcherProtected: Boolean,
    homeGeneration: Int,
    sanctuaryStatus: LauncherSanctuaryStatus?,
    smartState: LauncherSmartState?,
    smartSettings: (@Composable (List<LauncherApp>) -> Unit)?,
    defaultHomeUi: LauncherDefaultHomeUi?,
    smartFolderPresentation: LauncherSmartFolderPresentation,
    appVisibility: SanctuaryAppVisibility,
    showNotificationBar: Boolean,
    onNotificationBarChange: (Boolean) -> Unit,
    onHomeSurfaceVisible: (Boolean) -> Unit,
    intelligence: LauncherIntelligenceActions?,
    novaSystems: LauncherNovaSystemsActions?,
    updateWelcome: NovaInstalledUpdate?,
    acknowledgeUpdateWelcome: (NovaInstalledUpdate) -> Boolean,
    statusMode: LauncherStatusMode,
    onStatusModeChange: ((LauncherStatusMode) -> Unit)?,
    onRequestHomeSignalAccess: (() -> Unit)?,
) {
    val intelligenceConversation = remember(homeGeneration, launcherProtected) { IntelligenceConversation() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, intelligenceConversation) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) intelligenceConversation.clear()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); intelligenceConversation.clear() }
    }
    val guardianContext = LocalContext.current
    val reminderWidgetOptedIn = LauncherReminderWidgetPreference.observe(guardianContext)
    val companionPreferences = remember(guardianContext) {
        guardianContext.getSharedPreferences("nova-companion", android.content.Context.MODE_PRIVATE)
    }
    var companionEnabled by remember(companionPreferences) {
        mutableStateOf(!uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION && runCatching { companionPreferences.getBoolean("enabled", false) }.getOrDefault(false))
    }
    var companionPagerGate by remember(homeGeneration) { mutableStateOf<(() -> Boolean)?>(null) }
    var companionResumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    // Home owns the shared bubble while the launcher is RESUMED; the outside
    // host must be hidden before exposing Home's interactive surface.
    val companionOwner = remember(lifecycle) { Any() }
    val outsideCompanionVisible by CompanionSurfaceOwnership.outsideVisible.collectAsState()
    DisposableEffect(lifecycle, companionOwner) {
        fun updateOwnership() {
            val resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            CompanionSurfaceOwnership.setHomeResumed(companionOwner, resumed)
            companionResumed = resumed
        }
        val observer = LifecycleEventObserver { _, _ -> updateOwnership() }
        updateOwnership()
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            CompanionSurfaceOwnership.setHomeResumed(companionOwner, false)
        }
    }
    var guardianOptions by remember(guardianContext) { mutableStateOf(GuardianHomeOptions.read(guardianContext)) }
    var coverGuardian by rememberSaveable(homeGeneration) { mutableStateOf(false) }
    var innerGuardian by rememberSaveable(homeGeneration) { mutableStateOf(false) }
    var intelligenceSelectedAcrossDisplays by rememberSaveable(homeGeneration) { mutableStateOf(false) }
    var surface by rememberSaveable(homeGeneration) { mutableStateOf(LauncherSurface.HOME) }
    var systemPage by rememberSaveable(homeGeneration) { mutableStateOf<NovaSystemId?>(null) }
    val lensAllowed = novaLensAllowed()
    var lensArmed by remember(homeGeneration) { mutableStateOf(false) }
    var lensRepeat by remember(homeGeneration) { mutableStateOf(false) }
    var lensRepeatWide by remember(homeGeneration) { mutableStateOf<Boolean?>(null) }
    fun retireLens() { lensArmed = false; lensRepeat = false; lensRepeatWide = null }
    val lensPreferences = remember(guardianContext) {
        guardianContext.getSharedPreferences("nova-lens", android.content.Context.MODE_PRIVATE)
    }
    var lensHomeShortcut by remember(lensPreferences) {
        mutableStateOf(runCatching { lensPreferences.getBoolean("home-shortcut", false) }.getOrDefault(false))
    }
    var lensZoom by remember(lensPreferences) {
        mutableFloatStateOf(lensPreferences.getFloat("zoom", 2f).coerceIn(novaLensZoomRange))
    }
    var systemsReturn by rememberSaveable(homeGeneration) { mutableStateOf(LauncherSurface.SETTINGS) }
    val environment = LauncherEnvironment.observe(guardianContext)
    val availableSystems = remember { novaSystemFeatures.map { it.id }.toSet() }
    val showSystems = novaSystems != null && !launcherProtected && availableSystems.isNotEmpty()
    fun openSystems(id: NovaSystemId?): Boolean {
        if (!showSystems || novaSystems?.foregroundAllowed() != true || (id != null && id !in availableSystems)) return false
        if (surface != LauncherSurface.SYSTEMS) systemsReturn = surface
        systemPage = id
        surface = LauncherSurface.SYSTEMS
        return true
    }
    fun closeSystems() {
        if (systemPage == null || (systemPage == NovaSystemId.NOTIFICATIONS && systemsReturn == LauncherSurface.HOME)) {
            surface = systemsReturn
            systemPage = null
        } else systemPage = null
    }
    val openNotifications: (() -> Unit)? = if (showSystems && sanctuaryStatus == null &&
        environment == LauncherEnvironment.NORMAL && systemPage != NovaSystemId.NOTIFICATIONS
    ) {
        {
            if (LauncherEnvironment.current(guardianContext) == LauncherEnvironment.NORMAL &&
                intelligencePrivateAllowed(guardianContext)) {
                openSystems(NovaSystemId.NOTIFICATIONS)
            }
        }
    } else null
    if (updateWelcome != null && surface == LauncherSurface.HOME && showSystems &&
        !intelligenceSelectedAcrossDisplays && !coverGuardian && !innerGuardian && sanctuaryStatus == null &&
        environment == LauncherEnvironment.NORMAL && novaSystems?.foregroundAllowed() == true
    ) {
        GuardianAlertDialog(
            onDismissRequest = { acknowledgeUpdateWelcome(updateWelcome) },
            title = { Text("Welcome to NovaOS") },
            text = {
                val label = updateWelcome.version.takeIf(String::isNotBlank)?.let { "$it · " }.orEmpty()
                Text("${label}Build ${updateWelcome.code} is installed.")
            },
            confirmButton = {
                TextButton(onClick = {
                    if (acknowledgeUpdateWelcome(updateWelcome)) openSystems(NovaSystemId.DISCOVER)
                }) { Text("What’s New") }
            },
            dismissButton = {
                TextButton(onClick = { acknowledgeUpdateWelcome(updateWelcome) }) { Text("Home") }
            },
        )
    }
    LaunchedEffect(showSystems, surface) {
        if (!showSystems && surface == LauncherSurface.SYSTEMS) {
            systemPage = null
            surface = LauncherSurface.HOME
        }
    }
    var guardianSettingsFromHome by rememberSaveable(homeGeneration) { mutableStateOf(false) }
    var guardianDiagnosticsReturn by rememberSaveable(homeGeneration) { mutableStateOf(LauncherSurface.HOME) }
    fun closeGuardianSettings() {
        surface = if (guardianSettingsFromHome) LauncherSurface.HOME else LauncherSurface.SETTINGS
    }
    fun closeGuardianDiagnostics() {
        surface = guardianDiagnosticsReturn
    }
    var launcherSettingsCategory by rememberSaveable(homeGeneration) { mutableStateOf<LauncherSettingsCategory?>(null) }
    var animateDockOnReturn by remember(homeGeneration) { mutableStateOf(false) }
    // Start drawer-return motion in the surface owner, not after the returning
    // Home pager/footer has been subcomposed and measured by Android.
    val drawerDockEntrance = remember(homeGeneration) { Animatable(1f) }
    val drawerDockMotion = state.appearance.studio.motion
    LaunchedEffect(surface, animateDockOnReturn, drawerDockMotion) {
        when {
            drawerDockMotion == LauncherMotion.REDUCED -> drawerDockEntrance.snapTo(1f)
            surface == LauncherSurface.DRAWER -> drawerDockEntrance.snapTo(0f)
            surface == LauncherSurface.HOME && animateDockOnReturn -> {
                drawerDockEntrance.snapTo(0f)
                drawerDockEntrance.animateTo(1f, tween(durationMillis = drawerDockMotion.milliseconds))
                animateDockOnReturn = false
            }
            else -> drawerDockEntrance.snapTo(1f)
        }
    }
    fun showHome(animateDock: Boolean = false) {
        animateDockOnReturn = animateDock
        launcherSettingsCategory = null
        surface = LauncherSurface.HOME
    }
    fun closeEditor() {
        if (launcherSettingsCategory == LauncherSettingsCategory.LAYOUT) surface = LauncherSurface.SETTINGS
        else showHome()
    }
    var query by rememberSaveable(homeGeneration) { mutableStateOf("") }
    var coverPage by rememberSaveable(homeGeneration) { mutableIntStateOf(state.cover.startPage) }
    var innerPage by rememberSaveable(homeGeneration) { mutableIntStateOf(state.inner.startPage) }
    var coverLibrary by rememberSaveable(homeGeneration) { mutableStateOf<LauncherLibraryEntry?>(null) }
    var innerLibrary by rememberSaveable(homeGeneration) { mutableStateOf<LauncherLibraryEntry?>(null) }
    var coverLibraryQuery by rememberSaveable(homeGeneration) { mutableStateOf("") }
    var innerLibraryQuery by rememberSaveable(homeGeneration) { mutableStateOf("") }
    var coverLibraryCategory by rememberSaveable(homeGeneration) { mutableStateOf<LauncherCategory?>(null) }
    var innerLibraryCategory by rememberSaveable(homeGeneration) { mutableStateOf<LauncherCategory?>(null) }
    var searchRequested by rememberSaveable(homeGeneration) { mutableStateOf(false) }
    var folder by rememberSaveable(homeGeneration, stateSaver = openLauncherFolderSaver) {
        mutableStateOf<OpenLauncherFolder?>(null)
    }
    val appsByComponent = remember(apps) { apps.associateBy { it.component } }
    val decisions = remember(apps, policy, launcherProtected) {
        if (!launcherProtected) policy else policy + apps.filter { policy.forLauncherApp(it) == null }
            .associate { it.component to Decision.UNAPPROVED }
    }
    fun approved(app: LauncherApp) = decisions.forLauncherApp(app)?.canLaunch == true
    fun canDisplay(component: String, hide: Boolean = appVisibility.hideBlockedApps): Boolean =
        appsByComponent[component]?.let { !launcherProtected || !hide || approved(it) } == true

    var category by rememberSaveable(homeGeneration) { mutableStateOf<LauncherCategory?>(null) }
    var homeFolder by rememberSaveable(homeGeneration, stateSaver = openSmartFolderSaver) {
        mutableStateOf<LauncherItem.SmartFolder?>(null)
    }
    var editingFolder by remember(homeGeneration) {
        mutableStateOf<Pair<LauncherSlot, LauncherItem.SmartFolder>?>(null)
    }
    val visibleApps = remember(apps, launcherProtected, appVisibility, decisions) {
        apps.filter { canDisplay(it.component) }
    }
    val searchApps = remember(apps, launcherProtected, appVisibility, decisions) {
        apps.filter { canDisplay(it.component, appVisibility.hideFromSearch) }
    }
    val searchLaunchCounts = remember(state.launchCounts, smartState?.mode, smartState?.excluded) {
        if (smartState?.mode == LauncherTrackingMode.OFF) emptyMap()
        else state.launchCounts - smartState?.excluded.orEmpty()
    }
    val smartApps = remember(apps, launcherProtected, decisions) {
        apps.filter { !launcherProtected || approved(it) }
    }
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val identitySettings = remember(context) { LauncherIdentitySettings(context) }
    var libraryPins by remember(identitySettings) { mutableStateOf(identitySettings.libraryPins()) }
    var categoryOverrides by remember(identitySettings) { mutableStateOf(identitySettings.categoryOverrides()) }
    var categoryEditor by remember(homeGeneration) { mutableStateOf<LauncherApp?>(null) }
    val groups = remember(visibleApps, smartApps, smartState, launcherProtected, categoryOverrides,
        appVisibility, apps, decisions, state.launchCounts) {
        val suggestions = apps.filter { canDisplay(it.component, appVisibility.hideFromSuggestions) }
        val recents = apps.filter { canDisplay(it.component, appVisibility.hideFromRecentlyUsed) }
        launcherLibraryGroups(
            visibleApps,
            if (smartState?.showSuggestions == true) smartState.suggestedApps(suggestions) else emptyList(),
            smartState?.recentApps(recents).orEmpty(),
            categoryOverrides = categoryOverrides,
            suggestionCatalog = suggestions,
            recentCatalog = recents,
            launchCounts = if (smartState?.mode == LauncherTrackingMode.OFF) emptyMap()
                else state.launchCounts - smartState?.excluded.orEmpty(),
        )
    }
    fun members(folder: LauncherItem.SmartFolder): List<LauncherApp> {
        val showPanicLocks = launcherProtected && sanctuaryStatus?.mode == SanctuaryMode.PANIC &&
            !appVisibility.hideBlockedApps
        val candidates = if (showPanicLocks) visibleApps else smartApps
        val allowed = candidates.associateBy { it.component }
        val automatic = groups.firstOrNull { it.category == folder.category }?.apps.orEmpty()
        val pinned = if (folder.category == LauncherCategory.RECENTLY_USED)
            smartState?.pinnedApps(candidates).orEmpty()
        else emptyList()
        return (automatic.filter { it.component in allowed } + pinned + folder.included.mapNotNull(allowed::get))
            .distinctBy(LauncherApp::component)
    }
    fun openDrawer(search: Boolean = false) {
        homeFolder = null
        category = null
        query = ""
        searchRequested = search
        surface = LauncherSurface.DRAWER
    }
    fun closeLibrary() {
        query = ""
        when {
            homeFolder != null -> { homeFolder = null; category = null; showHome() }
            category != null -> category = null
            else -> openDrawer()
        }
    }
    fun open(item: LauncherItem, slot: LauncherSlot? = null, inner: Boolean = false) {
        when (item) {
            is LauncherItem.App -> actions.launchApp(item.component)
            is LauncherItem.Folder -> folder = OpenLauncherFolder(item, slot, inner)
            is LauncherItem.SmartFolder -> {
                homeFolder = item
                category = item.category
                query = ""
                surface = LauncherSurface.LIBRARY
            }
            LauncherItem.Workspace -> actions.openWorkspace()
        }
    }
    BackHandler(surface != LauncherSurface.HOME) {
        when (surface) {
            LauncherSurface.LIBRARY -> closeLibrary()
            LauncherSurface.LIBRARY_SETTINGS -> surface = LauncherSurface.SETTINGS
            LauncherSurface.GUARDIAN_SETTINGS -> closeGuardianSettings()
            LauncherSurface.GUARDIAN_DIAGNOSTICS -> closeGuardianDiagnostics()
            LauncherSurface.SETTINGS -> {
                if (launcherSettingsCategory == null) showHome() else launcherSettingsCategory = null
            }
            LauncherSurface.EDIT -> closeEditor()
            LauncherSurface.SYSTEMS -> closeSystems()
            else -> { showHome(animateDock = surface == LauncherSurface.DRAWER); query = "" }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= LauncherExpandedWidth.dp
        if (showSystems && novaSystems != null && environment != LauncherEnvironment.NORMAL) {
            LaunchedEffect(environment) { retireLens() }
            val host = NovaSystemHost(state, apps, decisions, actions, wide, availableSystems,
                ::closeSystems, ::openSystems, novaSystems)
            fun exitMode() {
                if (host.foregroundAllowed()) LauncherEnvironment.NORMAL.activate(context)
            }
            BackHandler { /* Home remains in this mode until the explicit exit action. */ }
            DisposableEffect(Unit) {
                onHomeSurfaceVisible(false)
                onDispose { }
            }
            key(environment, homeGeneration) {
                when (environment) {
                    LauncherEnvironment.DRIVING -> NovaDrivingHome(host, ::exitMode)
                    LauncherEnvironment.DESKTOP -> NovaDesktopHome(host, ::exitMode)
                    LauncherEnvironment.NORMAL -> Unit
                }
            }
            return@BoxWithConstraints
        }
        val layout = state.layout(wide)
        val isInner = wide && state.separateDisplays
        val guardianSelected = guardianOptions.showPage && if (isInner) innerGuardian else coverGuardian
        fun selectGuardian(selected: Boolean) {
            if (isInner) innerGuardian = selected else coverGuardian = selected
        }
        val intelligenceSelected = intelligence != null && intelligenceSelectedAcrossDisplays
        val currentPage = (if (isInner) innerPage else coverPage).coerceIn(0, layout.pages.lastIndex.coerceAtLeast(0))
        val updatePage: (Int) -> Unit = { if (isInner) innerPage = it else coverPage = it }
        val libraryEntry = if (isInner) innerLibrary else coverLibrary
        val librarySelected = libraryEntry != null
        val homeVisible = surface == LauncherSurface.HOME && !guardianSelected && !librarySelected && !intelligenceSelected
        val canArmLens = lensAllowed && !launcherProtected && sanctuaryStatus == null &&
            environment == LauncherEnvironment.NORMAL
        fun armLens() {
            if (!canArmLens) return
            selectGuardian(false)
            intelligenceSelectedAcrossDisplays = false
            if (isInner) innerLibrary = null else coverLibrary = null
            systemPage = null
            showHome()
            lensRepeat = false
            lensRepeatWide = null
            lensArmed = true
        }
        LaunchedEffect(canArmLens, homeVisible) {
            if (!canArmLens || !homeVisible) retireLens()
        }
        val reportHomeVisibility by rememberUpdatedState(onHomeSurfaceVisible)
        val integratedStatus = statusMode == LauncherStatusMode.NOVAOS && !launcherProtected &&
            sanctuaryStatus == null && environment == LauncherEnvironment.NORMAL
        val statusBarHideEligible = launcherHomeStatusBarOverride(statusMode, homeVisible,
            state.homeOptions.showHeading && currentPage == layout.startPage, integratedStatus)
        DisposableEffect(statusBarHideEligible) {
            reportHomeVisibility(statusBarHideEligible)
            onDispose { reportHomeVisibility(false) }
        }
        val libraryQuery = if (isInner) innerLibraryQuery else coverLibraryQuery
        val libraryCategory = if (isInner) innerLibraryCategory else coverLibraryCategory
        fun setLibraryQuery(value: String) { if (isInner) innerLibraryQuery = value else coverLibraryQuery = value }
        fun setLibraryCategory(value: LauncherCategory?) {
            if (isInner) innerLibraryCategory = value else coverLibraryCategory = value
        }
        fun selectLibrary(entry: LauncherLibraryEntry?) {
            if (isInner) innerLibrary = entry else coverLibrary = entry
            if (entry == null) {
                setLibraryCategory(null)
                setLibraryQuery("")
            }
        }
        fun handleLibraryBack(): Boolean = when {
            libraryQuery.isNotEmpty() -> { setLibraryQuery(""); true }
            libraryCategory != null -> { setLibraryCategory(null); true }
            libraryEntry == LauncherLibraryEntry.DRAWER -> {
                selectLibrary(null)
                openDrawer()
                true
            }
            else -> false
        }
        fun edit(next: LauncherLayout) {
            if (state.homeOptions.layoutLocked && !next.sameHomePages(layout)) return
            if (!state.dockOptions.locked || next.dock == layout.dock) actions.save(state.withLayout(wide, next))
        }
        fun openHomeEditor() {
            if (!state.homeOptions.layoutLocked && !launcherProtected) surface = LauncherSurface.EDIT
        }

        val companionPanelMaxHeight = (maxHeight * .67f).coerceIn(156.dp, 500.dp)
        val screenWidth = constraints.maxWidth
        val rightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl
        var rootCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
        // One normalized placement shared by Home and the outside overlay. The
        // stored horizontal coordinate snaps to a physical edge after a drag.
        val placement = remember(guardianContext) { CompanionPlacementStore.load(guardianContext) }
        fun safeFraction(value: Float, fallback: Float) = if (value.isFinite()) value.coerceIn(0f, 1f) else fallback
        var companionX by remember(placement) { mutableStateOf(placement.x) }
        var companionY by remember(placement) { mutableStateOf(placement.y) }
        LaunchedEffect(guardianContext) {
            CompanionPlacementStore.changes.collect { updated ->
                if (updated != null) {
                    companionX = updated.x
                    companionY = updated.y
                }
            }
        }
        val companionMargin = with(LocalDensity.current) { 12.dp.roundToPx() }
        val companionBubbleSize = with(LocalDensity.current) { 56.dp.roundToPx() }
        val companionTravelX = (constraints.maxWidth - companionBubbleSize - 2 * companionMargin).coerceAtLeast(1)
        val companionTravelY = (constraints.maxHeight - companionBubbleSize - 2 * companionMargin).coerceAtLeast(1)
        val companionOnStart = if (rightToLeft) companionX >= .5f else companionX < .5f
        fun saveCompanionPlacement() {
            val saved = CompanionPlacementStore.save(guardianContext, companionX, companionY)
            companionX = saved.x
            companionY = saved.y
        }
        var companionBubbleBounds by remember(homeGeneration, isInner, wide) { mutableStateOf<Rect?>(null) }
        var companionPanelBounds by remember(homeGeneration, isInner, wide) { mutableStateOf<Rect?>(null) }
        fun companionBounds(child: LayoutCoordinates?): Rect? = runCatching {
            rootCoordinates?.takeIf { it.isAttached && child?.isAttached == true }?.let { root ->
                child?.let { root.localBoundingBoxOf(it, clipBounds = true) }
            }
        }.getOrNull()
        val gestures = remember(screenWidth, isInner, homeGeneration, rightToLeft) {
            LauncherIconGestures(rightToLeft) { rootCoordinates }
        }
        var dragPageRequest by remember(gestures) { mutableStateOf<Int?>(null) }
        fun pageForDrop(): Int? = currentPage.takeIf {
            !librarySelected && !guardianSelected && !intelligenceSelected && (dragPageRequest == null || dragPageRequest == it)
        }
        val rowTolerance = with(LocalDensity.current) { 8.dp.toPx() }
        val edgeWidth = with(LocalDensity.current) { 34.dp.toPx() }
        LaunchedEffect(launcherProtected) {
            if (launcherProtected) {
                gestures.cancelDrag()
                gestures.dismissMenu()
                categoryEditor = null
                editingFolder = null
                query = ""
                coverLibraryQuery = ""
                innerLibraryQuery = ""
            }
        }
        fun place(origin: LauncherIconOrigin, drop: LauncherDrop) =
            state.placeShortcut(wide, origin.item, origin.slot, drop) { item ->
                item.visibleOnHome({ canDisplay(it) }, smartState?.showHomeRecents != false, smartState?.showSuggestions != false)
            }
        val activeDrag = gestures.drag
        fun repeatLensEligible() = lensHomeShortcut && canArmLens && homeVisible && companionResumed &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            companionPagerGate?.invoke() == true && folder == null && homeFolder == null &&
            gestures.menu == null && gestures.drag == null && editingFolder == null && categoryEditor == null && updateWelcome == null
        fun repeatLensLiveEligible() = repeatLensEligible() &&
            runCatching { LauncherEnvironment.current(guardianContext) == LauncherEnvironment.NORMAL }.getOrDefault(false)
        val repeatLensAllowed = repeatLensEligible()
        LaunchedEffect(repeatLensAllowed, wide) {
            if (lensRepeat && (!repeatLensAllowed || lensRepeatWide != wide)) retireLens()
        }
        fun companionUnlocked() = runCatching {
            val keyguard = guardianContext.getSystemService(android.app.KeyguardManager::class.java)
            keyguard != null && !keyguard.isDeviceLocked && !keyguard.isKeyguardLocked
        }.getOrDefault(false)
        fun companionForegroundAllowed() = runCatching {
            companionResumed && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                companionUnlocked() && intelligencePrivateAllowed(guardianContext) &&
                novaSystems?.foregroundAllowed() == true
        }.getOrDefault(false)
        // One-shot dashboard navigation only; it never authenticates, unlocks or
        // enables a feature. A request reaching a protected/locked Home is discarded.
        LaunchedEffect(companionResumed, launcherProtected, sanctuaryStatus, environment, homeGeneration) {
            if (!companionResumed || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
            val allowed = !launcherProtected && sanctuaryStatus == null &&
                environment == LauncherEnvironment.NORMAL && companionForegroundAllowed() &&
                runCatching {
                    LauncherEnvironment.current(guardianContext) == LauncherEnvironment.NORMAL &&
                        !uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.launcherProtectionActive(guardianContext)
                }.getOrDefault(false)
            val target = SettingsDashboardShortcut.take()
            if (allowed && target != null) {
                launcherSettingsCategory = when (target) {
                    SettingsDashboardTarget.COMPANION -> LauncherSettingsCategory.GESTURES
                    SettingsDashboardTarget.NOTIFICATIONS -> LauncherSettingsCategory.LAYOUT
                }
                surface = LauncherSurface.SETTINGS
            }
        }
        val reminderTasksComponent = LauncherBuiltIn.TASKS.app(guardianContext.packageName).component
        fun reminderWidgetUnprotected() = !launcherProtected && sanctuaryStatus == null && runCatching {
            !uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.launcherProtectionActive(guardianContext)
        }.getOrDefault(false)
        fun reminderWidgetNormal() = environment == LauncherEnvironment.NORMAL && runCatching {
            LauncherEnvironment.current(guardianContext) == LauncherEnvironment.NORMAL
        }.getOrDefault(false)
        fun reminderWidgetTasksAvailable() = appsByComponent[reminderTasksComponent]?.let { app ->
            !launcherProtected && (decisions.forLauncherApp(app)?.canLaunch != false)
        } == true
        fun reminderWidgetSettingAllowed() =
            !uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION &&
                !state.homeOptions.layoutLocked && companionForegroundAllowed() &&
                reminderWidgetNormal() && reminderWidgetUnprotected() && reminderWidgetTasksAvailable()
        fun reminderWidgetCanOpen() = LauncherReminderWidgetPolicy.canUse(
            LauncherReminderWidgetPreference.enabled(guardianContext),
            !uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION,
            companionForegroundAllowed(), reminderWidgetNormal(), reminderWidgetUnprotected(),
            homeVisible && currentPage == layout.startPage && companionPagerGate?.invoke() == true,
            folder == null && homeFolder == null && gestures.menu == null && gestures.drag == null &&
                editingFolder == null && categoryEditor == null && !lensArmed && updateWelcome == null,
            reminderWidgetTasksAvailable(),
        )
        fun companionState() = CompanionPolicy.State(
            !uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION && companionEnabled, !outsideCompanionVisible && companionResumed && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
            companionUnlocked(),
            runCatching { LauncherEnvironment.current(guardianContext) == LauncherEnvironment.NORMAL }.getOrDefault(false),
            surface == LauncherSurface.HOME && !intelligenceSelectedAcrossDisplays &&
                !(if (isInner) innerGuardian else coverGuardian) &&
                companionPagerGate?.invoke() == true,
            !launcherProtected && sanctuaryStatus == null,
            folder == null && homeFolder == null && gestures.menu == null && gestures.drag == null &&
                editingFolder == null && categoryEditor == null && !lensArmed && updateWelcome == null,
            intelligence != null && companionForegroundAllowed(),
        )
        LauncherDefaultHomePrompt(
            defaultHomeUi,
            safeSurface = surface == LauncherSurface.HOME && !librarySelected && !guardianSelected && folder == null && editingFolder == null &&
                gestures.menu == null && activeDrag == null,
            actions = actions,
        )
        LaunchedEffect(activeDrag == null) {
            if (activeDrag == null) dragPageRequest = null
        }
        val edge = activeDrag?.position?.let { position ->
            if (surface != LauncherSurface.HOME || librarySelected ||
                position.y !in gestures.pageBounds.top..gestures.pageBounds.bottom) 0
            else when {
                position.x in 0f..edgeWidth -> if (rightToLeft) 1 else -1
                position.x in (screenWidth - edgeWidth)..screenWidth.toFloat() -> if (rightToLeft) -1 else 1
                else -> 0
            }
        } ?: 0
        LaunchedEffect(edge, currentPage, gestures) {
            val next = currentPage + edge
            if (edge != 0 && next in layout.pages.indices) {
                delay(550)
                dragPageRequest = next
            }
        }

        // Counts are one privacy-gated source for Home, dock, open folders and the App Library.
        // The Companion's settled-page gate is not an unread-display permission.
        val unreadSurface = surface in setOf(LauncherSurface.HOME, LauncherSurface.DRAWER, LauncherSurface.LIBRARY)
        val badgeSurface = unreadSurface && !launcherProtected &&
            sanctuaryStatus == null && environment == LauncherEnvironment.NORMAL && !guardianSelected &&
            !intelligenceSelected && !lensArmed
        val unreadCounts = rememberLauncherUnreadCounts(badgeSurface)
        val notificationBadges = rememberLauncherNotificationBadges(badgeSurface)
        val capturedUnreadMode = LauncherCapturedUnreadBadgePreference.observe(LocalContext.current)
        CompositionLocalProvider(LocalNotificationSwipe provides openNotifications,
            LocalIntegratedHomeStatus provides (integratedStatus && homeVisible),
            LocalLauncherUnreadCounts provides unreadCounts,
            LocalLauncherNotificationBadges provides notificationBadges,
            LocalLauncherCapturedUnreadMode provides capturedUnreadMode) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { rootCoordinates = it }.launcherIconPointer(
            gestures,
            findSource = { position ->
                // Do not synchronously query authority during unrelated Home touch events.
                val hitCompanion = companionBubbleBounds?.takeIf { it.contains(position) }
                    ?: companionPanelBounds?.takeIf { it.contains(position) }
                val companionOwnsPointer = hitCompanion?.let { bounds ->
                    CompanionPolicy.ownsPointer(companionState(), bounds.left, bounds.top, bounds.right, bounds.bottom,
                        position.x, position.y)
                } == true
                if (companionOwnsPointer || lensArmed || folder != null || gestures.menu != null ||
                    (surface == LauncherSurface.HOME && (guardianSelected || intelligenceSelected))) null
                else when (surface) {
                    LauncherSurface.HOME -> gestures.sourceAt(position, currentPage, drawer = librarySelected,
                        includeDock = false)
                    LauncherSurface.DRAWER, LauncherSurface.LIBRARY -> gestures.sourceAt(position, currentPage, drawer = true)
                    else -> null
                }
            },
            startDrag = {
                if (librarySelected || surface == LauncherSurface.DRAWER || surface == LauncherSurface.LIBRARY) {
                    keyboard?.hide()
                    focusManager.clearFocus(force = true)
                }
                if (librarySelected) {
                    // Keep Library selection and search results until the pager actually reaches Home.
                    dragPageRequest = if (libraryEntry == LauncherLibraryEntry.PAGER) layout.pages.lastIndex else currentPage
                }
                if (surface == LauncherSurface.DRAWER || surface == LauncherSurface.LIBRARY) {
                    homeFolder = null
                    category = null
                    showHome()
                    query = ""
                }
            },
            drop = { position ->
                val origin = gestures.drag?.origin
                if (origin != null && surface == LauncherSurface.HOME) {
                    gestures.targetAt(layout, pageForDrop(), position, rowTolerance)?.let { target ->
                        val next = place(origin, target.drop)
                        if (next != state) actions.save(next)
                    }
                }
            },
        )) {
            when (surface) {
                LauncherSurface.HOME -> key(isInner, homeGeneration, guardianOptions.showPage, intelligence != null) {
                    LauncherHome(
                        state, layout, wide, currentPage, appsByComponent, decisions, actions, launcherProtected,
                        onPage = updatePage, onDrawer = { search -> if (!lensRepeat) openDrawer(search) },
                        onSettings = { if (!lensRepeat) surface = LauncherSurface.SETTINGS },
                        onControlCentre = if (showSystems && NovaSystemId.CONTROL in availableSystems) {
                            { if (!lensRepeat) openSystems(NovaSystemId.CONTROL); Unit }
                        } else null,
                        onEdit = { if (!lensRepeat) openHomeEditor() },
                        onItem = { if (!lensRepeat) open(it) },
                        onFolder = { item, slot -> if (!lensRepeat) open(item, slot, isInner) },
                        gestures = gestures,
                        dragPageRequest = dragPageRequest.takeIf { activeDrag != null },
                        librarySelected = librarySelected,
                        onLibrarySelected = { selected ->
                            selectLibrary(if (selected) libraryEntry ?: LauncherLibraryEntry.PAGER else null)
                        },
                        onLibraryBack = ::handleLibraryBack,
                        libraryPage = { goBack ->
                            LauncherLibrary(
                                state.appearance, groups, libraryCategory, libraryQuery, ::setLibraryQuery,
                                onCategory = ::setLibraryCategory, onBack = goBack,
                                onDrawer = {
                                    if (libraryEntry == LauncherLibraryEntry.DRAWER) selectLibrary(null)
                                    openDrawer()
                                },
                                onApp = { actions.launchApp(it.component) }, decisions = decisions, gestures = gestures,
                                recentHistoryEnabled = smartState?.mode != LauncherTrackingMode.OFF,
                                pinnedApps = smartState?.pinnedApps(smartApps).orEmpty(),
                                pinnedCategories = libraryPins,
                                searchApps = searchApps,
                                searchLaunchCounts = searchLaunchCounts,
                                embedded = true,
                            )
                        },
                        showHomeRecents = smartState?.showHomeRecents != false,
                        showSuggestions = smartState?.showSuggestions != false,
                        smartMembers = ::members,
                        smartFolderPresentation = smartFolderPresentation,
                        sanctuaryStatus = sanctuaryStatus,
                        isAppVisible = { canDisplay(it) },
                        animateDockEntrance = animateDockOnReturn,
                        drawerDockProgress = { drawerDockEntrance.value },
                        intelligenceSelected = intelligenceSelected,
                        onIntelligenceSelected = { intelligenceSelectedAcrossDisplays = it },
                        onCompanionPagerGate = { companionPagerGate = it },
                        normalControlsPaused = lensRepeat && lensArmed,
                        showLensHold = repeatLensAllowed && !lensArmed,
                        onLensHold = {
                            if (!lensArmed && repeatLensLiveEligible()) {
                                lensRepeatWide = wide
                                lensRepeat = true
                                lensArmed = true
                            }
                        },
                        lensHoldAllowed = { !lensArmed && repeatLensLiveEligible() },
                        reminderWidgetVisible = reminderWidgetOptedIn && reminderWidgetCanOpen(),
                        reminderWidgetAllowed = ::reminderWidgetCanOpen,
                        reminderWidgetOpen = { actions.launchApp(reminderTasksComponent) },
                        intelligencePage = intelligence?.let { bridge ->
                            { active ->
                                // The adjacent page has no shortcuts, launch authority or private data to load.
                                val approved = if (!active) emptyList() else {
                                    val nominated = remember(layout) {
                                        (layout.pages.flatten() + layout.dock).flatMap { item ->
                                            when (item) {
                                                is LauncherItem.App -> listOf(item.component)
                                                is LauncherItem.Folder -> item.apps
                                                else -> emptyList()
                                            }
                                        }.toSet()
                                    }
                                    apps.filter {
                                        it.component in nominated && !it.packageName.startsWith("nova:") && it.packageName != context.packageName &&
                                            decisions.forLauncherApp(it)?.canLaunch == true
                                    }.map { IntelligenceApp(it.label, it.component) }
                                }
                                IntelligenceScreen(
                                    active = active,
                                    guardianVisible = guardianOptions.showPage,
                                    protectedBySanctuary = launcherProtected,
                                    openPrivate = bridge.openPrivate,
                                    openPrivateAt = bridge.openPrivateAt,
                                    openDestination = bridge.openDestination,
                                    apps = approved,
                                    openApp = { component ->
                                        if (approved.none { it.component == component }) false
                                        else {
                                            actions.launchApp(component)
                                            true
                                        }
                                    },
                                    openEvidence = bridge.openEvidence,
                                    conversation = intelligenceConversation,
                                )
                            }
                        },
                        guardianSelected = guardianSelected,
                        onGuardianSelected = ::selectGuardian,
                        guardianPage = if (guardianOptions.showPage) {
                            { active ->
                                GuardianHome(guardianOptions, sanctuaryStatus, apps, decisions, active = active,
                                    onSettings = {
                                        guardianSettingsFromHome = true
                                        surface = LauncherSurface.GUARDIAN_SETTINGS
                                    },
                                    onSanctuary = actions.openSanctuary,
                                    onDiagnostics = {
                                        guardianDiagnosticsReturn = LauncherSurface.HOME
                                        surface = LauncherSurface.GUARDIAN_DIAGNOSTICS
                                    })
                            }
                        } else null,
                    )
                }
                LauncherSurface.DRAWER -> LauncherDrawer(
                    state.copy(launchCounts = searchLaunchCounts),
                    layout, wide, query, { query = it }, searchRequested,
                    visibleApps, shortcuts, decisions,
                    onBack = { showHome(animateDock = true) },
                    onApp = { actions.launchApp(it.component) },
                    onShortcut = actions.launchShortcut,
                    onFolder = { open(it, layout.uniqueFolderSlot(it), isInner) },
                    gestures = gestures,
                    onLibrary = {
                        query = ""
                        selectLibrary(LauncherLibraryEntry.DRAWER)
                        showHome()
                    },
                    searchApps = searchApps,
                )
                LauncherSurface.LIBRARY -> {
                    val opened = homeFolder
                    val activeGroups = if (opened == null) groups else listOf(
                        LauncherLibraryGroup(opened.category, members(opened))
                    )
                    LauncherLibrary(
                        state.appearance, activeGroups, category, query, { query = it },
                        onCategory = { category = it }, onBack = ::closeLibrary, onDrawer = { openDrawer() },
                        onApp = { actions.launchApp(it.component) }, decisions = decisions, gestures = gestures,
                        recentHistoryEnabled = smartState?.mode != LauncherTrackingMode.OFF,
                        categoryTitle = opened?.name,
                        pinnedApps = smartState?.pinnedApps(smartApps).orEmpty(),
                        pinnedCategories = libraryPins,
                        searchApps = if (opened == null) searchApps else {
                            val scopedApps = activeGroups.flatMap { it.apps } + smartState?.pinnedApps(smartApps).orEmpty()
                            scopedApps.filter { canDisplay(it.component, appVisibility.hideFromSearch) }
                        },
                        searchLaunchCounts = searchLaunchCounts,
                    )
                }
                LauncherSurface.LIBRARY_SETTINGS -> GuardianTheme {
                    LauncherPanel("App Library", { surface = LauncherSurface.SETTINGS }) {
                        Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 680.dp).fillMaxWidth()
                                .weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            smartSettings?.let { settings -> NovaCompactCard {
                                Column(Modifier.padding(8.dp)) { settings(smartApps) }
                            } }
                            NovaCompactSection("Categories and folders") {
                                if (!launcherProtected) LauncherLibraryPinSettings(libraryPins) { pins ->
                                    if (identitySettings.setLibraryPins(pins)) libraryPins = pins
                                }
                                actions.setSmartFolderPresentation?.let { selectMode ->
                                    Column(Modifier.padding(8.dp)) { LauncherSmartFolderModeSetting(smartFolderPresentation, selectMode) }
                                }
                                val next = layout.withSmartFolderTemplate(
                                    onlyIfEmpty = false,
                                    capacity = state.appearance.gridFor(wide).let { it.columns(wide) * it.rows },
                                )
                                NovaCompactDivider()
                                NovaCompactRow("Add or restore smart folders on Home page two",
                                    enabled = next != layout, onClick = { edit(next) })
                            }
                        }
                    }
                }
                LauncherSurface.GUARDIAN_DIAGNOSTICS -> GuardianTheme {
                    NotificationCompatibilityScreen(
                        allowPermissionChanges = !launcherProtected, onBack = ::closeGuardianDiagnostics,
                    )
                }
                LauncherSurface.GUARDIAN_SETTINGS -> GuardianTheme {
                    GuardianHomeSettings(
                        guardianOptions,
                        onChange = {
                            if (!it.showPage) { coverGuardian = false; innerGuardian = false }
                            guardianOptions = it
                            it.save(guardianContext)
                        },
                        onBack = ::closeGuardianSettings,
                        onDiagnostics = {
                            guardianDiagnosticsReturn = LauncherSurface.GUARDIAN_SETTINGS
                            surface = LauncherSurface.GUARDIAN_DIAGNOSTICS
                        },
                    )
                }
                LauncherSurface.SETTINGS -> GuardianTheme {
                    LauncherSettings(
                        state, decisions, visibleApps, actions, isDefaultHome, outsideProtection, launcherProtected,
                        onBack = { showHome() },
                        onEdit = ::openHomeEditor,
                        category = launcherSettingsCategory,
                        onCategory = { launcherSettingsCategory = it },
                        onLibrarySettings = { surface = LauncherSurface.LIBRARY_SETTINGS },
                        onGuardianSettings = {
                            guardianSettingsFromHome = false
                            surface = LauncherSurface.GUARDIAN_SETTINGS
                        },
                        onNotificationCompatibility = {
                            guardianDiagnosticsReturn = LauncherSurface.SETTINGS
                            surface = LauncherSurface.GUARDIAN_DIAGNOSTICS
                        },
                        defaultHomeUi = defaultHomeUi,
                        showNotificationBar = showNotificationBar,
                        onNotificationBarChange = onNotificationBarChange,
                        statusMode = statusMode,
                        onStatusModeChange = onStatusModeChange,
                        onRequestHomeSignalAccess = onRequestHomeSignalAccess.takeIf { integratedStatus },
                        onNovaSystems = if (showSystems) ({ openSystems(null); Unit }) else null,
                        onPermissions = if (showSystems) ({ openSystems(NovaSystemId.ACCESS); Unit }) else null,
                        lensZoom = lensZoom,
                        onLensZoom = {
                            lensZoom = it
                            lensPreferences.edit().putFloat("zoom", it).apply()
                        },
                        armLens = if (canArmLens) ::armLens else null,
                        lensHomeShortcut = lensHomeShortcut,
                        onLensHomeShortcut = { selected ->
                            if ((!selected || canArmLens) && runCatching {
                                    lensPreferences.edit().putBoolean("home-shortcut", selected).commit()
                                }.getOrDefault(false)) {
                                lensHomeShortcut = selected
                                if (!selected) retireLens()
                            }
                        },
                        companionEnabled = companionEnabled.takeIf { !uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION && intelligence != null && novaSystems != null },
                        companionAvailable = !launcherProtected && sanctuaryStatus == null && companionForegroundAllowed(),
                        onCompanionEnabled = { enabled ->
                            if (!uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION && !launcherProtected && sanctuaryStatus == null && companionForegroundAllowed() &&
                                runCatching { companionPreferences.edit().putBoolean("enabled", enabled).commit() }.getOrDefault(false)) {
                                companionEnabled = enabled
                            }
                        },
                        reminderWidgetEnabled = reminderWidgetOptedIn.takeIf { !uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION },
                        reminderWidgetAvailable = reminderWidgetSettingAllowed(),
                        onReminderWidgetEnabled = { enabled ->
                            LauncherReminderWidgetPreference.set(guardianContext, enabled, ::reminderWidgetSettingAllowed)
                        },
                        wide = wide,
                    )
                }
                LauncherSurface.SYSTEMS -> if (showSystems && novaSystems != null) {
                    NovaSystemsPanel(novaSystemFeatures, systemPage, NovaSystemHost(
                        state, apps, decisions, actions, wide, availableSystems, ::closeSystems, ::openSystems, novaSystems,
                        armLens = if (canArmLens) ::armLens else null,
                        enterEnvironment = { selected ->
                            if (novaSystems.foregroundAllowed()) {
                                if (systemPage != NovaSystemId.WORKING) showHome()
                                selected.activate(context)
                            }
                        },
                    ))
                }
                LauncherSurface.EDIT -> {
                    var editInner by rememberSaveable { mutableStateOf(isInner) }
                    val targetInner = editInner && state.separateDisplays
                    val editable = state.layout(targetInner)
                    val active = (if (targetInner) innerPage else coverPage).coerceIn(editable.pages.indices)
                    LauncherLayoutEditor(
                        state, editable, targetInner, active, apps.filter { canDisplay(it.component) }, decisions,
                        onEdit = { updated ->
                            if (!launcherProtected && !state.homeOptions.layoutLocked &&
                                (!state.dockOptions.locked || updated.dock == editable.dock)) {
                                actions.save(state.withLayout(targetInner, updated))
                            }
                        },
                        onPage = { if (targetInner) innerPage = it else coverPage = it },
                        actions = actions,
                        onBack = ::closeEditor,
                        protectedBySanctuary = launcherProtected,
                        onDisplay = { editInner = it },
                        onThemes = if (showSystems && NovaSystemId.THEMES in availableSystems) {
                            { openSystems(NovaSystemId.THEMES); Unit }
                        } else null,
                        onSettings = { launcherSettingsCategory = null; surface = LauncherSurface.SETTINGS },
                    )
                }
            }

            folder?.let { opened ->
                val selected = opened.item
                val sourceLayout = state.layout(opened.inner)
                val slot = opened.slot
                val mayEdit = !launcherProtected && slot != null &&
                    (if (slot.page != null) !state.homeOptions.layoutLocked else !state.dockOptions.locked) &&
                    sourceLayout.itemsAt(slot.page)?.getOrNull(slot.index) == selected
                val preferences = remember(context, opened, state.appearance.studio.folder) {
                    state.appearance.studio.folder ?: LauncherFolderAppearance.read(context)
                }
                LauncherFolderPanel(
                    selected, appsByComponent, { canDisplay(it) }, decisions, state.appearance, preferences,
                    onLaunch = { component ->
                        folder = null
                        actions.launchApp(component)
                    },
                    onDismiss = { folder = null },
                    onSave = if (mayEdit && slot != null) { replacement ->
                        val next = sourceLayout.replaceFolderAt(slot, selected, replacement)
                        if (next != null && (next == sourceLayout || actions.save(state.withLayout(opened.inner, next)))) {
                            folder = if (replacement.apps.size >= 2) opened.copy(item = replacement) else null
                            true
                        } else false
                    } else null,
                    onMoveOut = if (mayEdit && slot != null) { component ->
                        val next = sourceLayout.moveFolderMemberOut(slot, selected, component)
                        if (next != null && actions.save(state.withLayout(opened.inner, next))) {
                            folder = null
                            true
                        } else false
                    } else null,
                )
            }
            editingFolder?.let { (slot, item) ->
                LauncherSmartFolderEditor(item, smartApps, decisions, onSave = { replacement ->
                    val items = layout.itemsAt(slot.page)
                    if (items?.getOrNull(slot.index) == item) {
                        edit(layout.withItemsAt(slot.page, items.mapIndexed { index, value ->
                            if (index == slot.index) replacement else value
                        }))
                    }
                    editingFolder = null
                }, onDismiss = { editingFolder = null })
            }
            gestures.menu?.let { anchor ->
                val component = (anchor.origin.item as? LauncherItem.App)?.component
                val app = component?.let(appsByComponent::get)
                if (component == null || app != null && (canDisplay(component) ||
                    ((libraryQuery.isNotBlank() || query.isNotBlank()) && canDisplay(component, appVisibility.hideFromSearch)))) {
                    LauncherIconMenu(
                        anchor, app, state.positionedLayout(wide, setOfNotNull(anchor.origin.slot?.page, currentPage)),
                        currentPage, state.appearance.dock != LauncherDock.HIDDEN,
                        launcherProtected, actions,
                        dismiss = gestures::dismissMenu,
                        open = { open(anchor.origin.item, anchor.origin.slot, isInner) },
                        editHome = ::openHomeEditor,
                        save = ::edit,
                        onEditSmartFolder = { slot, item -> editingFolder = slot to item },
                        recentPinned = component != null && component in smartState?.pinned.orEmpty(),
                        dockLocked = state.dockOptions.locked,
                        onEditCategory = { categoryEditor = it },
                    )
                } else {
                    LaunchedEffect(anchor) { gestures.dismissMenu() }
                }
            }
            categoryEditor?.takeUnless { launcherProtected }?.let { app ->
                LauncherCategoryEditor(app, categoryOverrides[app.component], onSelect = { selected ->
                    if (identitySettings.saveCategoryOverride(app.component, selected)) {
                        categoryOverrides = identitySettings.categoryOverrides()
                        categoryEditor = null
                    }
                }, onDismiss = { categoryEditor = null })
            }
            val companionBridge = intelligence
            if (companionBridge != null && CompanionPolicy.canShow(companionState())) {
                key(homeGeneration, isInner, wide) {
                    NovaCompanion(
                        canNavigate = { destination ->
                            CompanionPolicy.canNavigate(companionState(), destination) &&
                                (destination !in setOf(CompanionPolicy.Destination.ASK_NOVA, CompanionPolicy.Destination.BRIEFING) ||
                                    companionBridge.openPrivateAt != null) &&
                                (destination != CompanionPolicy.Destination.NEW_REMINDER || companionBridge.openReminderDraft != null) &&
                                (destination != CompanionPolicy.Destination.MESSAGES || companionBridge.openMessages != null)
                        },
                        onDestination = { destination ->
                            if (!CompanionPolicy.canNavigate(companionState(), destination)) false
                            else when (destination) {
                                CompanionPolicy.Destination.NEW_REMINDER -> companionBridge.openReminderDraft?.invoke() == true
                                CompanionPolicy.Destination.ASK_NOVA -> companionBridge.openPrivateAt?.let { it(IntelligenceTab.ASK_NOVA); true } ?: false
                                CompanionPolicy.Destination.BRIEFING -> companionBridge.openPrivateAt?.let { it(IntelligenceTab.BRIEFING); true } ?: false
                                CompanionPolicy.Destination.GUARDIAN -> companionBridge.openDestination(IntelligenceDestination.GUARDIAN)
                                CompanionPolicy.Destination.HELD -> companionBridge.openDestination(IntelligenceDestination.HELD)
                                CompanionPolicy.Destination.MESSAGES -> companionBridge.openMessages?.invoke() == true
                                CompanionPolicy.Destination.NOTES -> companionBridge.openDestination(IntelligenceDestination.NOTES)
                                CompanionPolicy.Destination.TASKS -> companionBridge.openDestination(IntelligenceDestination.TASKS)
                                CompanionPolicy.Destination.CALENDAR -> companionBridge.openDestination(IntelligenceDestination.CALENDAR)
                                CompanionPolicy.Destination.NOTIFICATIONS -> companionBridge.openDestination(IntelligenceDestination.NOTIFICATIONS)
                            }
                        },
                        signalSurfaceAllowed = { CompanionPolicy.canShow(companionState()) },
                        onSignalReview = companionBridge.openNotificationReminderReview,
                        onMessageAssistant = companionBridge.openMessageAssistant,
                        modifier = Modifier.absoluteOffset {
                            IntOffset(companionMargin + (companionX * companionTravelX).roundToInt(),
                                companionMargin + (companionY * companionTravelY).roundToInt())
                        },
                        onBubblePositioned = { child -> companionBubbleBounds = companionBounds(child) },
                        onPanelPositioned = { child -> companionPanelBounds = companionBounds(child) },
                        panelMaxHeight = companionPanelMaxHeight,
                        onStartSide = companionOnStart,
                        onMoveSide = {
                            if (CompanionPolicy.canShow(companionState())) {
                                companionX = if (companionX < .5f) 1f else 0f
                                saveCompanionPlacement()
                            }
                        },
                        onMoveBy = { dx, dy ->
                            if (CompanionPolicy.canShow(companionState())) {
                                companionX = safeFraction(companionX + dx / companionTravelX, companionX)
                                companionY = safeFraction(companionY + dy / companionTravelY, companionY)
                            }
                        },
                        onMoveEnd = { if (CompanionPolicy.canShow(companionState())) saveCompanionPlacement() },
                    )
                }
            }
            if (lensArmed && canArmLens && homeVisible && folder == null && gestures.menu == null &&
                (!lensRepeat || (repeatLensAllowed && lensRepeatWide == wide))) {
                NovaLensOverlay(lensZoom, onDismiss = ::retireLens, repeatMode = lensRepeat,
                    stillEligible = { lensArmed && canArmLens && homeVisible &&
                        (!lensRepeat || (repeatLensLiveEligible() && lensRepeatWide == wide)) })
            }
            if (surface == LauncherSurface.HOME && activeDrag != null &&
                (activeDrag.origin.item as? LauncherItem.App)?.let { canDisplay(it.component) } != false
            ) {
                val app = (activeDrag.origin.item as? LauncherItem.App)?.let { appsByComponent[it.component] }
                val preview = gestures.targetAt(layout, pageForDrop(), activeDrag.position, rowTolerance)
                    ?.takeIf { place(activeDrag.origin, it.drop) != state }
                LauncherDragOverlay(activeDrag, preview, app, launcherAccent(state.appearance),
                    app?.let { decisions.forLauncherApp(it)?.canLaunch == false } == true)
            }
        }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LauncherHome(
    state: NovaLauncherState,
    layout: LauncherLayout,
    wide: Boolean,
    currentPage: Int,
    apps: Map<String, LauncherApp>,
    decisions: Map<String, Decision>,
    actions: LauncherUiActions,
    protectedBySanctuary: Boolean,
    onPage: (Int) -> Unit,
    onDrawer: (Boolean) -> Unit,
    onSettings: () -> Unit,
    onEdit: () -> Unit,
    onItem: (LauncherItem) -> Unit,
    gestures: LauncherIconGestures,
    onFolder: ((LauncherItem.Folder, LauncherSlot) -> Unit)? = null,
    dragPageRequest: Int?,
    librarySelected: Boolean = false,
    onLibrarySelected: (Boolean) -> Unit = {},
    onLibraryBack: () -> Boolean = { false },
    libraryPage: (@Composable (goBack: () -> Unit) -> Unit)? = null,
    showHomeRecents: Boolean = true,
    showSuggestions: Boolean = true,
    smartMembers: (LauncherItem.SmartFolder) -> List<LauncherApp> = { emptyList() },
    smartFolderPresentation: LauncherSmartFolderPresentation = LauncherSmartFolderPresentation.AUTOMATIC,
    sanctuaryStatus: LauncherSanctuaryStatus? = null,
    isAppVisible: (String) -> Boolean = apps::containsKey,
    animateDockEntrance: Boolean = false,
    guardianSelected: Boolean = false,
    onGuardianSelected: (Boolean) -> Unit = {},
    guardianPage: (@Composable (Boolean) -> Unit)? = null,
    intelligenceSelected: Boolean = false,
    onIntelligenceSelected: (Boolean) -> Unit = {},
    intelligencePage: (@Composable (active: Boolean) -> Unit)? = null,
    onControlCentre: (() -> Unit)? = null,
    onCompanionPagerGate: ((() -> Boolean)?) -> Unit = {},
    normalControlsPaused: Boolean = false,
    showLensHold: Boolean = false,
    onLensHold: () -> Unit = {},
    lensHoldAllowed: () -> Boolean = { false },
    reminderWidgetVisible: Boolean = false,
    reminderWidgetAllowed: () -> Boolean = { false },
    reminderWidgetOpen: () -> Unit = {},
    drawerDockProgress: (() -> Float)? = null,
) {
    DisposableEffect(gestures) { onDispose { gestures.clearHome() } }
    val pages = layout.pages.ifEmpty { listOf(listOf(LauncherItem.Workspace)) }
    val intelligenceIndex = 0.takeIf { intelligencePage != null }
    val guardianIndex = (if (intelligenceIndex == null) 0 else 1).takeIf { guardianPage != null }
    val firstHome = listOfNotNull(intelligenceIndex, guardianIndex).size
    val libraryIndex = firstHome + pages.size
    val initialPage = when {
        intelligenceSelected && intelligenceIndex != null -> intelligenceIndex
        guardianSelected && guardianIndex != null -> guardianIndex
        librarySelected && libraryPage != null -> libraryIndex
        else -> firstHome + currentPage.coerceIn(0, pages.lastIndex)
    }
    val pager = rememberPagerState(initialPage = initialPage) { libraryIndex + if (libraryPage == null) 0 else 1 }
    DisposableEffect(pager, firstHome, libraryIndex, libraryPage != null) {
        onCompanionPagerGate {
            !pager.isScrollInProgress && pager.currentPage == pager.settledPage &&
                pager.currentPage in firstHome until (libraryIndex + if (libraryPage != null) 1 else 0)
        }
        onDispose { onCompanionPagerGate(null) }
    }
    val scope = rememberCoroutineScope()
    val motion = state.appearance.studio.motion
    val footerEntrance = remember { Animatable(if (animateDockEntrance && motion != LauncherMotion.REDUCED) 0f else 1f) }
    LaunchedEffect(footerEntrance, motion, drawerDockProgress != null) {
        if (drawerDockProgress == null) {
            if (motion == LauncherMotion.REDUCED) footerEntrance.snapTo(1f)
            else if (footerEntrance.value < 1f) footerEntrance.animateTo(1f, tween(durationMillis = motion.milliseconds))
        }
    }
    val focus = LocalFocusManager.current
    val atLibrary = libraryPage != null && pager.settledPage == libraryIndex
    val atGuardian = pager.settledPage == guardianIndex
    val atIntelligence = pager.settledPage == intelligenceIndex
    val goBackFromLibrary: () -> Unit = {
        focus.clearFocus()
        if (!onLibraryBack()) scope.launch { pager.moveForTheme(libraryIndex - 1, motion) }
    }
    BackHandler(enabled = atLibrary, onBack = goBackFromLibrary)
    BackHandler(enabled = atGuardian || atIntelligence) { scope.launch { pager.moveForTheme(firstHome, motion) } }
    LaunchedEffect(dragPageRequest) {
        if (dragPageRequest != null && dragPageRequest in pages.indices) {
            // A search focus change can scroll the pager while the footer is being remeasured.
            // Request the drop page in that measurement and cancel any competing scroll.
            pager.requestScrollToPage(firstHome + dragPageRequest)
        }
    }
    LaunchedEffect(pager.settledPage, atLibrary, atGuardian, atIntelligence) {
        if (!atLibrary && !atGuardian && !atIntelligence) {
            if (librarySelected) focus.clearFocus()
            onPage((pager.settledPage - firstHome).coerceIn(0, pages.lastIndex))
        }
        onGuardianSelected(atGuardian)
        onIntelligenceSelected(atIntelligence)
        onLibrarySelected(atLibrary)
    }
    val appearance = state.appearance
    val accent = launcherAccent(appearance)
    val context = LocalContext.current
    val notificationsAvailable = LocalNotificationSwipe.current != null
    val activeGesture by rememberUpdatedState(
        if (notificationsAvailable) state.workspaceGesture.workspaceShortcutGesture() else state.workspaceGesture,
    )
    val openWorkspace by rememberUpdatedState(actions.openWorkspace)
    val openDrawer by rememberUpdatedState(onDrawer)
    val editLayout by rememberUpdatedState(onEdit)
    fun visible(item: LauncherItem) = item.visibleOnHome(isAppVisible, showHomeRecents, showSuggestions)

    BoxWithConstraints(Modifier.fillMaxSize().testTag(if (wide) "nova-launcher-inner" else "nova-launcher-cover")
        .then(if (normalControlsPaused) Modifier.clearAndSetSemantics {
            contentDescription = "Home controls paused while Nova Lens is active"
        } else Modifier)) {
        val compact = maxHeight < 530.dp
        val largeLandscape = wide && compact
        val builtin = when (appearance.wallpaper) {
            LauncherWallpaper.OCEAN -> "Aurora"
            LauncherWallpaper.MIDNIGHT -> "Midnight"
            LauncherWallpaper.PLUM -> "Dusk"
            LauncherWallpaper.DEVICE -> null
        }
        // The backdrop belongs to the pager, not to each page. A reversible library
        // fraction avoids snapping wallpaper/snow or leaving the background blurred.
        val libraryFraction = if (libraryPage == null) 0f else
            (pager.currentPage + pager.currentPageOffsetFraction - (libraryIndex - 1)).coerceIn(0f, 1f)
        Box(Modifier.fillMaxSize().blur(12.dp * libraryFraction)) {
            if (appearance.christmasPalette == LauncherChristmasPalette.OFF) {
                if (builtin == null) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .37f + .15f * libraryFraction)))
                else WallpaperSurface(Wallpaper(builtin = builtin), context.filesDir, Modifier.fillMaxSize())
            }
            LauncherChristmasWallpaper(appearance, Modifier.fillMaxSize(),
                animate = !protectedBySanctuary && !normalControlsPaused && gestures.drag == null)
        }
        Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)
            .background(Color.Black.copy(alpha = .54f)))

        CompositionLocalProvider(LocalContentColor provides Color.White) {
            LauncherPagerAndFooter(
                modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                footerReveal = {
                    val position = pager.currentPage + pager.currentPageOffsetFraction
                    val left = (guardianIndex ?: intelligenceIndex)
                        ?.let { (position - it).coerceIn(0f, 1f) } ?: 1f
                    val right = if (libraryPage == null) 1f else (libraryIndex - position).coerceIn(0f, 1f)
                    minOf(left, right)
                },
                pagerContent = { footerHeight ->
                HorizontalPager(
                    pager,
                    Modifier.fillMaxSize().testTag("launcher-home-pages"),
                    key = {
                        when {
                            it == intelligenceIndex -> "intelligence"
                            it == guardianIndex -> "guardian"
                            it == libraryIndex -> "app-library"
                            else -> "home-${it - firstHome}"
                        }
                    },
                    userScrollEnabled = gestures.drag == null && !normalControlsPaused,
                    // Intelligence/Guardian still receive active=false until settled; no
                    // private reads or launch capability are granted merely by precomposition.
                    beyondViewportPageCount = 1,
                ) { page ->
                    if (page == intelligenceIndex) {
                        // The incoming Intelligence shell contains only static briefing text.
                        // Expose its accessibility semantics when actually onscreen, not when
                        // merely retained by beyondViewportPageCount. Private/actionable content
                        // still requires the existing settled-page gate below.
                        val previewVisible by remember(pager, page) {
                            derivedStateOf { pager.layoutInfo.visiblePagesInfo.any { it.index == page } }
                        }
                        Box(Modifier.fillMaxSize().then(if (atIntelligence || previewVisible) Modifier else Modifier.clearAndSetSemantics {})) {
                            intelligencePage?.invoke(atIntelligence)
                        }
                        return@HorizontalPager
                    }
                    if (page == guardianIndex) {
                        Box(Modifier.fillMaxSize().then(if (atGuardian) Modifier else Modifier.clearAndSetSemantics {})) {
                            guardianPage?.invoke(atGuardian)
                        }
                        return@HorizontalPager
                    }
                    if (page == libraryIndex) {
                        Box(Modifier.fillMaxSize().then(if (atLibrary) Modifier else Modifier.clearAndSetSemantics {})) {
                            CompositionLocalProvider(LocalLauncherPagerPageActive provides atLibrary) {
                                libraryPage?.invoke(goBackFromLibrary)
                            }
                        }
                        return@HorizontalPager
                    }
                    val index = page - firstHome
                    val activePage = pager.settledPage == page
                    var homeMenu by remember(index) { mutableStateOf(false) }
                    val notificationSwipeAllowed = activePage && !normalControlsPaused && !homeMenu &&
                        gestures.drag == null && gestures.menu == null
                    val canEditHome = !state.homeOptions.layoutLocked && !protectedBySanctuary
                    val canAddWidget = canEditHome
                    val openBackgroundEditor by rememberUpdatedState<() -> Unit>({
                        if (activePage && !normalControlsPaused) {
                            if (canEditHome) editLayout() else homeMenu = true
                        }
                    })
                    val widgetsForPage: () -> Unit = {
                        val inner = wide && state.separateDisplays
                        actions.addWidgetAt?.invoke(inner, index) ?: actions.addWidget(inner)
                    }
                    // Reserve the complete dock/footer on Home pages only. Its exit/entry
                    // animation no longer remeasures the grid, clock or widgets mid-swipe.
                    Column(Modifier.fillMaxSize().then(if (activePage) Modifier else Modifier.clearAndSetSemantics {})
                        .padding(horizontal = if (wide) 26.dp else 14.dp)
                        .padding(bottom = footerHeight)) {
                        Box {
                            if (state.homeOptions.showHeader) {
                                LauncherHeader(protectedBySanctuary, actions, { onDrawer(true) }, onSettings,
                                    onEdit.takeIf { canEditHome }, onControlCentre, widgetsForPage.takeIf { canAddWidget },
                                    notificationGestureEnabled = notificationSwipeAllowed)
                            }
                            DropdownMenu(expanded = homeMenu, onDismissRequest = { homeMenu = false }) {
                                if (canEditHome) DropdownMenuItem(text = { Text("Edit Home") }, onClick = {
                                    homeMenu = false
                                    editLayout()
                                })
                                if (canAddWidget) DropdownMenuItem(text = { Text("Widgets") }, onClick = {
                                    homeMenu = false
                                    widgetsForPage()
                                })
                                DropdownMenuItem(text = { Text("Launcher settings") }, onClick = {
                                    homeMenu = false
                                    onSettings()
                                })
                            }
                        }
                        fun reminderWidgetPageAllowed() = index == layout.startPage &&
                            pager.currentPage == page && pager.settledPage == page && !pager.isScrollInProgress &&
                            !protectedBySanctuary && !normalControlsPaused && !homeMenu
                        // These Home surfaces used to be gaps between the header and grid
                        // detectors. Keep their taps, but let a deliberate downward drag
                        // open Nova notifications just like the rest of the Home page.
                        Column(Modifier.fillMaxWidth().novaNotificationSwipe(
                            enabled = notificationSwipeAllowed, atTop = { !pager.isScrollInProgress },
                        )) {
                            if (state.homeOptions.showSanctuaryBanner) {
                                LauncherSanctuaryStatusCard(sanctuaryStatus, expanded = wide && !compact,
                                    onOpen = actions.openSanctuary)
                            }
                            if (state.drawer.search != LauncherSearchPlacement.DRAWER) {
                                OutlinedButton(
                                    onClick = { onDrawer(true) },
                                    modifier = Modifier.testTag("launcher-home-search-button"),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = .5f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                ) {
                                    Icon(Icons.Default.Search, null, Modifier.size(17.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Search apps")
                                }
                            }
                            if (reminderWidgetVisible && reminderWidgetPageAllowed()) {
                                LauncherReminderHomeWidget(
                                    allowed = { reminderWidgetPageAllowed() && reminderWidgetAllowed() },
                                    open = reminderWidgetOpen,
                                )
                            }
                        }
                        val widgetTouch = remember { WidgetTouchOrigin() }
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().novaNotificationSwipe(
                            enabled = notificationSwipeAllowed,
                            atTop = { !pager.isScrollInProgress },
                            widgetTouch = widgetTouch,
                        )) {
                            if (activePage) {
                                DisposableEffect(gestures, index) { onDispose { gestures.clearPageContent(index) } }
                            }
                            val pageModifier = Modifier.fillMaxSize().then(
                                if (activePage) Modifier.onGloballyPositioned {
                                    gestures.setPage(it)
                                    gestures.setPageContent(index, it)
                                } else Modifier,
                            )
                            val items = pages[index]
                            val widgets = state.widgets.filter { widget ->
                                widget.wide == (wide && state.separateDisplays) && widget.page == index
                            }
                            val pageHeight = maxHeight
                            val geometry = remember(state, wide, index) { state.homePage(wide, index) }
                            val showClock = state.homeOptions.showHeading && index == layout.startPage
                            val content: @Composable (Modifier) -> Unit = { modifier ->
                                BoxWithConstraints(modifier.fillMaxWidth()) {
                                    val gestureHeight = 32.dp.coerceAtMost(maxHeight / 5)
                                    val fittedCellHeight = launcherFittedHomeRowHeight(
                                        appearance, (maxHeight - gestureHeight).value, geometry.grid.rows,
                                        LocalDensity.current.fontScale,
                                    ).dp
                                    Column(Modifier.fillMaxWidth().clipToBounds()) {
                                        val drawWidget: @Composable (LauncherWidget) -> Unit = { widget ->
                                            key(widget.id) {
                                                val permitted = !protectedBySanctuary || apps.values.any { app ->
                                                    app.profileSerial == null && app.packageName == widget.provider.substringBefore('/') &&
                                                        decisions.forLauncherApp(app)?.canLaunch == true
                                                }
                                                if (permitted) {
                                                    CompositionLocalProvider(LocalLauncherPagerPageActive provides activePage, LocalLauncherMusicInnerDisplay provides wide) {
                                                        actions.renderWidget(widget, Modifier.fillMaxSize().recordWidgetTouch(widgetTouch))
                                                    }
                                                }
                                            }
                                        }
                                        if (items.isNotEmpty() || widgets.isNotEmpty()) {
                                            LauncherSpatialPage(
                                                index, geometry, items, widgets, appearance, apps, decisions, ::visible, smartMembers,
                                                gestures.takeIf { activePage }, onItem, onFolder,
                                                renderWidget = { drawWidget(it) },
                                                rowHeight = fittedCellHeight,
                                                editable = state.takeIf { activePage && canAddWidget }, widgetActions = actions, widgetTouch = widgetTouch,
                                                renderStack = { stackWidgets ->
                                                    LauncherHomeWidgetStack(stackWidgets, motion) { drawWidget(it) }
                                                },
                                                onEdit = { openBackgroundEditor() },
                                            )
                                        } else Box {
                                            LauncherSpatialPage(
                                                index, geometry, items, widgets, appearance, apps, decisions, ::visible, smartMembers,
                                                gestures.takeIf { activePage }, onItem, onFolder,
                                                renderWidget = {}, renderStack = {}, onEdit = { openBackgroundEditor() },
                                                rowHeight = fittedCellHeight,
                                            )
                                            LauncherHomeGestureArea(activeGesture, { openWorkspace() }, { editLayout() },
                                                { openDrawer(false) }, Modifier.matchParentSize().testTag("launcher-home-gestures"),
                                                onMenu = { openBackgroundEditor() }, editable = canEditHome)
                                        }
                                        if (items.isEmpty() && widgets.isEmpty()) return@Column
                                        Box(
                                            Modifier.fillMaxWidth().heightIn(min = gestureHeight)
                                                .testTag("launcher-home-gestures")
                                                .pointerInput(Unit) {
                                                    detectTapGestures(
                                                        onDoubleTap = { if (activeGesture == LauncherGesture.DOUBLE_TAP) openWorkspace() },
                                                        onLongPress = { openBackgroundEditor() },
                                                    )
                                                }
                                                .pointerInput(Unit) {
                                                    var distance = 0f
                                                    detectVerticalDragGestures(
                                                        onDragStart = { distance = 0f },
                                                        onVerticalDrag = { _, delta -> distance += delta },
                                                        onDragEnd = {
                                                            val threshold = 60.dp.toPx()
                                                            if (distance < -threshold) openDrawer(false)
                                                            if (distance > threshold && activeGesture == LauncherGesture.SWIPE_DOWN) openWorkspace()
                                                        },
                                                    )
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (items.isEmpty() && widgets.isEmpty()) {
                                                TextButton(onClick = onEdit, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                                                    Text("Edit this Home page")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (largeLandscape && showClock) {
                                Row(pageModifier) {
                                    LauncherThemeClock(appearance, compact = true,
                                        modifier = Modifier.width(220.dp).padding(top = 14.dp, end = 16.dp), statusActive = activePage, innerStatus = wide)
                                    content(Modifier.weight(1f).fillMaxHeight())
                                }
                            } else {
                                Column(pageModifier) {
                                    if (showClock) {
                                        // Keep the first shortcut row in reach below tall widgets. Measure the
                                        // page after the header, Sanctuary banner, dock and insets are reserved.
                                        val firstRow = geometry.shortcuts.minOfOrNull { it.row } ?: 0
                                        val gridHeight = (launcherHomeRowHeight(appearance) * (firstRow + 1)).dp
                                        val inlineClock = wide && widgets.isNotEmpty() && firstRow > 0 &&
                                            gridHeight + 152.dp > pageHeight
                                        LauncherThemeClock(appearance, compact, Modifier.padding(
                                            top = if (inlineClock) 2.dp else if (compact) 6.dp else 18.dp,
                                            bottom = if (inlineClock) 4.dp else if (compact) 10.dp else 20.dp,
                                        ), singleLine = inlineClock, statusActive = activePage, innerStatus = wide)
                                    }
                                    content(Modifier.weight(1f))
                                }
                            }
                        }

                    }
                }
                },
                footerContent = {
                Column(
                    Modifier.fillMaxWidth().clipToBounds().novaNotificationSwipe(
                        enabled = !atGuardian && !atIntelligence && !atLibrary && !normalControlsPaused &&
                            gestures.drag == null && gestures.menu == null,
                        atTop = { !pager.isScrollInProgress },
                    ).then(
                        // The shared footer must still be measurable for offscreen Home
                        // pages, but a settled special page must never expose its controls.
                        if (atGuardian || atIntelligence || atLibrary) Modifier.clearAndSetSemantics {}
                        else Modifier.testTag("launcher-home-footer"),
                    ).padding(horizontal = if (wide) 26.dp else 14.dp),
                ) {
                    val controlsAllowed = !atGuardian && !atIntelligence && !atLibrary && !normalControlsPaused &&
                        gestures.drag == null && gestures.menu == null
                    val notificationAction = LocalNotificationSwipe.current
                    val liveFooterControls by rememberUpdatedState(controlsAllowed)
                    val liveNotificationAction by rememberUpdatedState(notificationAction)
                    var footerAttached by remember { mutableStateOf(false) }
                    DisposableEffect(Unit) {
                        footerAttached = true
                        onDispose { footerAttached = false }
                    }
                    // Keep the page indicator as a compact navigation/gesture surface. No
                    // redundant Apps button or bell; screen-reader actions remain available.
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (controlsAllowed && onControlCentre != null && wide) {
                            IconButton(onClick = onControlCentre,
                                modifier = Modifier.testTag("launcher-footer-control-centre")) {
                                Icon(Icons.Default.Dashboard, "Open Control Centre from Home footer", tint = Color.White)
                            }
                        }
                        Box(Modifier.weight(1f).then(if (controlsAllowed) Modifier
                            .testTag("launcher-open-drawer")
                            .semantics {
                                onClick(label = "Open app drawer") {
                                    if (!footerAttached || !liveFooterControls) false else { openDrawer(false); true }
                                }
                                if (notificationAction != null) {
                                    customActions = listOf(CustomAccessibilityAction("Open Nova notifications") {
                                        val currentAction = liveNotificationAction
                                        if (!footerAttached || !liveFooterControls || currentAction == null) false
                                        else { currentAction(); true }
                                    })
                                }
                            }
                            .pointerInput(Unit) {
                                var distance = 0f
                                detectVerticalDragGestures(
                                    onDragStart = { distance = 0f },
                                    onVerticalDrag = { _, delta -> distance += delta },
                                    onDragEnd = { if (footerAttached && liveFooterControls && distance < -60.dp.toPx()) openDrawer(false) },
                                )
                            } else Modifier)) {
                            LauncherDots(pager.pageCount, pager.currentPage, accent, libraryLast = libraryPage != null,
                                guardianIndex = guardianIndex, intelligenceIndex = intelligenceIndex, firstHome = firstHome) {
                                scope.launch { pager.moveForTheme(it, motion) }
                            }
                        }
                        if (showLensHold && !pager.isScrollInProgress && pager.currentPage == pager.settledPage &&
                            pager.currentPage in firstHome until libraryIndex) {
                            NovaLensHoldControl(exiting = false, allowed = lensHoldAllowed, onToggle = onLensHold,
                                modifier = Modifier)
                        }
                    }
                    if (appearance.dock != LauncherDock.HIDDEN &&
                        (layout.dock.isNotEmpty() || gestures.drag != null && !state.dockOptions.locked)
                    ) {
                        Box(
                            Modifier.fillMaxWidth().clipToBounds().layout { measurable, constraints ->
                                // Animate only the dock's own measured height. Translating the
                                // entire footer also moves the indicator row and leaves the dock
                                // completely clipped through the early part of its entrance.
                                // Read progress during measurement so each frame invalidates
                                // this viewport, without changing its size or the pager's size.
                                val dock = measurable.measure(constraints)
                                val progress = drawerDockProgress?.invoke() ?: footerEntrance.value
                                val entranceOffset =
                                    (dock.height * (1f - progress.coerceIn(0f, 1f))).roundToInt()
                                layout(dock.width, dock.height) { dock.placeRelative(0, entranceOffset) }
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            LauncherSharedDock(
                                layout.dock, appearance, state.dockOptions, apps, decisions, compact, gestures,
                                onItem, ::visible, smartMembers, active = !atGuardian && !atIntelligence && !atLibrary,
                                onFolder = onFolder,
                            )
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                }
                },
            )
        }
    }
}

/** Measure the shared footer at its full natural height first. The pager always has a stable,
 * full-height viewport; only ordinary Home pages reserve the measured footer. The overlay
 * translates out of view without resizing the pager or changing the Library/Guardian viewport. */
@Composable
private fun LauncherPagerAndFooter(
    modifier: Modifier,
    footerReveal: () -> Float,
    pagerContent: @Composable (Dp) -> Unit,
    footerContent: @Composable () -> Unit,
) {
    SubcomposeLayout(modifier.clipToBounds()) { constraints ->
        val footer = subcompose("footer", footerContent).single().measure(constraints.copy(minHeight = 0))
        val pager = subcompose("pager") { pagerContent(footer.height.toDp()) }.single().measure(constraints)
        // Observe the reveal in measurement so each animation frame invalidates this
        // shared layout. The pager's constraints and reserved Home footer stay constant.
        val shownHeight = (footer.height * footerReveal().coerceIn(0f, 1f)).roundToInt()
        layout(pager.width, pager.height) {
            pager.placeRelative(0, 0)
            if (shownHeight > 0) footer.placeRelative(0, pager.height - shownHeight)
        }
    }
}

@Composable
private fun LauncherHeader(
    protectedBySanctuary: Boolean,
    actions: LauncherUiActions,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onEdit: (() -> Unit)?,
    onControlCentre: (() -> Unit)?,
    onWidgets: (() -> Unit)?,
    notificationGestureEnabled: Boolean,
) {
    var menu by remember { mutableStateOf(false) }
    val notificationSwipe = notificationGestureEnabled && !menu && LocalNotificationSwipe.current != null
    val swipe = if (notificationSwipe) Modifier.testTag("launcher-notification-gesture").novaNotificationSwipe()
        else Modifier
    Row(Modifier.fillMaxWidth().then(swipe), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = actions.openWorkspace) {
            Image(painterResource(R.drawable.nova_identity), "Open NovaOS workspace", Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f)) {
            Text("NOVA LAUNCHER", fontSize = 10.sp, letterSpacing = 1.3.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (protectedBySanctuary) "Sanctuary active" else "Home", color = Color.White.copy(alpha = .77f),
                style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onControlCentre != null) {
            IconButton(onClick = onControlCentre) { Icon(Icons.Default.Dashboard, "Open Control Centre") }
        }
        IconButton(onClick = onSearch) { Icon(Icons.Default.Search, "Search apps") }
        IconButton(onClick = onSettings) { Icon(Icons.Default.Tune, "Launcher settings") }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Launcher menu") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                val entries = buildList {
                    onEdit?.let { add("Edit Home" to it) }
                    onWidgets?.let { add("Widgets" to it) }
                    add("Open Sanctuary" to actions.openSanctuary)
                    add("Sanctuary rules" to actions.reviewSanctuary)
                    add("Phone and emergency access" to actions.emergencyPhone)
                    add("Android Home app settings" to actions.selectHome)
                }
                entries.forEach { (name, action) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = { menu = false; action() })
                }
            }
        }
    }
}

@Composable
private fun LauncherDots(
    count: Int,
    selected: Int,
    accent: Color,
    libraryLast: Boolean = false,
    guardianIndex: Int? = null,
    intelligenceIndex: Int? = null,
    firstHome: Int = 0,
    onPage: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.Center) {
        repeat(count) { index ->
            IconButton(
                onClick = { onPage(index) },
                modifier = Modifier.width(36.dp).height(42.dp).semantics { this.selected = index == selected },
            ) {
                val isGuardian = index == guardianIndex
                val isIntelligence = index == intelligenceIndex
                Icon(when {
                    isGuardian -> Icons.Default.Shield
                    isIntelligence -> Icons.Default.AutoAwesome
                    index == selected -> Icons.Default.Circle
                    else -> Icons.Default.RadioButtonUnchecked
                }, when {
                        isGuardian -> "Guardian page"
                        isIntelligence -> "Nova Intelligence page"
                        libraryLast && index == count - 1 -> "App Library page"
                        else -> "Home page ${index - firstHome + 1}"
                    },
                    Modifier.size(if (isGuardian || isIntelligence) 18.dp else 7.dp),
                    tint = if (index == selected) accent else LocalContentColor.current.copy(alpha = .75f))
            }
        }
    }
}

@Composable
private fun LauncherHomeGestureArea(
    gesture: LauncherGesture,
    openWorkspace: () -> Unit,
    edit: () -> Unit,
    openDrawer: () -> Unit,
    modifier: Modifier,
    onMenu: () -> Unit,
    editable: Boolean,
) {
    val activeGesture by rememberUpdatedState(gesture)
    val workspace by rememberUpdatedState(openWorkspace)
    val showMenu by rememberUpdatedState(onMenu)
    val drawer by rememberUpdatedState(openDrawer)
    Box(modifier.pointerInput(Unit) {
        detectTapGestures(onDoubleTap = { if (activeGesture == LauncherGesture.DOUBLE_TAP) workspace() },
            onLongPress = { showMenu() })
    }.pointerInput(Unit) {
        var distance = 0f
        detectVerticalDragGestures(
            onDragStart = { distance = 0f }, onVerticalDrag = { _, delta -> distance += delta },
            onDragEnd = {
                val threshold = 60.dp.toPx()
                if (distance < -threshold) drawer()
                if (distance > threshold && activeGesture == LauncherGesture.SWIPE_DOWN) workspace()
            },
        )
    }, contentAlignment = Alignment.Center) {
        if (editable) TextButton(onClick = edit, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
            Text("Edit this Home page")
        }
    }
}

@Composable
private fun LauncherSpatialPage(
    page: Int,
    geometry: LauncherHomePage,
    items: List<LauncherItem>,
    widgets: List<LauncherWidget>,
    appearance: LauncherAppearance,
    apps: Map<String, LauncherApp>,
    decisions: Map<String, Decision>,
    visible: (LauncherItem) -> Boolean,
    smartMembers: (LauncherItem.SmartFolder) -> List<LauncherApp>,
    gestures: LauncherIconGestures?,
    onItem: (LauncherItem) -> Unit,
    onFolder: ((LauncherItem.Folder, LauncherSlot) -> Unit)?,
    renderWidget: @Composable (LauncherWidget) -> Unit,
    renderStack: @Composable (List<LauncherWidget>) -> Unit,
    onEdit: () -> Unit,
    editable: NovaLauncherState? = null,
    widgetActions: LauncherUiActions? = null,
    widgetTouch: WidgetTouchOrigin? = null,
    rowHeight: Dp = launcherHomeRowHeight(appearance).dp,
) {
    val cellHeight = rowHeight
    val fitted = rowHeight < launcherHomeRowHeight(appearance).dp
    val edit by rememberUpdatedState(onEdit)
    if (gestures != null) DisposableEffect(gestures, page) {
        onDispose { gestures.clearPageGrid(page) }
    }
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(cellHeight * geometry.grid.rows).testTag("launcher-home-cell-grid")
            .then(if (gestures == null) Modifier else Modifier.onGloballyPositioned { gestures.setPageGrid(page, geometry.grid, it) })
            .pointerInput(Unit) { detectTapGestures(onLongPress = { edit() }) },
    ) {
        val cellWidth = maxWidth / geometry.grid.columns
        fun bounds(rect: LauncherCellRect) = Modifier
            .offset(x = cellWidth * rect.column, y = cellHeight * rect.row)
            .size(cellWidth * rect.span.columns, cellHeight * rect.span.rows)
        items.forEachIndexed { index, item ->
            val slot = LauncherSlot(page, index)
            if (visible(item)) Box(bounds(geometry.shortcuts[index]).clipToBounds(), contentAlignment = Alignment.Center) {
                LauncherTile(item, appearance, apps, decisions, {
                    if (item is LauncherItem.Folder && onFolder != null) onFolder(item, slot) else onItem(item)
                }, compact = fitted, showLabel = appearance.labels, labelLines = if (fitted) 1 else 2,
                    iconSizeLimit = (cellHeight - if (appearance.labels) 24.dp else 6.dp).coerceAtLeast(1.dp),
                    gestures = gestures, origin = LauncherIconOrigin(item, slot), smartMembers = smartMembers,
                    folderMembers = { folder -> folder.apps.filter { visible(LauncherItem.App(it)) }.mapNotNull(apps::get) })
            }
        }
        val stack = widgets.filter { it.id in geometry.legacyWidgetStack }
        stack.firstOrNull()?.let { widget ->
            geometry.widgets[widget.id]?.let { rect ->
                Box(bounds(rect).clipToBounds()) { renderStack(stack) }
            }
        }
        LauncherLiveWidgets(
            widgets.filterNot { it.id in geometry.legacyWidgetStack }, geometry, editable,
            widgetActions, widgetTouch, cellWidth, cellHeight, ::bounds, renderWidget,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LauncherHomeWidgetStack(
    widgets: List<LauncherWidget>, motion: LauncherMotion, renderWidget: @Composable (LauncherWidget) -> Unit,
) {
    val pager = rememberPagerState { widgets.size }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f).testTag("launcher-widget-stack"),
            key = { widgets[it].id }) { page -> renderWidget(widgets[page]) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            val selected = pager.currentPage
            IconButton(onClick = { scope.launch { pager.moveForTheme(selected - 1, motion) } }, enabled = selected > 0) {
                Icon(Icons.Default.KeyboardArrowLeft, "Previous widget")
            }
            Text("${selected + 1} of ${widgets.size}", style = MaterialTheme.typography.labelMedium)
            IconButton(onClick = { scope.launch { pager.moveForTheme(selected + 1, motion) } }, enabled = selected + 1 < widgets.size) {
                Icon(Icons.Default.KeyboardArrowRight, "Next widget")
            }
        }
    }
}

@Composable
internal fun LauncherHomeGrid(
    items: List<LauncherItem>,
    columns: Int,
    appearance: LauncherAppearance,
    apps: Map<String, LauncherApp>,
    decisions: Map<String, Decision>,
    onItem: (LauncherItem) -> Unit,
    interactive: Boolean = true,
    gestures: LauncherIconGestures? = null,
    slots: List<LauncherSlot> = emptyList(),
    smartMembers: (LauncherItem.SmartFolder) -> List<LauncherApp> = { emptyList() },
    expandedSmartFolders: Boolean = false,
    visible: (LauncherItem) -> Boolean = { true },
    onFolder: ((LauncherItem.Folder, LauncherSlot) -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        smartFolderRows(items, columns, expandedSmartFolders).forEach { row ->
            val expandedRow = expandedSmartFolders && row.firstOrNull()?.value is LauncherItem.SmartFolder
            val rowColumns = if (expandedRow) 2 else columns
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (expandedRow) 12.dp else 0.dp)) {
                row.forEach { (index, item) ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                        if (visible(item)) {
                            val slot = slots.getOrNull(index)
                            LauncherTile(item, appearance, apps, decisions, {
                                if (item is LauncherItem.Folder && onFolder != null && slot != null) onFolder(item, slot)
                                else onItem(item)
                            }, interactive = interactive, gestures = gestures, origin = LauncherIconOrigin(item, slot),
                                smartMembers = smartMembers, expandedSmartFolder = expandedRow,
                                folderMembers = { folder ->
                                    folder.apps.filter { visible(LauncherItem.App(it)) }.mapNotNull(apps::get)
                                })
                        } else {
                            val size = when (appearance.iconSize) {
                                LauncherIconSize.SMALL -> 44.dp
                                LauncherIconSize.MEDIUM -> 56.dp
                                LauncherIconSize.LARGE -> 68.dp
                            }
                            Spacer(Modifier.height(size + if (appearance.labels) 24.dp else 8.dp))
                        }
                    }
                }
                repeat(rowColumns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LauncherTile(
    item: LauncherItem,
    appearance: LauncherAppearance,
    apps: Map<String, LauncherApp>,
    decisions: Map<String, Decision>,
    onClick: () -> Unit,
    compact: Boolean = false,
    interactive: Boolean = true,
    gestures: LauncherIconGestures? = null,
    origin: LauncherIconOrigin = LauncherIconOrigin(item),
    modifier: Modifier = Modifier,
    showLabel: Boolean = appearance.labels && (!compact || item == LauncherItem.Workspace),
    smartMembers: (LauncherItem.SmartFolder) -> List<LauncherApp> = { emptyList() },
    expandedSmartFolder: Boolean = false,
    fullTileIcon: Boolean = false,
    folderMembers: (LauncherItem.Folder) -> List<LauncherApp> = { folder -> folder.apps.mapNotNull(apps::get) },
    labelLines: Int = 2,
    iconSizeLimit: Dp? = null,
) {
    val app = (item as? LauncherItem.App)?.let { apps[it.component] }
    val blocked = app?.let { decisions.forLauncherApp(it)?.canLaunch == false } == true
    val label = when (item) {
        is LauncherItem.App -> app?.label ?: return
        is LauncherItem.Folder -> item.name
        is LauncherItem.SmartFolder -> item.name
        LauncherItem.Workspace -> "Open NovaOS"
    }
    val unreadCounts = LocalLauncherUnreadCounts.current
    val notificationBadges = LocalLauncherNotificationBadges.current
    val badgesAvailable = unreadCounts.isNotEmpty() || notificationBadges.isNotEmpty()
    val unreadMembers = if (!badgesAvailable) emptyList() else when (item) {
        is LauncherItem.App -> listOfNotNull(app)
        is LauncherItem.Folder -> folderMembers(item)
        is LauncherItem.SmartFolder -> smartMembers(item)
        LauncherItem.Workspace -> emptyList()
    }
    val badge = if (blocked || !badgesAvailable) null else launcherTileBadge(
        unreadMembers.filter { decisions.forLauncherApp(it)?.canLaunch != false },
        unreadCounts, notificationBadges, LocalLauncherCapturedUnreadMode.current)
    val haptics = LocalHapticFeedback.current
    val registration = remember(origin) { Any() }
    val bounds = if (interactive && gestures != null) {
        Modifier.launcherIconBounds(gestures, origin, registration)
    } else Modifier
    Column(
        modifier.fillMaxWidth().heightIn(min = 48.dp)
            .then(bounds)
            .then(if (app != null) Modifier.testTag("launcher-app-${app.component}") else Modifier)
            .semantics {
                val described = app?.profileLabel?.let { "$label, $it" } ?: label
                contentDescription = if (blocked) "$described, blocked by Sanctuary" else if (badge != null) "$described, ${badge.description}" else described
                if (interactive && gestures != null) {
                    onLongClick(label = "Options for $label") { gestures.showMenu(registration); true }
                }
            }
            .then(if (interactive) Modifier.clickable(role = Role.Button, onClick = {
                if (item is LauncherItem.SmartFolder) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }) else Modifier)
            .padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (expandedSmartFolder && item is LauncherItem.SmartFolder) {
            LauncherExpandedSmartFolder(item, smartMembers(item), appearance, decisions)
            return@Column
        }
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val target = when (appearance.iconSize) {
                LauncherIconSize.SMALL -> 44.dp
                LauncherIconSize.MEDIUM -> 56.dp
                LauncherIconSize.LARGE -> 68.dp
            }
            val requestedSize = if (fullTileIcon) minOf(maxWidth, maxHeight)
                else minOf(if (compact) target * .85f else target, (maxWidth - 6.dp).coerceAtLeast(1.dp))
            val size = minOf(requestedSize, iconSizeLimit ?: requestedSize)
            val folderPrefs = if (item is LauncherItem.Folder || item is LauncherItem.SmartFolder)
                appearance.studio.folder ?: LauncherFolderAppearance() else null
            val folderVisual = folderPrefs?.let { launcherFolderTileVisual(appearance, it, fullTileIcon) }
            val cornerFraction = folderVisual?.cornerFraction ?: if (fullTileIcon) .23f else when (appearance.iconShape) {
                LauncherIconShape.ROUNDED -> .30f
                LauncherIconShape.CIRCLE -> .50f
                LauncherIconShape.SQUIRCLE -> .41f
            }
            val shape = if (cornerFraction == .50f) CircleShape
                else RoundedCornerShape(size * cornerFraction)
            val nativeArtwork = (app != null && appearance.iconStyle == LauncherIconStyle.FULL_ICONS) ||
                item == LauncherItem.Workspace
            val frostedFolder = !blocked && item !is LauncherItem.App &&
                appearance.christmasPalette != LauncherChristmasPalette.OFF
            val background = folderVisual?.background ?: if (frostedFolder) ChristmasFrost else
                launcherAccent(appearance).copy(alpha = if (blocked) .19f else .29f)
            Box(Modifier.size(size)) {
                Box(
                    Modifier.fillMaxSize().then(if (nativeArtwork) Modifier else Modifier.clip(shape).background(background)
                        .then(folderVisual?.border?.let { Modifier.border(1.dp, it, shape) } ?: Modifier))
                        .then(folderPrefs?.let {
                            Modifier.testTag("launcher-folder-tile-${it.tileShape.name}-${it.tileFinish.name}")
                        } ?: Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    when (item) {
                        is LauncherItem.App -> LauncherAppIcon(
                            checkNotNull(app),
                            Modifier.size(if (nativeArtwork) size else size * .69f)
                                .testTag("launcher-app-artwork-${item.component}"),
                        )
                        is LauncherItem.Folder -> {
                            val members = folderMembers(item)
                            val previewDensity = appearance.studio.folder?.previewDensity ?: LauncherFolderPreviewDensity.TWO_BY_TWO
                            val showMembers = appearance.iconStyle == LauncherIconStyle.FULL_ICONS ||
                                appearance.studio.look == LauncherLook.FLOATING || previewDensity == LauncherFolderPreviewDensity.THREE_BY_THREE
                            if (members.isEmpty() || !showMembers) {
                                Icon(Icons.Default.Folder, null, Modifier.size(size * .53f), tint = folderVisual?.foreground ?: Color.White)
                            } else {
                                val previewSize = LauncherFolderPreviewGeometry.fit(size.value, cornerFraction, .88f).dp
                                LauncherFolderPreview(members, Modifier.size(previewSize), decisions,
                                    appearance = appearance, density = previewDensity)
                            }
                        }
                        is LauncherItem.SmartFolder -> LauncherFolderPreview(
                            smartMembers(item), Modifier.size(LauncherFolderPreviewGeometry.fit(size.value, cornerFraction, .8f).dp),
                            decisions, appearance, appearance.studio.folder?.previewDensity ?: LauncherFolderPreviewDensity.TWO_BY_TWO,
                            emptyTint = (folderVisual?.foreground ?: Color.White).copy(alpha = .82f),
                        )
                        LauncherItem.Workspace -> Image(
                            painterResource(R.drawable.nova_identity), null,
                            Modifier.fillMaxSize().clip(shape),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    if (blocked) {
                        Box(Modifier.fillMaxSize().clip(shape).background(Color.Black.copy(alpha = .4f)))
                        Surface(
                            Modifier.align(Alignment.BottomStart).padding(2.dp), shape = CircleShape,
                            color = Color(0xFF273550), contentColor = Color.White,
                        ) { Icon(Icons.Default.Lock, null, Modifier.padding(3.dp).size(13.dp)) }
                    }
                }
                badge?.let { mark ->
                    // Overlay a real number or a dot on the artwork, never the label.
                    val modifier = Modifier.align(Alignment.TopEnd).testTag(mark.tag)
                    if (mark.label == null) {
                        Badge(modifier, containerColor = Color(0xFFB51E38), contentColor = Color.White)
                    } else {
                        Badge(modifier, containerColor = Color(0xFFB51E38), contentColor = Color.White) {
                            Text(mark.label.orEmpty(), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }
        if (showLabel) {
            val displayedLabel = app?.profileLabel?.let { "$label · $it" } ?: label
            Text(displayedLabel, Modifier.fillMaxWidth().padding(top = 4.dp), style = MaterialTheme.typography.labelMedium,
                maxLines = labelLines, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LauncherDrawer(
    state: NovaLauncherState,
    layout: LauncherLayout,
    wide: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    searchRequested: Boolean,
    apps: List<LauncherApp>,
    shortcuts: List<LauncherShortcut>,
    decisions: Map<String, Decision>,
    onBack: () -> Unit,
    onApp: (LauncherApp) -> Unit,
    onShortcut: (LauncherShortcut) -> Unit,
    onFolder: (LauncherItem.Folder) -> Unit,
    gestures: LauncherIconGestures,
    onLibrary: () -> Unit,
    searchApps: List<LauncherApp> = apps,
) {
    var searchFocused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val queryText = query.trim()
    val catalog = if (searchFocused || searchRequested || queryText.isNotEmpty()) searchApps else apps
    val appsByComponent = remember(catalog) { catalog.associateBy { it.component } }
    val matchingApps = remember(catalog, queryText, state.drawer.sort, state.launchCounts, layout.favourites) {
        val name = compareBy<LauncherApp, String>(String.CASE_INSENSITIVE_ORDER) { it.label }
        if (queryText.isNotEmpty()) launcherLibraryMatches(catalog, queryText, state.launchCounts)
        else catalog.sortedWith(when (state.drawer.sort) {
            LauncherSort.NAME -> name
            LauncherSort.FAVOURITES -> compareByDescending<LauncherApp> { it.component in layout.favourites }.then(name)
            LauncherSort.FREQUENT -> compareByDescending<LauncherApp> { state.launchCounts[it.component] ?: 0 }.then(name)
        })
    }
    fun submitSearch() {
        if (queryText.isEmpty()) return
        bestLauncherSearchMatch(matchingApps, decisions)?.let {
            keyboard?.hide()
            onApp(it)
        }
    }
    val folders = remember(layout, queryText, state.drawer.folders, appsByComponent) {
        if (!state.drawer.folders) emptyList()
        else (layout.pages.flatten() + layout.dock).filterIsInstance<LauncherItem.Folder>().distinct()
            .filter { it.name.contains(queryText, ignoreCase = true) && it.apps.any(appsByComponent::containsKey) }
    }
    val matches = matchingApps.map { LauncherItem.App(it.component) } + folders
    val eligiblePackages = remember(catalog) { catalog.mapTo(mutableSetOf()) { it.packageName } }
    val shortcutMatches = if (state.drawer.shortcutSearch && queryText.isNotEmpty())
        shortcuts.filter { it.packageName in eligiblePackages && it.label.contains(queryText, ignoreCase = true) }.take(8)
    else emptyList()
    val frequent = if (state.drawer.frequent && queryText.isEmpty())
        catalog.filter { (state.launchCounts[it.component] ?: 0) > 0 }
            .sortedByDescending { state.launchCounts[it.component] }.take(4)
    else emptyList()
    val accent = launcherAccent(state.appearance)

    LauncherPanel("Apps", onBack) {
        OutlinedButton(onClick = onLibrary, modifier = Modifier.testTag("launcher-open-library")) {
            Text("App Library")
        }
        if (state.drawer.search != LauncherSearchPlacement.HOME || searchRequested) {
            OutlinedTextField(
                value = query,
                onValueChange = { onQuery(it.take(128)) },
                label = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    .onFocusChanged { searchFocused = it.hasFocus }
                    .onLauncherSearchEnter(queryText.isNotEmpty(), ::submitSearch)
                    .testTag("launcher-drawer-search"),
            )
        } else {
            Text("Search is available from Home.", style = MaterialTheme.typography.labelMedium)
        }
        if (matches.isEmpty() && shortcutMatches.isEmpty()) {
            Text(if (queryText.isEmpty()) "No available apps" else "No apps match your search",
                Modifier.padding(vertical = 16.dp))
        }
        if (frequent.isNotEmpty()) {
            Text("Frequently used", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                frequent.forEach { app ->
                    TextButton(onClick = { onApp(app) }, modifier = Modifier.weight(1f)) {
                        Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (shortcutMatches.isNotEmpty()) {
            Text("App shortcuts", style = MaterialTheme.typography.labelLarge)
            Column(Modifier.heightIn(max = 164.dp).verticalScroll(rememberScrollState())) {
                shortcutMatches.forEach { shortcut ->
                    TextButton(onClick = { onShortcut(shortcut) }) { Text(shortcut.label) }
                }
            }
        }
        val grid = state.appearance.gridFor(wide)
        val columns = grid.columns(wide)
        val drawTile: @Composable (LauncherItem) -> Unit = { item ->
            LauncherTile(item, state.appearance, appsByComponent, decisions,
                onClick = {
                    when (item) {
                        is LauncherItem.App -> appsByComponent[item.component]?.let(onApp)
                        is LauncherItem.Folder -> onFolder(item)
                        is LauncherItem.SmartFolder -> Unit
                        LauncherItem.Workspace -> Unit
                    }
                },
                gestures = gestures,
                showLabel = true,
            )
        }
        if (state.drawer.orientation == LauncherDrawerOrientation.VERTICAL) {
            LazyVerticalGrid(
                GridCells.Fixed(columns), Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 12.dp),
            ) { items(matches) { drawTile(it) } }
        } else {
            val pages = matches.chunked(columns * grid.rows).ifEmpty { listOf(emptyList()) }
            val pager = rememberPagerState { pages.size }
            val scope = rememberCoroutineScope()
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().testTag("launcher-drawer-horizontal")) { page ->
                LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 12.dp),
                ) { items(pages[page]) { drawTile(it) } }
            }
            LauncherDots(pages.size, pager.currentPage, accent) { scope.launch { pager.moveForTheme(it, state.appearance.studio.motion) } }
        }
    }
}

@Composable
internal fun LauncherPanel(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    NovaSurfaceBarAppearance()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().novaScene().safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
            val premium = LocalNovaPremium.current
            val headerShape = RoundedCornerShape(20.dp)
            val header = if (premium) Modifier.clip(headerShape).novaPanel(shape = headerShape) else Modifier
            Row(Modifier.fillMaxWidth().novaNotificationSwipe().padding(bottom = 8.dp)
                .then(header).padding(vertical = if (premium) 4.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back") }
                Text(title, Modifier.padding(end = 8.dp),
                    style = if (premium) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            content()
        }
    }
}

internal fun launcherAccent(accent: LauncherAccent): Color = when (accent) {
    LauncherAccent.SKY -> Color(0xFF8AB6F6)
    LauncherAccent.TEAL -> Color(0xFF73DFD1)
    LauncherAccent.LAVENDER -> Color(0xFFD6BAFF)
    LauncherAccent.AMBER -> Color(0xFFFFC784)
}

@OptIn(ExperimentalFoundationApi::class)
private suspend fun PagerState.moveForTheme(page: Int, motion: LauncherMotion) {
    when (motion) {
        LauncherMotion.REDUCED -> requestScrollToPage(page)
        LauncherMotion.STANDARD -> animateScrollToPage(page)
        LauncherMotion.SMOOTH -> animateScrollToPage(page, animationSpec = tween(motion.milliseconds))
    }
}


