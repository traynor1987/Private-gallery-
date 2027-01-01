package uk.co.traynor.privategallery.launcher

import uk.co.traynor.privategallery.core.update.NovaInstalledUpdate
import uk.co.traynor.privategallery.core.update.NovaUpdateWelcomeStore
import android.app.KeyguardManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.os.UserHandle
import android.util.SizeF
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withResumed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.intelligence.IntelligenceDestination
import uk.co.traynor.privategallery.intelligence.intelligenceDeviceReady
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed
import uk.co.traynor.privategallery.privateIntelligenceEntryIntent
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryAppVisibility
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryDnd
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryGuardian
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryMode
import uk.co.traynor.privategallery.core.sanctuary.SanctuarySession
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import uk.co.traynor.privategallery.core.sanctuary.panicSanctuaryPersonalApps
import uk.co.traynor.privategallery.privateCoreAppEntryIntent
import uk.co.traynor.privategallery.privateTaskReminderDraftIntent
import uk.co.traynor.privategallery.privateNovaUpdatesIntent
import uk.co.traynor.privategallery.privateWorkspaceEntryIntent
import uk.co.traynor.privategallery.novaos2.LauncherNovaSystemsActions
import uk.co.traynor.privategallery.novaos2.LauncherEnvironment
import uk.co.traynor.privategallery.novaos2.desktop.DesktopPlacement
import uk.co.traynor.privategallery.novaos2.desktop.startDesktopApp
import uk.co.traynor.privategallery.novaos2.novaSystemSettingsIntent
import uk.co.traynor.privategallery.ui.AuthenticatedScreenCapture
import kotlin.math.roundToInt

/** Android Home task. Protected launcher changes verify the Primary PIN without starting a vault session. */
class NovaLauncherActivity : ComponentActivity() {
    private val store by lazy { NovaLauncherStore(this) }
    private val tracking by lazy { LauncherSmartTracking(applicationContext) }
    private val identitySettings by lazy { LauncherIdentitySettings(applicationContext) }
    private val appLock by lazy { LauncherAppLock(this) }
    private var showAppLocks by mutableStateOf(false)
    private var appLockRevision by mutableIntStateOf(0)
    private var pendingAppLockAction: Runnable? = null
    private var smartFolderPresentation by mutableStateOf(LauncherSmartFolderPresentation.AUTOMATIC)
    private var renaming by mutableStateOf<LauncherApp?>(null)
    private var rawApps = emptyList<LauncherApp>()
    private var pendingUsageRefresh = false
    private var usageRefresh: Job? = null
    private var profileReceiverRegistered = false

    private val profileChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refreshCatalogue()
    }

    private val homeSignalAccess = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) message("Mobile signal access is unavailable; Nova will not invent a reading.")
    }

    private val usageAccess = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        tracking.finishExtendedConsent()
        pendingUsageRefresh = true
        refreshUsageIfEligible()
    }
    private val directory by lazy { LauncherAppDirectory(applicationContext) }
    private val sanctuary by lazy { SanctuaryStore.get(applicationContext) }
    private val widgetManager by lazy { AppWidgetManager.getInstance(this) }
    private val widgetHost by lazy { AppWidgetHost(this, WIDGET_HOST_ID) }
    private var model by mutableStateOf(NovaLauncherState())
    private var activeUtility by mutableStateOf<LauncherBuiltIn?>(null)
    private var apps by mutableStateOf(emptyList<LauncherApp>())
    private var shortcuts by mutableStateOf(emptyList<LauncherShortcut>())
    private var decisions by mutableStateOf(emptyMap<String, SanctuaryLauncherPolicy.Decision>())
    private var launcherProtected by mutableStateOf(false)
    private var defaultHome by mutableStateOf<Boolean?>(null)
    private var askDefaultHome by mutableStateOf(true)
    private var defaultHomeOpening by mutableStateOf(LauncherDefaultHomePromptSession())
    private var homeSurfaceVisible = false
    private var statusMode by mutableStateOf(LauncherStatusMode.ONE_UI)
    private var homeTopResumed by mutableStateOf(false)
    private var homeWindowFocused by mutableStateOf(false)
    private val updateWelcomeStore by lazy { NovaUpdateWelcomeStore(applicationContext) }
    private var updateWelcome by mutableStateOf<NovaInstalledUpdate?>(null)
    private val screenCapture by lazy {
        AuthenticatedScreenCapture(this, { homeTopResumed && !launcherProtected }, ::finish)
    }
    private lateinit var launcherExit: LauncherExitProtection
    private var outsideProtection by mutableStateOf(true)
    private var homeGeneration by mutableIntStateOf(0)
    private var blocked by mutableStateOf<LauncherApp?>(null)
    private var review by mutableStateOf(false)
    private var sanctuaryOpen by mutableStateOf(false)
    private var sanctuaryExitOpen by mutableStateOf(false)
    private var sanctuaryStatus by mutableStateOf<LauncherSanctuaryStatus?>(null)
    private var picker by mutableStateOf<WidgetPicker?>(null)
    private var pendingWidget: PendingWidget? = null
    private var catalogueJob: Job? = null
    private var callbacksRegistered = false
    private val widgetFrames = mutableSetOf<GuardedWidgetFrame>()

    private data class WidgetPicker(val wide: Boolean, val page: Int, val providers: List<AppWidgetProviderInfo>)
    private data class PendingWidget(
        val id: Int, val provider: ComponentName, val wide: Boolean, val page: Int,
        val span: LauncherCellSpan, val cell: LauncherCell?,
    )

    private var appVisibility by mutableStateOf(SanctuaryAppVisibility())
    private val pendingAddedPackages = mutableSetOf<Pair<String, UserHandle>>()

    private val packageChanges = object : LauncherApps.Callback() {
        private fun changed() = refreshCatalogue()
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            val personal = user == Process.myUserHandle()
            val serial = if (personal) null else runCatching {
                getSystemService(android.os.UserManager::class.java)?.getSerialNumberForUser(user)
            }.getOrNull()?.takeIf { it >= 0 }
            if (personal || serial != null) {
                val persisted = store.read()
                val cleaned = persisted.removeUninstalledFolderMembers(packageName, serial)
                if (cleaned != persisted) save(cleaned)
            }
            changed()
        }
        override fun onPackageAdded(packageName: String, user: UserHandle) {
            if (model.newAppPlacement == LauncherNewAppPlacement.HOME) pendingAddedPackages += packageName to user
            changed()
        }
        override fun onPackageChanged(packageName: String, user: UserHandle) = changed()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = changed()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = changed()
        override fun onPackagesSuspended(packageNames: Array<out String>, user: UserHandle) = changed()
        override fun onPackagesUnsuspended(packageNames: Array<out String>, user: UserHandle) = changed()
        override fun onShortcutsChanged(packageName: String, shortcuts: List<android.content.pm.ShortcutInfo>, user: UserHandle) =
            changed()
    }

    private val defaultHomeRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (updateDefaultHome()) refreshCatalogue()
    }

    private val widgetBind = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val pending = pendingWidget ?: return@registerForActivityResult
        if (result.resultCode == RESULT_OK && result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending.id)
                .let { it == null || it == pending.id }) {
            configureOrSaveWidget(pending)
        } else releasePendingWidget()
    }
    private val layoutExport = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    checkNotNull(contentResolver.openOutputStream(uri, "wt")).use { it.write(store.exportLayout()) }
                }.isSuccess
            }
            message(if (saved) "Launcher layout exported" else "The launcher layout could not be exported.")
        }
    }
    private val layoutImport = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val restored = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = checkNotNull(contentResolver.openInputStream(uri)).use {
                        it.readNBytes(MAX_LAUNCHER_BACKUP_BYTES + 1)
                    }
                    store.restoreLayout(bytes)
                }.getOrDefault(false)
            }
            if (restored) {
                model = store.read()
                updateWallpaper()
                homeGeneration++
            }
            message(if (restored) "Launcher layout restored" else "This file is not a valid Nova Launcher layout.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        screenCapture.start()
        launcherExit = LauncherExitProtection(
            this,
            sessionId = { sanctuary.refresh()?.id },
            foreground = {
                homeTopResumed && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                    !isFinishing && !isDestroyed &&
                    getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false
            },
            openAndroidHomeSettings = ::openAndroidHomeSettings,
        )
        setIntent(neutralHomeIntent())
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        // Compose applies IME insets. System panning would move the panel a second time.
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val guardianProbeBuild = BuildConfig.DEBUG && packageName.endsWith(".guardianprobe")
        model = store.read().let { if (guardianProbeBuild) it.copy(configured = true) else it }
        smartFolderPresentation = identitySettings.smartFolderPresentation()
        offerSmartTemplate()
        if (guardianProbeBuild) store.setAskForDefaultHome(false)
        askDefaultHome = !BuildConfig.NOVAOS_TEST_EDITION && store.askForDefaultHome()
        defaultHomeOpening = LauncherDefaultHomePromptSession(savedInstanceState?.getBoolean(DEFAULT_HOME_OFFERED) == true)
        launcherProtected = SanctuaryLauncherPolicy.launcherProtectionActive(this)
        appVisibility = SanctuaryLauncherPolicy.visibility(this)
        sanctuaryStatus = sanctuary.refresh()?.let(::sanctuarySnapshot)
        outsideProtection = SanctuaryLauncherPolicy.outsideProtectionEnabled(this)
        pendingWidget = savedInstanceState?.let { saved ->
            val id = saved.getInt(WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            val provider = saved.getString(WIDGET_PROVIDER)?.let(ComponentName::unflattenFromString)
            if (id != AppWidgetManager.INVALID_APPWIDGET_ID && provider != null) {
                val columns = saved.getInt(WIDGET_COLUMNS, 1)
                val rows = saved.getInt(WIDGET_ROWS, 1)
                if (columns in 1..MAX_HOME_CELL_COLUMNS && rows in 1..MAX_HOME_WIDGET_ROWS) PendingWidget(
                    id, provider, saved.getBoolean(WIDGET_WIDE), saved.getInt(WIDGET_PAGE), LauncherCellSpan(columns, rows),
                    if (saved.containsKey(WIDGET_COLUMN) && saved.containsKey(WIDGET_ROW)) {
                        LauncherCell(saved.getInt(WIDGET_COLUMN), saved.getInt(WIDGET_ROW))
                    } else null,
                ) else null
            } else null
        }
        reconcileWidgetIds()
        updateWallpaper()
        updateDefaultHome()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(sanctuary.current, SanctuaryLauncherPolicy.state()) { session, _ -> session }
                    .collectLatest { session ->
                        launcherExit.onSessionChanged(session?.id)
                        refreshProtection(invalidatePolicy = true)
                        outsideProtection = SanctuaryLauncherPolicy.outsideProtectionEnabled(this@NovaLauncherActivity)
                        refreshCatalogue()
                        sanctuaryStatus = session?.let(::sanctuarySnapshot)
                        while (session != null && sanctuaryStatus != null) {
                            val remaining = checkNotNull(sanctuaryStatus).remainingMillis
                            val nextTick = remaining % 1000L
                            delay(if (nextTick == 0L) 1000L else nextTick)
                            sanctuaryStatus = sanctuarySnapshot(session)
                            if (sanctuaryStatus == null) sanctuary.refresh()
                        }
                    }
            }
        }
        val actions = LauncherUiActions(
            save = { next ->
                save(next.copy(launchCounts = model.launchCounts)).also { if (it) offerSmartTemplate() }
            },
            reloadWorkspaceLayout = ::reloadWorkspaceLayout,
            launchApp = { launchApp(it) },
            launchShortcut = ::launchShortcut,
            openWorkspace = ::openWorkspace,
            selectHome = ::openHomeSettings,
            continueWithCurrentHome = { if (defaultHome == true) openHomeSettings() else finish() },
            emergencyPhone = ::openEmergencyPhone,
            reviewSanctuary = { review = true },
            setOutsideProtection = { enabled ->
                if (!SanctuaryLauncherPolicy.setOutsideProtectionEnabled(this, enabled)) {
                    message("The protection setting could not be saved.")
                }
            },
            chooseWallpaper = ::chooseDeviceWallpaper,
            addWidget = { pickWidget(it, 0) },
            removeWidget = ::removeWidget,
            exportLayout = { layoutExport.launch("Nova-Launcher-layout.json") },
            importLayout = { layoutImport.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
            renderWidget = { widget, modifier -> WidgetView(widget, modifier) },
            openSanctuary = ::openSanctuary,
            openAppInfo = ::openAppInfo,
            renameApp = { key -> rawApps.firstOrNull { it.component == key && it.packageName != packageName }
                ?.let { renaming = it } },
            toggleRecentPin = { tracking.togglePin(it) },
            checkDefaultHome = ::checkDefaultHome,
            setAskForDefaultHome = ::setAskForDefaultHome,
            claimDefaultHomePrompt = ::claimDefaultHomePrompt,
            requestDefaultHome = ::requestDefaultHome,
            configureExitProtection = launcherExit::requestConfiguration,
            setSmartFolderPresentation = { mode ->
                if (identitySettings.setSmartFolderPresentation(mode)) smartFolderPresentation = mode
                else message("The smart folder presentation could not be saved.")
            },
            addWidgetAt = ::pickWidget,
            widgetSizes = ::widgetSizes,
            openAppLockSettings = { if (novaSystemForegroundAllowed()) showAppLocks = true },
        )
        fun openPrivateIntelligence(tab: uk.co.traynor.privategallery.intelligence.IntelligenceTab) {
            if (intelligenceResumed() && intelligencePrivateAllowed(this)) {
                startActivity(privateIntelligenceEntryIntent(this, tab))
            } else message("The private briefing is unavailable during Sanctuary.")
        }
        val intelligence = LauncherIntelligenceActions(
            openPrivate = { openPrivateIntelligence(uk.co.traynor.privategallery.intelligence.IntelligenceTab.BRIEFING) },
            openPrivateAt = ::openPrivateIntelligence,
            openDestination = ::openIntelligenceDestination,
            openEvidence = { id -> openIntelligenceEvidence(id) },
            openMessages = {
                novaSystemForegroundAllowed() && intelligenceResumed() && intelligencePrivateAllowed(this) &&
                    launchApp(LauncherBuiltIn.WHATS_UP.app(packageName).component)
            },
            openReminderDraft = {
                novaSystemForegroundAllowed() && launchApp(LauncherBuiltIn.TASKS.app(packageName).component, reminderDraft = true)
            },
            openNotificationReminderReview = { token ->
                novaSystemForegroundAllowed() && launchApp(LauncherBuiltIn.SAFE_NOTIFICATIONS.app(packageName).component,
                    notificationReminderReview = true, companionReviewToken = token)
            },
            openMessageAssistant = {
                novaSystemForegroundAllowed() && launchApp(LauncherBuiltIn.SAFE_NOTIFICATIONS.app(packageName).component,
                    notificationReminderReview = true)
            },
        )
        val systems = LauncherNovaSystemsActions(
            foregroundAllowed = ::novaSystemForegroundAllowed,
            launch = { app -> novaSystemForegroundAllowed() && launchApp(app.component) },
            launchPlaced = { app, placement -> novaSystemForegroundAllowed() && launchApp(app.component, placement) },
            openCoreApp = { app ->
                val entry = LauncherBuiltIn.entries.firstOrNull { it.coreApp == app }
                novaSystemForegroundAllowed() && entry != null && launchApp(entry.app(packageName).component)
            },
            openSystemSettings = ::openNovaSystemSettings,
            openUpdates = {
                novaSystemForegroundAllowed() && runCatching { startActivity(privateNovaUpdatesIntent(this)) }.isSuccess
            },
        )
        setContent {
            SideEffect { screenCapture.contentCommitted() }
            val smart by tracking.state.collectAsState()
            LaunchedEffect(smart.excluded) {
                val counts = model.launchCounts - smart.excluded
                if (counts != model.launchCounts) save(model.copy(launchCounts = counts))
            }
            val utility = activeUtility
            val utilityAllowed = utility != null && decisions[utility.app(packageName).component]?.canLaunch == true
            if (!utilityAllowed) {
                NovaLauncherScreen(model, apps, if (launcherProtected) emptyList() else shortcuts, decisions,
                    defaultHome == true, outsideProtection, actions, homeGeneration, launcherProtected, sanctuaryStatus,
                    intelligence = intelligence,
                    novaSystems = systems,
                    updateWelcome = updateWelcome,
                    acknowledgeUpdateWelcome = { update ->
                        updateWelcomeStore.acknowledge(update).also { if (it) updateWelcome = null }
                    },
                    defaultHomeUi = LauncherDefaultHomeUi(defaultHome, askDefaultHome,
                        canShowDefaultHomePrompt(), homeWindowFocused, defaultHomeOpening),
                    showNotificationBar = statusMode == LauncherStatusMode.ONE_UI,
                    statusMode = statusMode,
                    onStatusModeChange = { mode ->
                        if (store.setStatusMode(mode)) {
                            statusMode = mode
                            applyNotificationBar()
                        } else message("The status mode setting could not be saved.")
                    },
                    onRequestHomeSignalAccess = if (BuildConfig.NOVAOS_TEST_EDITION) null else ({
                        // Recheck real authority at the tap, including a paused Sanctuary session.
                        val allowed = runCatching {
                            launcherHomeSignalRequestAllowed(
                                mode = statusMode,
                                foreground = homeTopResumed && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                                    hasWindowFocus() && !isFinishing && !isDestroyed,
                                unprotected = !launcherProtected && sanctuaryStatus == null && sanctuary.refresh() == null,
                                normalEnvironment = LauncherEnvironment.current(this) == LauncherEnvironment.NORMAL,
                                deviceReady = intelligenceDeviceReady(this) && getSystemService(PowerManager::class.java)?.isInteractive == true,
                                testEdition = BuildConfig.NOVAOS_TEST_EDITION,
                            )
                        }.getOrDefault(false)
                        if (allowed) homeSignalAccess.launch(android.Manifest.permission.READ_PHONE_STATE)
                    }),
                    onHomeSurfaceVisible = { visible ->
                        homeSurfaceVisible = visible
                        applyNotificationBar()
                    },
                    smartState = smart, smartFolderPresentation = smartFolderPresentation, appVisibility = appVisibility,
                    smartSettings = { eligible ->
                        LauncherSmartSettings(tracking, eligible, onClearLegacyHistory = {
                            save(model.copy(launchCounts = emptyMap()))
                        }, onRequestUsageAccess = ::openUsageAccess)
                    })
            }
            LauncherStudioTheme(model.appearance) {
                if (utilityAllowed && utility != null) {
                    LauncherUtilityScreen(
                        checkNotNull(utility.utility),
                        onBack = { activeUtility = null },
                        onOpenWorkspace = { activeUtility = null; openWorkspace() },
                    )
                }
                SanctuaryDialogs()
                LauncherExitProtectionDialogs(launcherExit)
                if (showAppLocks && !launcherProtected) {
                    val selected = remember(appLockRevision) { runCatching { appLock.read() }.getOrNull() }
                    val essential = remember { SanctuaryGuardian.essentialPackages(this) }
                    LauncherAppLockDialog(
                        apps.filter { it.packageName !in essential }, selected,
                        onDismiss = { cancelAppLockAction(); showAppLocks = false },
                        onChange = { key, locked ->
                            editAppLock { appLock.update(key, locked) }
                        },
                        onReset = { editAppLock(appLock::reset) },
                    )
                }
                WidgetPickerSurface()
                RenameLauncherAppDialog()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(neutralHomeIntent())
        // Reopening the same task keeps its existing reminder decision.
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            launcherExit.cancel()
            activeUtility = null
            blocked = null
            review = false
            sanctuaryOpen = false
            picker = null
            homeGeneration++
        }
    }

    override fun onStart() {
        super.onStart()
        runCatching { widgetHost.startListening() }
        callbacksRegistered = runCatching { directory.launcherApps.registerCallback(packageChanges) }.isSuccess
        profileReceiverRegistered = runCatching {
            registerReceiver(profileChanges, IntentFilter().apply {
                addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
                addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
                addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
                addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
                addAction(Intent.ACTION_PROFILE_ADDED)
                addAction(Intent.ACTION_PROFILE_REMOVED)
                addAction(Intent.ACTION_PROFILE_AVAILABLE)
                addAction(Intent.ACTION_PROFILE_UNAVAILABLE)
                addAction(Intent.ACTION_PROFILE_ACCESSIBLE)
                addAction(Intent.ACTION_PROFILE_INACCESSIBLE)
            }, Context.RECEIVER_NOT_EXPORTED)
        }.isSuccess
        refreshCatalogue()
    }

    override fun onResume() {
        super.onResume()
        statusMode = store.statusMode()
        applyNotificationBar()
        reloadWorkspaceLayout()
        refreshProtection()
        screenCapture.resume()
        askDefaultHome = !BuildConfig.NOVAOS_TEST_EDITION && store.askForDefaultHome()
        pendingUsageRefresh = true
        val homeRoleChanged = updateDefaultHome()
        if (homeRoleChanged || rawApps.isEmpty()) refreshCatalogue()
        else lifecycleScope.launch { lifecycle.withResumed { refreshUsageIfEligible() } }
    }

    override fun onPause() {
        screenCapture.pause()
        usageRefresh?.cancel()
        launcherExit.cancel()
        window.insetsController?.show(android.view.WindowInsets.Type.statusBars())
        super.onPause()
    }

    private fun refreshProtection(invalidatePolicy: Boolean = false) {
        val active = SanctuaryLauncherPolicy.launcherProtectionActive(this)
        if (active && (invalidatePolicy || !launcherProtected)) {
            decisions = emptyMap()
            blocked = null
            review = false
            showAppLocks = false
            cancelAppLockAction()
        }
        launcherProtected = active
        appVisibility = SanctuaryLauncherPolicy.visibility(this)
        if (active) {
            screenCapture.protect()
            tracking.suspendExtended()
            picker = null
            widgetFrames.forEach(GuardedWidgetFrame::disableContent)
        }
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        homeTopResumed = isTopResumedActivity
        if (isTopResumedActivity) {
            screenCapture.contentCommitted()
            updateWelcome = updateWelcomeStore.current()
        } else screenCapture.protect()
        applyNotificationBar()
        if (isTopResumedActivity) SanctuaryLauncherPolicy.launcherResumed(this)
        else {
            launcherExit.cancel()
            SanctuaryLauncherPolicy.launcherPaused()
        }
    }

    private fun applyNotificationBar() {
        val controller = window.insetsController ?: return
        val statusBars = android.view.WindowInsets.Type.statusBars()
        if (homeTopResumed && homeSurfaceVisible && statusMode != LauncherStatusMode.ONE_UI) {
            controller.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(statusBars)
        } else {
            controller.show(statusBars)
            controller.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_DEFAULT
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        screenCapture.focusChanged()
        homeWindowFocused = hasFocus
        if (hasFocus) {
            askDefaultHome = !BuildConfig.NOVAOS_TEST_EDITION && store.askForDefaultHome()
            if (updateDefaultHome()) refreshCatalogue()
        }
    }

    override fun onUserLeaveHint() {
        screenCapture.userLeaving()
        cancelAppLockAction()
        super.onUserLeaveHint()
    }

    override fun onStop() {
        if (callbacksRegistered) {
            directory.launcherApps.unregisterCallback(packageChanges)
            callbacksRegistered = false
        }
        if (profileReceiverRegistered) {
            unregisterReceiver(profileChanges)
            profileReceiverRegistered = false
        }
        catalogueJob?.cancel()
        usageRefresh?.cancel()
        runCatching { widgetHost.stopListening() }
        super.onStop()
    }

    override fun onDestroy() {
        cancelAppLockAction()
        screenCapture.close()
        if (isFinishing) releasePendingWidget()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(DEFAULT_HOME_OFFERED, defaultHomeOpening.offered)
        pendingWidget?.let {
            outState.putInt(WIDGET_ID, it.id)
            outState.putString(WIDGET_PROVIDER, it.provider.flattenToString())
            outState.putBoolean(WIDGET_WIDE, it.wide)
            outState.putInt(WIDGET_PAGE, it.page)
            outState.putInt(WIDGET_COLUMNS, it.span.columns)
            outState.putInt(WIDGET_ROWS, it.span.rows)
            it.cell?.let { cell ->
                outState.putInt(WIDGET_COLUMN, cell.column)
                outState.putInt(WIDGET_ROW, cell.row)
            }
        }
    }

    private fun neutralHomeIntent() = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_HOME).setComponent(componentName)

    private fun updateDefaultHome(): Boolean {
        val previous = defaultHome
        defaultHome = readDefaultHome(this)
        return previous != defaultHome
    }

    private fun checkDefaultHome() {
        if (updateDefaultHome()) refreshCatalogue()
        message(launcherDefaultHomeStatus(defaultHome))
    }

    private fun setAskForDefaultHome(ask: Boolean) {
        if (store.setAskForDefaultHome(ask)) askDefaultHome = ask
        else message("The default launcher reminder setting could not be saved.")
    }

    private fun canShowDefaultHomePrompt(): Boolean = homeTopResumed && !launcherProtected && sanctuaryStatus == null &&
        activeUtility == null && blocked == null && !review && !sanctuaryOpen && picker == null && renaming == null

    private fun claimDefaultHomePrompt(): Boolean {
        val safeHome = canShowDefaultHomePrompt() && hasWindowFocus() && !isFinishing &&
            runCatching { sanctuary.refresh() == null }.getOrDefault(false)
        if (!safeHome) return false
        askDefaultHome = !BuildConfig.NOVAOS_TEST_EDITION && store.askForDefaultHome()
        if (updateDefaultHome()) refreshCatalogue()
        return defaultHomeOpening.claim(defaultHome, askDefaultHome, safeHome)
    }

    private fun requestDefaultHome() {
        if (!canShowDefaultHomePrompt() || isFinishing ||
            !runCatching { sanctuary.refresh() == null }.getOrDefault(false)
        ) return
        if (updateDefaultHome()) refreshCatalogue()
        if (defaultHome == true) return
        launcherExit.request {
            val requested = requestDefaultHomeRole(this) { defaultHomeRequest.launch(it) }
            if (!requested) openAndroidHomeSettings()
        }
    }

    private fun refreshCatalogue() {
        catalogueJob?.cancel()
        val previous = rawApps
        val added = pendingAddedPackages.toSet()
        val observedAt = System.currentTimeMillis()
        catalogueJob = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val discovery = runCatching { directory.apps() }
                    val installed = discovery.getOrElse {
                        previous.filter { LauncherBuiltIn.find(packageName, it.component) == null }
                    }
                    val builtIns = LauncherBuiltIn.entries.map { it.app(packageName) }
                    val session = sanctuary.refresh()
                    val policy = SanctuaryLauncherPolicy.appDecisions(applicationContext, installed, allowEnrollment = discovery.isSuccess) +
                        LauncherBuiltIn.entries.associate { it.app(packageName).component to it.decision(session) }
                    val availableShortcuts = if (SanctuaryLauncherPolicy.launcherProtectionActive(applicationContext)) emptyList()
                        else directory.shortcuts(installed)
                    Triple(installed + builtIns, policy, availableShortcuts) to discovery.isSuccess
                }.getOrNull()
            }
            if (result != null) {
                val (catalogue, complete) = result
                val (entries, policy, availableShortcuts) = catalogue
                if (complete) {
                    val installed = entries.filter { LauncherBuiltIn.find(packageName, it.component) == null }
                    val addedKeys = installed.filter { app ->
                        (app.packageName to (app.profile?.user ?: android.os.Process.myUserHandle())) in added
                    }.mapTo(mutableSetOf(), LauncherApp::component)
                    store.observeInstalledApps(installed, observedAt, addedKeys)?.let { model = it }
                    pendingAddedPackages.removeAll(added)
                }
                rawApps = entries
                apps = entries.map(identitySettings::label)
                decisions = policy
                refreshUsageIfEligible()
                if (activeUtility?.let { policy[it.app(packageName).component]?.canLaunch != true } == true) {
                    activeUtility = null
                }
                shortcuts = availableShortcuts
            } else {
                shortcuts = emptyList()
                message("Some installed apps could not be refreshed.")
            }
        }
    }

    private fun reloadWorkspaceLayout() {
        val persisted = store.read()
        if (persisted != model) {
            model = persisted
            updateWallpaper()
        }
    }

    private fun save(next: NovaLauncherState): Boolean {
        val reconciled = next.reconcileUserFolders().fixedHomePages() ?: run {
            message("The selected Home grid has no room for all shortcuts and widgets.")
            return false
        }
        if (model.homeOptions.layoutLocked && (!model.cover.sameHomePages(reconciled.cover) ||
                !model.inner.sameHomePages(reconciled.inner) || model.cover.startPage != reconciled.cover.startPage ||
                model.inner.startPage != reconciled.inner.startPage || model.widgets != reconciled.widgets)) {
            message("Unlock Home layout in Launcher settings to change shortcuts or widgets.")
            return false
        }
        if (!store.save(reconciled)) {
            message("The launcher layout could not be saved.")
            return false
        }
        model = reconciled
        updateWallpaper()
        return true
    }

    private fun updateWallpaper() {
        if (model.appearance.wallpaper == LauncherWallpaper.DEVICE) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(ColorDrawable(Color.rgb(7, 17, 31)))
        }
    }

    private fun openIntelligenceDestination(destination: IntelligenceDestination): Boolean {
        if (!intelligenceResumed() || !intelligenceDeviceReady(this)) return false
        val builtIn = when (destination) {
            IntelligenceDestination.NOTES -> LauncherBuiltIn.NOTES
            IntelligenceDestination.TASKS -> LauncherBuiltIn.TASKS
            IntelligenceDestination.CALENDAR -> LauncherBuiltIn.CALENDAR
            IntelligenceDestination.NOTIFICATIONS -> LauncherBuiltIn.SAFE_NOTIFICATIONS
            IntelligenceDestination.SANCTUARY -> LauncherBuiltIn.SANCTUARY
            IntelligenceDestination.GUARDIAN, IntelligenceDestination.HELD -> return openIntelligenceGuardian(destination)
        }
        if (!runCatching { builtIn.decision(sanctuary.refresh()).canLaunch }.getOrDefault(false)) return false
        val component = builtIn.app(packageName).component
        if (apps.none { it.component == component }) return false
        launchApp(component)
        return true
    }

    private fun launchApp(
        component: String,
        placement: DesktopPlacement? = null,
        authenticated: LauncherAppLockKey? = null,
        reminderDraft: Boolean = false,
        notificationReminderReview: Boolean = false,
        companionReviewToken: String? = null,
    ): Boolean {
        val target = apps.firstOrNull { it.component == component } ?: return false
        val builtIn = LauncherBuiltIn.find(packageName, component)
        if (notificationReminderReview && (builtIn != LauncherBuiltIn.SAFE_NOTIFICATIONS || placement != null ||
                !novaSystemForegroundAllowed() || (companionReviewToken != null &&
                    !uk.co.traynor.privategallery.core.companion.CompanionIncomingSignal.allowed(this)))) return false
        if (reminderDraft && (builtIn != LauncherBuiltIn.TASKS || placement != null || !novaSystemForegroundAllowed())) return false
        if(BuildConfig.NOVAOS_TEST_EDITION && builtIn in setOf(LauncherBuiltIn.SANCTUARY, LauncherBuiltIn.SAFE_NOTIFICATIONS, LauncherBuiltIn.WHATS_UP)) {
            message("Device-wide controls are disabled in Test Edition.")
            return false
        }
        val allowed = runCatching {
            builtIn?.decision(sanctuary.refresh())?.canLaunch
                ?: SanctuaryLauncherPolicy.appDecision(this, target).canLaunch
        }.getOrNull()
        if (allowed == null) {
            message("Sanctuary could not verify this app. Use Android Settings for recovery.")
            return false
        }
        if (!allowed) {
            blocked = target
            return false
        }
        if (builtIn == null) {
            val key = LauncherAppLockKey(target.packageName, target.profileSerial)
            if (authenticated != key) return withAppLock(key, target.label) { launchApp(component, placement, key) }
        }
        if (placement != null) {
            if (builtIn != null || !novaSystemForegroundAllowed() || !startDesktopApp(target, placement)) return false
            recordLauncherSuccess(target)
            return true
        }
        if (builtIn != null) {
            when (builtIn) {
                LauncherBuiltIn.SANCTUARY -> openSanctuary()
                LauncherBuiltIn.SAFE_NOTIFICATIONS -> startActivity(if (notificationReminderReview)
                    GuardianInboxActivity.companionNotificationReviewIntent(this, companionReviewToken) else GuardianInboxActivity.safeNotificationsIntent(this))
                LauncherBuiltIn.WHATS_UP -> startActivity(GuardianInboxActivity.whatsUpIntent(this))
                LauncherBuiltIn.PRIMARY_GALLERY -> startActivity(privateWorkspaceEntryIntent(this, primaryGallery = true))
                else -> {
                    val coreApp = builtIn.coreApp
                    if (coreApp != null) startActivity(if (reminderDraft) privateTaskReminderDraftIntent(this) else privateCoreAppEntryIntent(this, coreApp))
                    else activeUtility = builtIn
                }
            }
            return true
        } else if (directory.start(target)) {
            recordLauncherSuccess(target)
            return true
        }
        else {
            message("This app is no longer available.")
            refreshCatalogue()
            return false
        }
    }

    private fun novaSystemForegroundAllowed() = homeTopResumed && intelligenceResumed() &&
        !isFinishing && !isDestroyed && intelligencePrivateAllowed(this)

    private fun editAppLock(change: () -> Unit) {
        if (!novaSystemForegroundAllowed() || !showAppLocks) return
        if (!authorizeAppLock("Confirm App Lock change") {
                if (!novaSystemForegroundAllowed() || !showAppLocks) return@authorizeAppLock
                if (runCatching(change).isSuccess) appLockRevision++
                else message("App Lock settings could not be saved.")
            }) message("Set up a secure Android screen lock to manage App Lock.")
    }

    private fun withAppLock(key: LauncherAppLockKey, label: String, launch: () -> Boolean): Boolean {
        val locked = runCatching { key in appLock.read() }.getOrElse {
            message("App Lock settings could not be verified. Review Permissions & Access.")
            return false
        }
        if (!locked) return launch()
        if (!homeTopResumed || !intelligenceResumed() || !intelligenceDeviceReady(this)) return false
        return authorizeAppLock("Unlock $label") {
            launch()
        }.also { started ->
            if (!started) message("Use Android screen lock or fingerprint to open this app.")
        }
    }

    private fun authorizeAppLock(title: String, approved: () -> Unit): Boolean {
        pendingAppLockAction?.let(window.decorView::removeCallbacks)
        pendingAppLockAction = null
        return appLock.authorize(title) {
            val action = Runnable {
                pendingAppLockAction = null
                if (homeTopResumed && intelligenceResumed() && !isFinishing && !isDestroyed &&
                    intelligenceDeviceReady(this)) approved()
            }
            pendingAppLockAction = action
            // System authentication can return just before the launcher regains top-resumed state.
            if (homeTopResumed && intelligenceResumed()) action.run()
            else window.decorView.postDelayed(action, 250)
        }
    }

    private fun cancelAppLockAction() {
        pendingAppLockAction?.let(window.decorView::removeCallbacks)
        pendingAppLockAction = null
        appLock.cancel()
    }

    private fun openNovaSystemSettings(action: String): Boolean {
        if (!novaSystemForegroundAllowed()) return false
        val intent = novaSystemSettingsIntent(this, action) ?: return false
        val target = packageManager.resolveActivity(intent, PackageManager.MATCH_SYSTEM_ONLY)?.activityInfo ?: return false
        return runCatching { startActivity(intent.setComponent(ComponentName(target.packageName, target.name))) }.isSuccess
    }

    private fun launchShortcut(shortcut: LauncherShortcut) {
        launchVerifiedShortcut(shortcut, authenticated = false)
    }

    private fun launchVerifiedShortcut(shortcut: LauncherShortcut, authenticated: Boolean): Boolean {
        val allowed = runCatching {
            !SanctuaryLauncherPolicy.launcherProtectionActive(this) &&
                SanctuaryLauncherPolicy.decision(this, shortcut.packageName).canLaunch
        }.getOrDefault(false)
        if (shortcut !in shortcuts || !allowed) {
            message("This shortcut is unavailable during Sanctuary protection.")
            return false
        }
        if (!authenticated) return withAppLock(LauncherAppLockKey(shortcut.packageName, null), shortcut.label) {
            launchVerifiedShortcut(shortcut, authenticated = true)
        }
        if (directory.start(shortcut)) {
            apps.firstOrNull { it.component == shortcut.activityComponent }?.let(::recordLauncherSuccess)
            return true
        }
        message("This app shortcut is no longer available.")
        return false
    }

    private fun openUsageAccess(intent: Intent) {
        if (!isTrackingSafe()) {
            tracking.cancelExtendedConsent()
            message("Usage Access settings are available outside Sanctuary protection.")
            return
        }
        val systemActivity = packageManager.resolveActivity(intent, PackageManager.MATCH_SYSTEM_ONLY)?.activityInfo
        if (systemActivity != null && runCatching {
                usageAccess.launch(intent.setComponent(ComponentName(systemActivity.packageName, systemActivity.name)))
            }.isSuccess) return

        tracking.cancelExtendedConsent()
        message("Android Usage Access settings are unavailable.")
    }

    private fun recordLauncherSuccess(app: LauncherApp) {
        val allowedFriendsLaunch = app.packageName == "com.whatsapp" && app.profileSerial != null &&
            trackingDeviceUnlocked() && runCatching {
                SanctuaryLauncherPolicy.appDecision(this, app) == SanctuaryLauncherPolicy.Decision.APPROVED
            }.getOrDefault(false)
        if (isTrackingSafe() || allowedFriendsLaunch) {
            tracking.recordLaunch(app)
            val smart = tracking.state.value
            if (smart.mode != LauncherTrackingMode.OFF && app.component !in smart.excluded) {
                save(model.withSuccessfulLaunch(app.component))
            }
        }
    }

    private fun trackingDeviceUnlocked(): Boolean =
        getSystemService(KeyguardManager::class.java)?.let { !it.isDeviceLocked && !it.isKeyguardLocked } == true

    private fun isTrackingSafe(): Boolean =
        trackingDeviceUnlocked() && runCatching { sanctuary.refresh() == null }.getOrDefault(false)

    private fun refreshUsageIfEligible() {
        if (!pendingUsageRefresh || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        pendingUsageRefresh = false
        if (!isTrackingSafe()) {
            tracking.suspendExtended()
            return
        }
        val installed = rawApps.filter { it.packageName != packageName }
        usageRefresh?.cancel()
        usageRefresh = lifecycleScope.launch { tracking.refreshExtended(installed) }
    }

    private fun offerSmartTemplate() {
        if (!model.configured) return
        val displays = if (model.separateDisplays) listOf(false, true) else listOf(false)
        for (inner in displays) {
            if (identitySettings.templateHandled(inner)) continue
            val layout = model.layout(inner)
            val next = if (model.widgets.any { it.wide == inner && it.page == 1 }) layout else
                layout.withSmartFolderTemplate(onlyIfEmpty = true,
                    capacity = model.appearance.gridFor(inner).let { it.columns(inner) * it.rows })
            if (next == layout || save(model.withLayout(inner, next))) identitySettings.markTemplateHandled(inner)
        }
    }

    @Composable
    private fun RenameLauncherAppDialog() {
        val target = renaming ?: return
        var label by remember(target) {
            mutableStateOf(identitySettings.label(target).label.takeUnless { it == target.label }.orEmpty())
        }
        GuardianAlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename launcher shortcut") },
            text = {
                OutlinedTextField(
                    value = label, onValueChange = { label = it.take(LauncherIdentitySettings.MAX_LABEL) },
                    label = { Text(target.label) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (identitySettings.saveLabel(target.component, label)) {
                        apps = rawApps.map(identitySettings::label)
                        renaming = null
                    } else message("The shortcut name could not be saved.")
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }

    private fun openWorkspace() {
        startActivity(privateWorkspaceEntryIntent(this))
    }

    private fun openHomeSettings() {
        if(BuildConfig.NOVAOS_TEST_EDITION) {
            message("NovaOS Test Edition is a Home preview.")
            return
        }
        launcherExit.request()
    }

    private fun openAndroidHomeSettings() {
        if (uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION) return
        if (!SanctuaryLauncherPolicy.openHomeSettings(this)) {
            message("Open Settings from Android Quick Settings, then Apps and Default apps to change your Home app.")
        }
    }

    private fun openEmergencyPhone() {
        if (!SanctuaryLauncherPolicy.openEmergencyPhone(this)) message("Use Android's lock-screen Emergency call option.")
    }

    private fun sanctuarySnapshot(session: SanctuarySession): LauncherSanctuaryStatus? {
        val remaining = sanctuary.remainingMillis(session)
        if (remaining <= 0L) return null
        return LauncherSanctuaryStatus(session.mode, remaining, SanctuaryLauncherPolicy.isPaused(session))
    }

    private fun openSanctuary() {
        review = false
        blocked = null
        sanctuaryOpen = true
    }

    private fun startSanctuary(mode: SanctuaryMode) {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        if (!sanctuary.start(mode)) {
            message("A Sanctuary session could not be started.")
            return
        }
        SanctuaryGuardian.start(applicationContext)
        SanctuaryDnd.start(applicationContext)
        SanctuaryLauncherPolicy.signalPolicyChange()
    }

    private fun chooseDeviceWallpaper() {
        if (SanctuaryLauncherPolicy.launcherProtectionActive(this)) {
            message("Device wallpaper selection is available outside Sanctuary. Launcher colours are still editable.")
        } else if (!tryStartSystem(Intent(Intent.ACTION_SET_WALLPAPER))) {
            message("Open Android Settings to change the device wallpaper.")
        }
    }

    private fun openAppInfo(component: String) {
        if (LauncherBuiltIn.find(packageName, component) != null) return
        val target = apps.firstOrNull { it.component == component } ?: return
        if (runCatching { SanctuaryLauncherPolicy.launcherProtectionActive(this) }.getOrDefault(true)) {
            message("App info is available outside Sanctuary protection.")
            return
        }
        if (!directory.openAppInfo(target)) message("App info is no longer available.")
    }

    @Composable
    private fun SanctuaryDialogs() {
        if (sanctuaryOpen) {
            LauncherSanctuaryDialog(
                status = sanctuaryStatus,
                modeMinutes = SanctuaryMode.entries.associateWith { sanctuary.preset(it).minutes },
                guardianStatus = SanctuaryGuardian.status(this),
                onStart = ::startSanctuary,
                onReview = { sanctuaryOpen = false; review = true },
                onPhone = { sanctuaryOpen = false; openEmergencyPhone() },
                onManage = { sanctuaryOpen = false; openWorkspace() },
                onDismiss = { sanctuaryOpen = false },
                onEndEarly = { sanctuaryOpen = false; sanctuaryExitOpen = true },
            )
        }
        if (sanctuaryExitOpen) {
            LauncherSanctuaryExitDialog(
                store = sanctuary,
                onEnded = {
                    SanctuaryGuardian.stop(applicationContext)
                    SanctuaryDnd.reconcile(applicationContext)
                    sanctuaryExitOpen = false
                },
                onDismiss = { sanctuaryExitOpen = false },
                onPhone = { sanctuaryExitOpen = false; openEmergencyPhone() },
            )
        }
        blocked?.let { target ->
            GuardianAlertDialog(
                onDismissRequest = { blocked = null },
                title = { Text("Sanctuary protection") },
                text = { Text(if (appVisibility.hideBlockedApps || appVisibility.hideFromSearch ||
                    appVisibility.hideFromSuggestions || appVisibility.hideFromRecentlyUsed)
                    "This app is blocked by the active Sanctuary rules."
                    else "${target.label} is blocked by the active Sanctuary rules.") },
                confirmButton = {
                    TextButton(onClick = { blocked = null }) { Text("Back to Nova Launcher") }
                },
            )
        }
        if (review) {
            val mode = sanctuaryStatus?.mode
            val labels = apps.filter { it.profile == null }.associate { it.packageName to it.label }
            val current = sanctuary.current.value
            val modes = if (mode != null) listOf(mode) else SanctuaryMode.entries
            GuardianAlertDialog(
                onDismissRequest = { review = false },
                title = { Text("Sanctuary approved apps") },
                text = {
                    LazyColumn(Modifier.heightIn(max = 360.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                        item { Text("Nova Launcher uses the same app rules as Sanctuary. Emergency and Android recovery access remain available.") }
                        if (launcherProtected) {
                            item { Text("Open Sanctuary in NovaOS to review the authenticated app rules.") }
                        }
                        modes.filter { !launcherProtected }.forEach { preset ->
                            item { Text(preset.label, style = MaterialTheme.typography.titleSmall) }
                            val settings = sanctuary.preset(preset)
                            val active = current?.takeIf { it.mode == preset }
                            val packages = when {
                                !(active?.allowExternalApps ?: settings.allowExternalApps) -> emptySet()
                                preset == SanctuaryMode.PANIC -> panicSanctuaryPersonalApps
                                else -> active?.androidApps ?: settings.androidApps
                            }
                            if (packages.isEmpty()) item { Text("No additional apps approved") }
                            items(packages.sorted()) { Text(labels[it] ?: it) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { review = false; openWorkspace() }) { Text("Manage in NovaOS") } },
                dismissButton = { TextButton(onClick = { review = false }) { Text("Done") } },
            )
        }
    }

    private fun pickWidget(wide: Boolean, page: Int) {
        if (model.homeOptions.layoutLocked) return
        if (SanctuaryLauncherPolicy.launcherProtectionActive(this)) {
            message("Widget actions are paused during Sanctuary.")
            return
        }
        if (model.widgets.size >= MAX_LAUNCHER_WIDGETS || pendingWidget != null) {
            message("Remove a widget or finish the open widget request.")
            return
        }
        lifecycleScope.launch {
            val installed = withContext(Dispatchers.IO) {
                runCatching {
                    widgetManager.getInstalledProvidersForProfile(Process.myUserHandle()).filter(::isHomeWidget)
                        .sortedBy { it.loadLabel(packageManager).lowercase() }
                }.getOrDefault(emptyList())
            }
            if (isFinishing || SanctuaryLauncherPolicy.launcherProtectionActive(this@NovaLauncherActivity)) return@launch
            if (installed.isEmpty()) message("No Home widgets are available.")
            else picker = WidgetPicker(wide, page, installed)
        }
    }

    @Composable
    private fun WidgetPickerSurface() {
        val request = picker ?: return
        BackHandler { picker = null }
        val entries = remember(request) { request.providers.map { provider ->
            val packageName = provider.provider.packageName
            val label = provider.loadLabel(packageManager)?.toString()?.takeIf(String::isNotBlank) ?: provider.provider.shortClassName
            val appLabel = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString() }
                .getOrDefault(packageName)
            LauncherWidgetChoice(provider.provider.flattenToString(), label, appLabel)
        } }
        LauncherWidgetStudio(model.homePage(request.wide, request.page), entries,
            sizes = { choice -> widgetSizes(request.providers[entries.indexOf(choice)], request.wide) },
            artwork = { choice, preview ->
                val provider = request.providers[entries.indexOf(choice)]
                val density = resources.displayMetrics.densityDpi
                runCatching {
                    if (preview) provider.loadPreviewImage(this, density)?.let { image ->
                        val width = image.intrinsicWidth
                        val height = image.intrinsicHeight
                        if (width <= 0 || height <= 0) null else {
                            val scale = minOf(1f, 512f / maxOf(width, height))
                            image.toBitmap(width = (width * scale).roundToInt().coerceAtLeast(1),
                                height = (height * scale).roundToInt().coerceAtLeast(1)).asImageBitmap()
                        }
                    } else provider.loadIcon(this, density)?.toBitmap(width = 64, height = 64)?.asImageBitmap()
                }.getOrNull()
            },
            onBack = { picker = null },
            onPlace = { choice, span, cell ->
                picker = null
                bindWidget(request.providers[entries.indexOf(choice)], request.wide, request.page, span, cell)
            },
        )
    }

    internal fun bindWidget(provider: AppWidgetProviderInfo, wide: Boolean) {
        val span = widgetSizes(provider, wide).firstOrNull() ?: return
        bindWidget(provider, wide, 0, span, null)
    }

    private fun bindWidget(provider: AppWidgetProviderInfo, wide: Boolean, page: Int, span: LauncherCellSpan, cell: LauncherCell?) {
        if (!isHomeWidget(provider) ||
            SanctuaryLauncherPolicy.launcherProtectionActive(this) || model.widgets.size >= MAX_LAUNCHER_WIDGETS ||
            pendingWidget != null) return
        val testWidget = LauncherWidget(0, provider.provider.flattenToString(), wide, page)
        if (span !in widgetSizes(provider, wide) || model.placeWidget(testWidget, page, span, cell) == null) {
            message("This widget size cannot fit on the selected page.")
            return
        }
        val id = runCatching { widgetHost.allocateAppWidgetId() }.getOrNull()
        if (id == null || id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            message("The widget host could not allocate a widget.")
            return
        }
        val request = PendingWidget(id, provider.provider, wide, page, span, cell)
        pendingWidget = request
        val alreadyAllowed = runCatching { widgetManager.bindAppWidgetIdIfAllowed(id, provider.provider) }.getOrDefault(false)
        if (alreadyAllowed) configureOrSaveWidget(request)
        else if (runCatching {
                val consent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider)
                widgetBind.launch(systemIntent(consent))
            }.isFailure) {
            releasePendingWidget()
            message("Android could not open the widget permission prompt.")
        }
    }

    private fun configureOrSaveWidget(request: PendingWidget) {
        val provider = validWidgetInfo(request.id, request.provider)
        if (provider == null || SanctuaryLauncherPolicy.launcherProtectionActive(this)) {
            releasePendingWidget()
            return
        }
        if (provider.configure == null) saveWidget(request)
        else if (runCatching {
                widgetHost.startAppWidgetConfigureActivityForResult(this, request.id, 0, CONFIGURE_WIDGET, null)
            }.isFailure) {
            releasePendingWidget()
            message("This widget's configuration screen is unavailable.")
        }
    }

    @Deprecated("AppWidgetHost delivers configuration through the framework Activity result.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != CONFIGURE_WIDGET) return
        val pending = pendingWidget ?: return
        if (resultCode == RESULT_OK) saveWidget(pending) else releasePendingWidget()
    }

    private fun saveWidget(request: PendingWidget) {
        val provider = validWidgetInfo(request.id, request.provider)
        if (provider == null || SanctuaryLauncherPolicy.launcherProtectionActive(this)) {
            releasePendingWidget()
            return
        }
        val widget = LauncherWidget(request.id, request.provider.flattenToString(), request.wide)
        val next = if (request.span in widgetSizes(provider, request.wide)) {
            model.placeWidget(widget, request.page, request.span, request.cell)
        } else null
        if (next == null || !save(next)) {
            releasePendingWidget()
            if (next == null) message("The selected widget space is no longer available.")
        } else pendingWidget = null
    }

    private fun removeWidget(widget: LauncherWidget) {
        if (widget !in model.widgets || SanctuaryLauncherPolicy.launcherProtectionActive(this)) return
        if (save(model.copy(widgets = model.widgets - widget))) releaseWidgetId(widget.id)
    }

    private fun releasePendingWidget() {
        pendingWidget?.let { releaseWidgetId(it.id) }
        pendingWidget = null
    }

    private fun releaseWidgetId(id: Int) {
        runCatching { widgetHost.deleteAppWidgetId(id) }
    }

    private fun reconcileWidgetIds() {
        val owned = runCatching { widgetHost.appWidgetIds.toSet() }.getOrNull() ?: return
        val placed = store.savedWidgetIds()?.toMutableSet() ?: return
        pendingWidget?.let { placed += it.id }
        (owned - placed).forEach(::releaseWidgetId)
    }

    private fun validWidgetInfo(id: Int, component: ComponentName): AppWidgetProviderInfo? = runCatching {
        if (component.packageName == packageName || id !in widgetHost.appWidgetIds) return null
        widgetManager.getAppWidgetInfo(id)?.takeIf { it.provider == component && isHomeWidget(it) }
    }.getOrNull()

    private fun isHomeWidget(provider: AppWidgetProviderInfo): Boolean =
        provider.profile == Process.myUserHandle() && provider.provider.packageName != packageName &&
            (provider.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0

    private fun widgetSizes(widget: LauncherWidget): List<LauncherCellSpan> {
        if (SanctuaryLauncherPolicy.launcherProtectionActive(this)) return emptyList()
        val component = ComponentName.unflattenFromString(widget.provider) ?: return emptyList()
        val provider = validWidgetInfo(widget.id, component) ?: return emptyList()
        val current = model.homePage(widget.wide, widget.page).widgets[widget.id]?.span ?: return emptyList()
        return widgetSizes(provider, widget.wide, current)
    }

    private fun widgetSizes(provider: AppWidgetProviderInfo, wide: Boolean, current: LauncherCellSpan? = null): List<LauncherCellSpan> {
        val grid = model.homeGrid(wide)
        val density = resources.displayMetrics.density
        val metrics = windowManager.currentWindowMetrics
        val insets = metrics.windowInsets.getInsets(android.view.WindowInsets.Type.systemBars() or
            android.view.WindowInsets.Type.displayCutout())
        val windowWidth = metrics.bounds.width()
        val expanded = windowWidth >= LauncherExpandedWidth * density
        val pageWidth = windowWidth - insets.left - insets.right - (if (expanded) 52 else 28) * density
        val cellWidth = pageWidth.coerceAtLeast(1f) / grid.columns
        val cellHeight = launcherHomeRowHeight(model.appearance) * density
        val bounds = LauncherWidgetBounds(this, provider)
        val columns = bounds.horizontal.spans(cellWidth, grid.columns, current?.columns)
        val rows = bounds.vertical.spans(cellHeight, minOf(grid.rows, MAX_HOME_WIDGET_ROWS), current?.rows)
        val supported = columns.flatMap { column -> rows.map { row -> LauncherCellSpan(column, row) } }
        // A folded legacy footprint may still move unchanged. Never combine an undersized
        // saved axis with a fresh choice to create an unsupported new size.
        return if (current == null || current in supported) supported else listOf(current) + supported
    }

    @Composable
    private fun WidgetView(widget: LauncherWidget, modifier: Modifier) {
        if (launcherProtected) {
            Box(modifier) { Text("Widget actions are paused during Sanctuary.") }
            return
        }
        val provider = ComponentName.unflattenFromString(widget.provider)
            ?.let { validWidgetInfo(widget.id, it) }
        if (provider == null) {
            Box(modifier) { Text("Widget unavailable") }
            return
        }
        val edit = LocalEditHomeWidget.current
        val footprint = widget.footprint?.span ?: model.homePage(widget.wide, widget.page).widgets[widget.id]?.span
        @Composable
        fun NativeWidget(viewModifier: Modifier) {
            AndroidView(
                update = { it.onEdit = edit; it.updateFootprint(footprint) },
                factory = { context ->
                    GuardedWidgetFrame(context, widget.id, provider).also { frame ->
                        frame.updateFootprint(footprint)
                        widgetFrames += frame
                    }
                },
                modifier = viewModifier.fillMaxWidth(),
                onReset = null,
                onRelease = { frame -> widgetFrames -= frame; frame.disableContent() },
            )
        }
        if (provider.provider.packageName == LAUNCHER_YOUTUBE_MUSIC_WIDGET_PACKAGE) {
            val track = rememberLauncherWidgetTrack(provider.provider.packageName)
            val density = LocalDensity.current
            val bounds = remember(provider) { LauncherWidgetBounds(this, provider) }
            BoxWithConstraints(modifier.fillMaxWidth()) {
                val widthPx = if (constraints.hasBoundedWidth) with(density) { maxWidth.roundToPx() } else 0
                val heightPx = if (constraints.hasBoundedHeight) with(density) { maxHeight.roundToPx() } else 0
                // Prefer unused native letterbox space; when none exists reserve a
                // small real caption band only if geometry preserves the controls.
                val captionDp = maxOf(18.dp, with(density) { MaterialTheme.typography.labelSmall.fontSize.toDp() } + 5.dp)
                val captionHeight = with(density) { captionDp.roundToPx() }
                val minimumNativeHeight = with(density) { 48.dp.roundToPx() }
                val (hasCaptionSpace, reserveCaption) = if (track != null && constraints.hasBoundedWidth &&
                    constraints.hasBoundedHeight) runCatching {
                    val hostWidth = bounds.horizontal.hostSize(widthPx, footprint?.columns ?: 0)
                    val hostHeight = bounds.vertical.hostSize(heightPx, footprint?.rows ?: 0)
                    val free = LauncherWidgetViewportPolicy.topCaptionFits(widthPx, heightPx, hostWidth, hostHeight, captionHeight)
                    val reserved = !free && heightPx > captionHeight && LauncherWidgetViewportPolicy.reserveCaptionFits(
                        widthPx, heightPx, hostWidth, hostHeight,
                        bounds.vertical.hostSize(heightPx - captionHeight, footprint?.rows ?: 0),
                        captionHeight, minimumNativeHeight)
                    free to reserved
                }.getOrDefault(false to false) else false to false
                NativeWidget(Modifier.fillMaxSize()
                    .then(if (reserveCaption) Modifier.padding(top = captionDp) else Modifier)
                    .then(if (track != null && !hasCaptionSpace && !reserveCaption)
                        Modifier.semantics { stateDescription = track.label } else Modifier))
                if ((hasCaptionSpace || reserveCaption) && track != null) {
                    Text(track.label, Modifier.align(Alignment.TopCenter).padding(horizontal = 6.dp)
                        .heightIn(max = captionDp).clipToBounds(), style = MaterialTheme.typography.labelSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else NativeWidget(modifier)
    }

    /** Widget PendingIntent destinations are opaque. Detach remote content on policy changes
     * and recheck on dispatch so queued Compose work cannot open a stale remote click target. */
    private inner class GuardedWidgetFrame(
        context: android.content.Context,
        id: Int,
        provider: AppWidgetProviderInfo,
    ) : FrameLayout(context) {
        private val widget = runCatching { widgetHost.createView(context, id, provider) }.getOrNull()
        private val bounds = LauncherWidgetBounds(context, provider)
        private var dimensions: SizeF? = null
        private var footprint: LauncherCellSpan? = null

        fun updateFootprint(next: LauncherCellSpan?) {
            if (footprint == next) return
            footprint = next
            requestLayout()
        }

        init {
            if (SanctuaryLauncherPolicy.launcherProtectionActive(context)) disableContent()
            else if (widget != null) addView(widget, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }

        var onEdit: (() -> Unit)? = null
        private val touchSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var editing = false
        private val startEditing = Runnable {
            val edit = onEdit ?: return@Runnable
            if (!isAttachedToWindow || !hasWindowFocus() || childCount == 0 || intercept()) return@Runnable
            editing = true
            // A hold over a media control must never also fire the RemoteViews PendingIntent.
            val now = android.os.SystemClock.uptimeMillis()
            val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, downX, downY, 0)
            try { super.dispatchTouchEvent(cancel) } finally { cancel.recycle() }
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            edit()
        }

        override fun onDetachedFromWindow() {
            removeCallbacks(startEditing)
            super.onDetachedFromWindow()
        }

        fun disableContent() {
            removeCallbacks(startEditing)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            if (childCount != 0) removeAllViews()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY &&
                MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
                // Avoid first measuring RemoteViews at an unsupported size, then measuring again.
                setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
            } else super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            val host = widget ?: return
            if (childCount == 0 || measuredWidth <= 0 || measuredHeight <= 0) return
            val size = runCatching {
                bounds.horizontal.hostSize(measuredWidth, footprint?.columns ?: 0) to
                    bounds.vertical.hostSize(measuredHeight, footprint?.rows ?: 0)
            }.getOrElse { disableContent(); return }
            val (width, height) = size
            if (width > 16_384 || height > 16_384) { disableContent(); return }
            if (host.isLayoutRequested || host.measuredWidth != width || host.measuredHeight != height) {
                host.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
            }
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            val host = widget ?: return
            if (childCount == 0 || width <= 0 || height <= 0 || intercept()) return
            // A Fold's cells can be narrower than the provider's target viewport. Preserve
            // the native content layout and scale its real views (and click targets) together.
            // An intentional smaller span still uses the provider's min-resize range.
            val w = host.measuredWidth
            val h = host.measuredHeight
            if (w <= 0 || h <= 0) return
            val x = (width - w) / 2
            val y = (height - h) / 2
            host.layout(x, y, x + w, y + h)
            val scale = LauncherWidgetViewportPolicy.fitScale(width, height, w, h)
            // Integer View.layout rounds odd differences toward zero. Recover the
            // half-pixel centre on a scaled axis so its real outer edge stays inside
            // the allotted cell, including after a Fold remeasure. Move the actual
            // host (not an image) so Android transforms touch targets with it.
            host.pivotX = w / 2f
            host.pivotY = h / 2f
            host.translationX = LauncherWidgetViewportPolicy.scaledCenterCorrection(width, w, scale)
            host.translationY = LauncherWidgetViewportPolicy.scaledCenterCorrection(height, h, scale)
            host.scaleX = scale
            host.scaleY = scale
            val density = resources.displayMetrics.density
            val size = SizeF(w / density, h / density)
            if (dimensions != size) {
                runCatching { host.updateAppWidgetSize(Bundle(), listOf(size)) }
                    .onSuccess { dimensions = size }
            }
        }

        private fun intercept(): Boolean = SanctuaryLauncherPolicy.launcherProtectionActive(context).also { active ->
            if (active) disableContent()
        }

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (intercept()) return true
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    editing = false
                    downX = event.x
                    downY = event.y
                    removeCallbacks(startEditing)
                    if (onEdit != null) postDelayed(startEditing, android.view.ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> if (kotlin.math.hypot(event.x - downX, event.y - downY) > touchSlop) {
                    removeCallbacks(startEditing)
                }
                else -> removeCallbacks(startEditing)
            }
            return editing || super.dispatchTouchEvent(event) || onEdit != null
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean =
            intercept() || super.dispatchKeyEvent(event)

        override fun onRequestSendAccessibilityEvent(child: View, event: AccessibilityEvent): Boolean =
            !intercept() && super.onRequestSendAccessibilityEvent(child, event)
    }

    private fun systemIntent(intent: Intent): Intent {
        val handler = checkNotNull(packageManager.queryIntentActivities(
            intent, PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY,
        ).firstOrNull()?.activityInfo)
        return intent.setComponent(ComponentName(handler.packageName, handler.name))
    }

    private fun tryStartSystem(intent: Intent) = runCatching { startActivity(systemIntent(intent)) }.isSuccess
    private fun message(value: String) = Toast.makeText(this, value, Toast.LENGTH_SHORT).show()

    companion object {
        internal const val WIDGET_HOST_ID = 70_001
        private const val CONFIGURE_WIDGET = 7_101
        private const val DEFAULT_HOME_OFFERED = "nova-launcher-default-home-offered"
        private const val WIDGET_ID = "nova-launcher-pending-widget"
        private const val WIDGET_PROVIDER = "nova-launcher-pending-provider"
        private const val WIDGET_WIDE = "nova-launcher-pending-wide"
        private const val WIDGET_PAGE = "nova-launcher-pending-page"
        private const val WIDGET_COLUMNS = "nova-launcher-pending-columns"
        private const val WIDGET_ROWS = "nova-launcher-pending-rows"
        private const val WIDGET_COLUMN = "nova-launcher-pending-column"
        private const val WIDGET_ROW = "nova-launcher-pending-row"
    }
}

