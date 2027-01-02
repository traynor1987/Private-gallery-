package uk.co.traynor.privategallery.home2

import uk.co.traynor.privategallery.ui.novaScene
import uk.co.traynor.privategallery.ui.novaPanel
import uk.co.traynor.privategallery.launcher.GuardianInboxActivity
import android.os.CancellationSignal
import android.app.KeyguardManager
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.guardian.GuardianAdaptiveSettings
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryDnd
import uk.co.traynor.privategallery.core.sanctuary.canExtendAdaptiveReviewed
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.WorkOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import uk.co.traynor.privategallery.ui.NovaAppearanceStyle
import uk.co.traynor.privategallery.ui.currentNovaAppearance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import uk.co.traynor.privategallery.core.sanctuary.SANCTUARY_NATIVE_WHATSAPP
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryGuardian
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryMode
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryPreset
import uk.co.traynor.privategallery.core.sanctuary.SanctuarySession
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryWhatsApp
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryWorkspacePause
import uk.co.traynor.privategallery.core.sanctuary.approvedAndroidApps
import uk.co.traynor.privategallery.core.sanctuary.panicSanctuaryPersonalApps
import uk.co.traynor.privategallery.core.sanctuary.sanctuaryEssentialNovaRoutes
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private val SanctuaryShape = RoundedCornerShape(24.dp)

private enum class SanctuaryAppEditor { ALLOWED, VISIBILITY, MODE_APPROVALS }

@Composable
internal fun SanctuaryHome(
    store: SanctuaryStore,
    androidApps: Map<String, String>,
    novaApps: Map<String, String>,
    protectionStatus: String,
    onStart: (SanctuaryMode) -> Boolean,
    onPermissions: () -> Unit,
    onLaunchAndroid: (String) -> Unit,
    onLaunchNova: (String) -> Unit,
    onBack: () -> Unit,
    pinningControls: (@Composable () -> Unit)? = null,
    dndStatus: String? = null,
    onDndSettings: (() -> Unit)? = null,
    onExtended: (() -> Unit)? = null,
    onPhone: (() -> Unit)? = null,
    novaAppUrls: Map<String, String> = emptyMap(),
    onStartFoldTest: ((SanctuaryMode) -> Boolean)? = null,
    onReviewEnd: (() -> Unit)? = null,
    novaAppIcon: (@Composable (String) -> Unit)? = null,
) {
    val session by store.current.collectAsState()
    val policyRevision by SanctuaryLauncherPolicy.state().collectAsState()
    var selected by remember { mutableStateOf(SanctuaryMode.SELF_CARE) }
    var edit by remember { mutableStateOf<SanctuaryMode?>(null) }
    val activity = LocalActivity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var appEditor by remember(session?.id) { mutableStateOf<SanctuaryAppEditor?>(null) }
    val appAuthentication = remember(session?.id) { mutableStateOf<CancellationSignal?>(null) }
    var presetRevision by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var viewHistory by remember { mutableStateOf(false) }
    var viewPeace by remember { mutableStateOf(false) }
    var remaining by remember(store, session?.id, session?.expiresAt) {
        mutableLongStateOf(session?.let(store::remainingMillis) ?: 0L)
    }
    LaunchedEffect(store, session?.id, session?.expiresAt) {
        while (true) {
            val current = store.refresh() ?: break
            remaining = store.remainingMillis(current)
            delay(500)
        }
    }
    DisposableEffect(lifecycle, appAuthentication) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) appEditor = null
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            appAuthentication.value?.cancel()
        }
    }
    fun openAppEditor(editor: SanctuaryAppEditor) {
        if (appAuthentication.value != null) return
        appAuthentication.value = activity?.let { host ->
            authenticateSanctuaryAppManagement(host) { authorised ->
                appAuthentication.value = null
                if (authorised) {
                    message = null
                    appEditor = editor
                }
            }
        }
        if (appAuthentication.value == null) message = "Set an Android screen lock to manage Sanctuary app rules."
    }
    BackHandler(edit != null || appEditor != null || viewHistory || viewPeace) {
        edit = null
        appEditor = null
        viewHistory = false
        viewPeace = false
    }
    if (appEditor == SanctuaryAppEditor.ALLOWED) {
        SanctuaryAllowedAppInstances(store, session?.mode ?: selected, session) { appEditor = null }
        return
    }
    if (appEditor == SanctuaryAppEditor.VISIBILITY) {
        SanctuaryAppVisibilitySettings(store) { appEditor = null }
        return
    }
    val modeAndroidApps = remember(androidApps) { androidApps - SANCTUARY_NATIVE_WHATSAPP }
    if (appEditor == SanctuaryAppEditor.MODE_APPROVALS && session != null) {
        val active = checkNotNull(session)
        SanctuaryLiveAndroidApprovals(active, modeAndroidApps, { appEditor = null }) { packages ->
            store.saveAndroidApprovals(active.id, active.mode, packages).also { saved ->
                if (saved) {
                    SanctuaryLauncherPolicy.signalPolicyChange()
                    presetRevision++
                    appEditor = null
                }
            }
        }
        return
    }
    edit?.let { mode ->
        SanctuaryPresetEditor(
            mode, remember(mode) { store.preset(mode) }, modeAndroidApps, novaApps, novaAppUrls, { edit = null },
        ) {
            if (store.savePreset(mode, it)) {
                presetRevision++
                edit = null
                true
            } else {
                false
            }
        }
        return
    }
    if (viewPeace) {
        KeepMyPeace(store) { viewPeace = false }
        return
    }
    if (viewHistory) {
        SanctuaryHistory(store) { viewHistory = false }
        return
    }
    val presets = remember(store, presetRevision) { SanctuaryMode.entries.associateWith(store::preset) }
    val current = session
    val guardianApprovals = remember(current, store, policyRevision) {
        current?.let { approvedAndroidApps(it, store.launcherSettings()) }.orEmpty()
    }
    val premium = currentNovaAppearance().style == NovaAppearanceStyle.PREMIUM
    val footer: (@Composable () -> Unit)? = if (premium && current != null &&
        (onPhone != null || onReviewEnd != null)) {
        { SanctuarySessionActions(onPhone, onReviewEnd) }
    } else null
    SanctuaryScaffold("Nova Sanctuary", "Focus with room to breathe", onBack, "nova-sanctuary", current?.id, footer) { wide ->
        SanctuaryHero(current, remaining, protectionStatus, selected, presets.getValue(selected), premium)
        message?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("sanctuary-feedback")) }
        if (current == null) {
            if (!premium && activity != null) SanctuaryAutomaticGuardianEntry {
                if (store.refresh() == null) activity.startActivity(GuardianInboxActivity.whatsUpIntent(activity))
            }
            SanctuaryTitle("Choose your mode")
            val onSelect: (SanctuaryMode) -> Unit = { selected = it; message = null }
            if (wide) {
                SanctuaryMode.entries.chunked(2).forEach { group ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        group.forEach { mode ->
                            SanctuaryModeTile(mode, presets.getValue(mode).minutes, selected == mode, premium, Modifier.weight(1f)) { onSelect(mode) }
                        }
                        if (group.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            } else {
                SanctuaryMode.entries.forEach { mode ->
                    SanctuaryModeTile(mode, presets.getValue(mode).minutes, selected == mode, premium, Modifier.fillMaxWidth()) { onSelect(mode) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { edit = selected },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sanctuary-edit-preset"),
                ) { Text("Edit mode") }
                Button(
                    onClick = { message = if (onStart(selected)) null else "Could not start. Check App Guardian setup." },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sanctuary-start"),
                ) { Text("Start ${selected.label}") }
            }
            if (premium && activity != null) SanctuaryAutomaticGuardianEntry {
                if (store.refresh() == null) activity.startActivity(GuardianInboxActivity.whatsUpIntent(activity))
            }
            if (onStartFoldTest != null) {
                SanctuaryMenuRow(
                    "Start a 5-minute Fold test",
                    "Uses this mode’s app choices with App Guardian enabled. Do Not Disturb and pinning stay off.",
                    {
                        message = if (onStartFoldTest(selected)) null
                        else "Could not start the Fold test. Check App Guardian setup."
                    },
                    "sanctuary-fold-test",
                )
            }
        } else {
            SanctuaryLauncher(current, androidApps.filterKeys { it in guardianApprovals }, novaApps, novaAppUrls,
                onLaunchAndroid, onLaunchNova, wide, premium, novaAppIcon)
            if (premium) SanctuaryRestrictionSummary(current, dndStatus)
            SanctuaryMenuRow(
                "Review approved Android apps",
                if (current.mode == SanctuaryMode.PANIC) "See the Panic allowlist and select Friends WhatsApp"
                else "Changes apply to Nova Launcher and App Guardian",
                {
                    openAppEditor(if (current.mode == SanctuaryMode.PANIC) SanctuaryAppEditor.ALLOWED
                        else SanctuaryAppEditor.MODE_APPROVALS)
                }, "sanctuary-review-android-approvals",
            )
            if (current.offerPinning && pinningControls != null) {
                SanctuaryTitle("Android screen pinning")
                Text(
                    "Pinning keeps NovaOS on screen and makes switching to approved Android apps harder. Android provides the unpin gesture.",
                    style = MaterialTheme.typography.bodySmall,
                )
                pinningControls()
            }
            SanctuaryBreathing()
            if (current.adaptiveReason != null && activity != null && !BuildConfig.NOVAOS_TEST_EDITION) {
                val host = activity
                val settings = GuardianAdaptiveSettings.read(host)
                val cap = settings.maximumMinutes.coerceAtMost(60)
                val status = SanctuaryDnd.status(host)
                fun reviewAction(action: (() -> Boolean) -> Boolean) {
                    if (appAuthentication.value != null) return
                    appAuthentication.value = authenticateSanctuaryAppManagement(host) { approved ->
                        appAuthentication.value = null
                        val mayCommit = {
                            approved && !host.isFinishing && !host.isDestroyed &&
                                lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                                host.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false
                        }
                        if (mayCommit()) {
                            message = if (action(mayCommit)) {
                                onExtended?.invoke()
                                null
                            } else "Could not apply the reviewed change. Check the active session and Android DND status."
                        }
                    }
                    if (appAuthentication.value == null) message = "Set an Android screen lock to review Adaptive Sanctuary."
                }
                SanctuaryTitle("Owner-reviewed protection")
                Text("Ends " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(current.expiresAt)) + " · " +
                    current.extensions + " manual extensions. Automatic message analysis pauses during protection.",
                    style = MaterialTheme.typography.bodySmall)
                Text("Manual extension limit: $cap minutes total · 5 minutes at a time, up to six extensions.",
                    style = MaterialTheme.typography.bodySmall)
                SanctuaryAdaptiveExtensionHistory(current.extensions, current.adaptiveExtensionOffsetsMillis)
                if (settings.enabled && canExtendAdaptiveReviewed(current, cap)) {
                    SanctuaryMenuRow(
                        "Extend by 5 minutes",
                        "Requires owner authentication. Does not change app access or protection rules.",
                        { reviewAction { authorized -> store.extendAdaptiveReviewed(current, cap) {
                            authorized() && GuardianAdaptiveSettings.read(host) == settings
                        }.also { if (it) SanctuaryDnd.reconcile(host) } } },
                        "sanctuary-adaptive-manual-extension",
                    )
                }
                Text(status.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("sanctuary-adaptive-dnd-status"))
                SanctuaryMenuRow(
                    if (current.enableDnd) "Turn off Sanctuary DND" else "Enable Sanctuary DND",
                    if (current.enableDnd) "Release only the Nova-owned DND rule."
                    else "Owner authentication required; Android controls call and message exceptions. Ends with this session.",
                    { reviewAction { authorized ->
                        SanctuaryDnd.changeAdaptiveReviewed(host, current, !current.enableDnd, authorized)
                    } }, "sanctuary-adaptive-dnd-review",
                )
                onDndSettings?.let { SanctuaryMenuRow("Android DND access", "Review Android permissions and exceptions", it, "sanctuary-adaptive-dnd-access") }
            }
            if (current.mode == SanctuaryMode.PANIC) {
                SanctuaryCheckIn(remaining, onExtend = { hours ->
                    message = if (store.extend(hours)) {
                        onExtended?.invoke()
                        null
                    } else "The session could not be extended."
                })
            }
            if (!premium || onReviewEnd == null) {
                Text("To end early, use NovaOS Settings → Sanctuary.", style = MaterialTheme.typography.bodySmall)
            }
        }
        val dndSelected = current?.enableDnd ?: presets.getValue(selected).enableDnd
        if (dndSelected || dndStatus == uk.co.traynor.privategallery.core.sanctuary.SanctuaryDndState.CLEANUP_PENDING.label) {
            dndStatus?.let { Text(it, modifier = Modifier.testTag("sanctuary-dnd-status"), style = MaterialTheme.typography.bodySmall) }
            onDndSettings?.let { SanctuaryMenuRow("Do Not Disturb access", "Android controls notification filtering and exceptions", it, "sanctuary-dnd-settings") }
        }
        SanctuaryMenuRow(
            "Allowed Apps", "Review app instances and their Sanctuary rules",
            { openAppEditor(SanctuaryAppEditor.ALLOWED) }, "sanctuary-allowed-apps",
        )
        SanctuaryMenuRow(
            "App Visibility", "Choose which blocked shortcuts are hidden",
            { openAppEditor(SanctuaryAppEditor.VISIBILITY) }, "sanctuary-app-visibility",
        )
        SanctuaryMenuRow("App Guardian setup", "Permissions and protection status", onPermissions, "sanctuary-permissions")
        SanctuaryMenuRow("Keep My Peace", "Private protected time and reflections", { viewPeace = true }, "sanctuary-keep-my-peace")
        SanctuaryMenuRow("Session history", "Recent sessions on this device", { viewHistory = true }, "sanctuary-history")
        if (onPhone != null) SanctuaryMenuRow(
            if (premium) "Priority contacts and Phone" else "Open Phone",
            "Call a trusted contact or reach emergency services",
            onPhone, "sanctuary-open-phone",
        )
        SanctuaryRecoveryNote()
    }
}

@Composable
internal fun SanctuarySettings(
    store: SanctuaryStore,
    onEnded: () -> Unit,
    onBack: () -> Unit,
    exitOnly: Boolean = false,
    onPhone: (() -> Unit)? = null,
) {
    val session by store.current.collectAsState()
    val activity = LocalActivity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current.applicationContext
    val activeSession = session
    val rules = remember(activeSession?.id) { activeSession?.let { sanctuaryChallenges(context, it.mode) } ?: SanctuaryChallenges() }
    val sessionId = session?.id
    var manualProof by remember(sessionId) { mutableStateOf<SanctuaryManualExitProof?>(null) }
    val pauseRequest = remember(sessionId) { mutableStateOf<CancellationSignal?>(null) }
    var pauseUnavailable by remember(sessionId) { mutableStateOf(false) }
    val policyRevision by SanctuaryLauncherPolicy.state().collectAsState()
    val paused = remember(sessionId, policyRevision) { sessionId?.let(SanctuaryWorkspacePause::isPaused) == true }
    DisposableEffect(pauseRequest) {
        onDispose { pauseRequest.value?.cancel() }
    }
    var phrase by remember(session?.id) { mutableStateOf("") }
    var confirming by remember(session?.id) { mutableStateOf(false) }
    var failure by remember(session?.id) { mutableStateOf(false) }
    var challengeAttempt by remember(sessionId) { mutableIntStateOf(0) }
    var phoneUnavailable by remember(sessionId) { mutableStateOf(false) }
    fun resetExitChallenge() {
        challengeAttempt++
        phrase = ""
        confirming = false
        manualProof = null
        failure = false
    }
    DisposableEffect(lifecycle, sessionId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) resetExitChallenge()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val openPhone = (onPhone ?: activity?.let { owner ->
        { phoneUnavailable = !SanctuaryGuardian.openPhone(owner) }
    })?.let { launch ->
        { resetExitChallenge(); launch() }
    }
    LaunchedEffect(store, sessionId) {
        while (sessionId != null && store.refresh()?.id == sessionId) {
            delay(1000)
        }
        store.refresh()
    }
    fun manualExitReady(): Boolean = manualProof?.permits(
        sessionId, challengeAttempt, phrase == SanctuaryStore.END_PHRASE,
    ) == true
    val title = if (exitOnly) "End Sanctuary early" else "Sanctuary settings"
    SanctuaryScaffold(title, "Session and recovery", onBack, "sanctuary-settings", sessionKey = sessionId) {
        SanctuaryTitle("End session")
        if (session == null) {
            Text("There is no active Sanctuary session.")
        } else {
            if (openPhone != null) TextButton(onClick = openPhone, modifier = Modifier.testTag("sanctuary-exit-phone")) {
                Text("Phone and emergency access")
            }
            if (phoneUnavailable) Text("Use Android's lock-screen Emergency call option.")
            Text("${session?.mode?.label} is active. Early exit requires the confirmation phrase, Nova Vault PIN and five-second hold.")
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(SanctuaryStore.END_PHRASE, Modifier.padding(14.dp), fontWeight = FontWeight.SemiBold)
            }
            OutlinedTextField(
                value = phrase,
                onValueChange = { phrase = it; failure = false },
                label = { Text("Confirmation phrase") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("sanctuary-end-phrase"),
            )
            activeSession?.let {
                val attempt = challengeAttempt
                key(it.id, attempt) {
                    SanctuaryChallengeSteps(it, rules, attempt) { proof ->
                        if (challengeAttempt == attempt && sessionId == proof.sessionId &&
                            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                            manualProof = proof
                        }
                    }
                }
            }
            Button(
                onClick = {
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && manualExitReady()) confirming = true
                },
                enabled = manualExitReady(),
                modifier = Modifier.heightIn(min = 48.dp).testTag("sanctuary-end-review"),
            ) { Text("Review end session") }
            if (failure) Text("The session could not be ended.", color = MaterialTheme.colorScheme.error)
        }
        if (!exitOnly && sessionId != null && activity != null) {
            SanctuaryTitle("Pause Android app protection")
            if (paused) {
                Text("Android app protection is paused. It resumes automatically after five minutes.")
            } else {
                Text("Temporarily pause Nova Launcher’s Android app rules and App Guardian. Your Sanctuary session keeps running.")
                OutlinedButton(
                    onClick = {
                        if (pauseRequest.value == null) {
                            pauseRequest.value = SanctuaryWorkspacePause.authenticate(activity, store, sessionId) {
                                pauseRequest.value = null
                            }
                            pauseUnavailable = pauseRequest.value == null
                        }
                    },
                    enabled = pauseRequest.value == null,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("sanctuary-pause-android-protection"),
                ) { Text("Pause for five minutes") }
                if (pauseUnavailable) Text("Could not start authentication. Check your Android screen lock.", color = MaterialTheme.colorScheme.error)
            }
        }
        if (!exitOnly && activeSession == null) {
            if (activity != null) SanctuaryAutomaticGuardianEntry {
                if (store.refresh() == null) activity.startActivity(GuardianInboxActivity.whatsUpIntent(activity))
            }
            SanctuaryChallengeSettings(context)
        }
        if (activeSession != null && activity != null && !rules.passed(false, false, false)) {
            SanctuaryChallengeRecovery(activity, store, activeSession.id, onEnded)
        }
        SanctuaryRecoveryNote()
        if (!exitOnly && activity != null) TextButton(onClick = { GuardianInboxActivity.openPersonalImpact(activity) }) {
            Text("Review personal impact in Guardian")
        }
    }
    if (confirming && sessionId != null) {
        PanicHomeAlertDialog(
            onDismissRequest = ::resetExitChallenge,
            title = { Text("End this Sanctuary session?") },
            text = {
                Column {
                    Text("App Guardian will stop protecting this session.")
                    if (openPhone != null) TextButton(onClick = openPhone,
                        modifier = Modifier.testTag("sanctuary-confirm-phone"),
                    ) { Text("Phone and emergency access") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val approved = confirming && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && manualExitReady()
                    confirming = false
                    if (approved && store.end(phrase, sessionId)) onEnded()
                    else { resetExitChallenge(); failure = true }
                }, modifier = Modifier.testTag("sanctuary-confirm-end")) { Text("End session") }
            },
            dismissButton = { TextButton(onClick = ::resetExitChallenge) { Text("Keep session") } },
        )
    }
}

@Composable
internal fun SanctuaryScaffold(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    tag: String,
    sessionKey: String? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.(wide: Boolean) -> Unit,
) {
    // The mode picker and active session are different layout identities. Key
    // the entire subcomposed tree (not just ScrollState) so a previous
    // unpinned mode-picker branch cannot retain its header/scroll layout
    // when the active session body and critical controls arrive.
    key(sessionKey, footer != null) {
        val scroll = rememberScrollState()
        BoxWithConstraints(Modifier.fillMaxSize().novaScene().safeDrawingPadding().testTag(tag)) {
            val wide = maxWidth >= 600.dp
            val header: @Composable () -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            val body: @Composable ColumnScope.() -> Unit = {
                header()
                content(wide)
            }
            val scrollBody = Modifier.verticalScroll(scroll).padding(horizontal = if (wide) 28.dp else 16.dp)
                .padding(top = 6.dp, bottom = 24.dp)
            if (footer == null) {
                Column(Modifier.align(Alignment.TopCenter).widthIn(max = 1000.dp).fillMaxWidth().then(scrollBody),
                    verticalArrangement = Arrangement.spacedBy(12.dp), content = body)
            } else {
                // Give the critical controls their own measured top bar. Neither the
                // previously scrolled mode picker nor the active scroll body's size can
                // affect their placement. This also avoids a nested weighted column.
                Scaffold(
                    modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 1000.dp).fillMaxSize()
                        .testTag("sanctuary-pinned-session-layout"),
                    containerColor = Color.Transparent,
                    // The outer safeDrawingPadding already owns window insets.
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = {
                        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                            Box(Modifier.fillMaxWidth().padding(horizontal = if (wide) 28.dp else 16.dp, vertical = 6.dp)) {
                                header()
                            }
                            footer()
                        }
                    },
                ) { topBarPadding ->
                    Column(
                        Modifier.fillMaxSize().padding(topBarPadding).then(scrollBody),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) { content(wide) }
                }
            }
        }
    }
}

internal fun sanctuaryDuration(minutes: Int): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return listOfNotNull(
        if (hours == 1) "1 hour" else if (hours > 1) "$hours hours" else null,
        if (rest == 1) "1 minute" else if (rest > 0) "$rest minutes" else null,
    ).joinToString(" ")
}

@Composable
internal fun SanctuaryMode.sanctuaryAccent(premium: Boolean): Color {
    val colors = MaterialTheme.colorScheme
    if (!premium) return colors.primary
    val dark = colors.surface.luminance() < .35f
    return when (this) {
        SanctuaryMode.GAMING -> if (dark) Color(0xFFC8A6FF) else Color(0xFF62339C)
        SanctuaryMode.LEARNING -> colors.primary
        SanctuaryMode.SELF_CARE -> if (dark) Color(0xFF6AE5CE) else Color(0xFF006458)
        SanctuaryMode.WORK -> if (dark) Color(0xFFFFC879) else Color(0xFF784600)
        SanctuaryMode.PANIC -> if (dark) Color(0xFFFFACBD) else Color(0xFF922445)
    }
}

internal val SanctuaryMode.symbol: ImageVector
    get() = when (this) {
        SanctuaryMode.GAMING -> Icons.Default.SportsEsports
        SanctuaryMode.LEARNING -> Icons.Default.School
        SanctuaryMode.SELF_CARE -> Icons.Default.SelfImprovement
        SanctuaryMode.WORK -> Icons.Default.WorkOutline
        SanctuaryMode.PANIC -> Icons.Default.FavoriteBorder
    }

@Composable
private fun SanctuaryHero(
    session: SanctuarySession?, remaining: Long, status: String, selected: SanctuaryMode, preset: SanctuaryPreset, premium: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val mode = session?.mode ?: selected
    val tint = mode.sanctuaryAccent(premium)
    if (premium) {
        SanctuaryPremiumHero(session, remaining, status, selected, preset)
        return
    }
    val panel = colors.surfaceContainer
    val wash = colors.secondaryContainer
    Surface(shape = SanctuaryShape, color = panel, contentColor = colors.onSurface) {
        Column(
            Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(wash, panel))).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SanctuaryIcon(mode.symbol, tint)
                Column(Modifier.weight(1f)) {
                    Text(mode.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    if (session == null) {
                        Text("Ready", color = tint, style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.testTag("sanctuary-countdown"))
                        Text(sanctuaryDuration(preset.minutes), style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.testTag("sanctuary-duration-summary"))
                    } else {
                        Text("Session active", color = tint, style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (session != null) {
                    val span = (session.expiresAt - session.startedAt).coerceAtLeast(1L)
                    val fraction = (remaining.toDouble() / span).toFloat().coerceIn(0f, 1f)
                    Canvas(Modifier.size(50.dp)) {
                        val stroke = 5.dp.toPx()
                        val arcSize = Size(size.width - stroke, size.height - stroke)
                        val origin = Offset(stroke / 2, stroke / 2)
                        drawArc(tint.copy(alpha = .23f), -90f, 360f, false, origin, arcSize, style = Stroke(stroke))
                        drawArc(tint, -90f, fraction * 360f, false, origin, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                    }
                }
            }
            if (session != null) {
                Text("Time remaining", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                Text(sanctuaryClock(remaining), style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("sanctuary-countdown"))
            }
            session?.adaptiveReason?.let { reason ->
                Text("AI-verified Adaptive Sanctuary", color = tint, style = MaterialTheme.typography.labelLarge)
                Text("Reason: ${reason.label}. Launcher controls; extensions and DND require separate owner review.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("sanctuary-adaptive-reason"))
            }
            HorizontalDivider(color = tint.copy(alpha = .25f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Security, null, Modifier.size(18.dp), tint = tint)
                Text(status, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("sanctuary-protection-status"))
            }
        }
    }
}

/** Read-only presentation of the real session; only the store supplies remaining time and mode. */
@Composable
private fun SanctuaryPremiumHero(
    session: SanctuarySession?, remaining: Long, status: String, selected: SanctuaryMode, preset: SanctuaryPreset,
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .35f
    val teal = if (dark) Color(0xFF6AE5CE) else Color(0xFF006458)
    val panel = colors.surfaceContainer
    val mode = session?.mode ?: selected
    val tint = mode.sanctuaryAccent(true)
    Surface(
        shape = SanctuaryShape, color = panel, contentColor = colors.onSurface,
        border = BorderStroke(1.dp, teal.copy(alpha = .42f)),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(lerp(panel, teal, .13f), panel)))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (session != null) {
                val span = (session.expiresAt - session.startedAt).coerceAtLeast(1L)
                val fraction = (remaining.toDouble() / span).toFloat().coerceIn(0f, 1f)
                Text("Protected time", style = MaterialTheme.typography.titleMedium, color = teal,
                    fontWeight = FontWeight.SemiBold)
                BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val ringSize = minOf(maxWidth, 214.dp)
                    Box(Modifier.size(ringSize).testTag("sanctuary-protected-time-ring"),
                        contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val stroke = 6.dp.toPx()
                            val outerInset = 6.dp.toPx()
                            val arcSize = Size(size.width - 2 * outerInset, size.height - 2 * outerInset)
                            val origin = Offset(outerInset, outerInset)
                            drawCircle(teal.copy(alpha = .045f), radius = size.minDimension / 2 - 15.dp.toPx())
                            drawArc(teal.copy(alpha = .15f), -90f, 360f, false, origin, arcSize,
                                style = Stroke(stroke))
                            if (fraction > 0f) {
                                drawArc(teal.copy(alpha = .12f), -90f, fraction * 360f, false, origin, arcSize,
                                    style = Stroke(stroke * 2.1f, cap = StrokeCap.Round))
                                drawArc(teal, -90f, fraction * 360f, false, origin, arcSize,
                                    style = Stroke(stroke, cap = StrokeCap.Round))
                            }
                            drawCircle(teal.copy(alpha = .19f), radius = size.minDimension / 2 - 22.dp.toPx(),
                                style = Stroke(1.dp.toPx()))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(Icons.Default.Security, null, Modifier.size(32.dp), tint = teal)
                            Text(sanctuaryClock(remaining),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFeatureSettings = "tnum", letterSpacing = (-0.4).sp),
                                fontWeight = FontWeight.Bold, modifier = Modifier.testTag("sanctuary-countdown"))
                            Text("Time remaining", style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
            Surface(shape = RoundedCornerShape(16.dp), color = tint.copy(alpha = .08f),
                border = BorderStroke(1.dp, tint.copy(alpha = .24f))) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SanctuaryIcon(mode.symbol, tint)
                    Column(Modifier.weight(1f)) {
                        Text(if (session != null) "Active mode" else "Selected mode",
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                        Text(mode.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (session == null) {
                            Text(sanctuaryDuration(preset.minutes), style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.testTag("sanctuary-duration-summary"))
                        }
                    }
                    if (session == null) Text("Ready", color = tint, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.testTag("sanctuary-countdown"))
                    else Icon(Icons.Default.Check, "Session active", Modifier.size(22.dp), tint = teal)
                }
            }
            session?.adaptiveReason?.let { reason ->
                Text("AI-verified Adaptive Sanctuary", color = tint, style = MaterialTheme.typography.labelLarge)
                Text("Reason: ${reason.label}. Launcher controls; extensions and DND require separate owner review.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("sanctuary-adaptive-reason"))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Security, null, Modifier.size(18.dp), tint = teal)
                Text(status, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("sanctuary-protection-status"))
            }
        }
    }
}

@Composable
private fun SanctuarySessionActions(onPhone: (() -> Unit)?, onReviewEnd: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val emergency: @Composable () -> Unit = {
        onPhone?.let { openPhone ->
            OutlinedButton(onClick = openPhone,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .testTag("sanctuary-emergency-access"),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)) {
                Icon(Icons.Default.Phone, null, Modifier.size(16.dp))
                Text("Emergency access", Modifier.padding(start = 5.dp), textAlign = TextAlign.Center)
            }
        }
    }
    val reviewEnd: @Composable () -> Unit = {
        onReviewEnd?.let { review ->
            OutlinedButton(onClick = review,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .testTag("sanctuary-end-session-review"),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
                border = BorderStroke(1.dp, colors.error.copy(alpha = .55f))) {
                Icon(Icons.Default.Lock, null, Modifier.size(16.dp))
                Text("End session", Modifier.padding(start = 5.dp), textAlign = TextAlign.Center)
            }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = colors.outlineVariant)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            val comfortablePair = maxWidth >= 340.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
            if (onPhone != null && onReviewEnd != null && comfortablePair) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { emergency() }
                    Box(Modifier.weight(1f)) { reviewEnd() }
                }
            } else {
                // A narrow cover viewport or enlarged font must never clip a
                // critical action. Stack full-width touch targets instead.
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    emergency()
                    reviewEnd()
                }
            }
        }
    }
}

/** Flag values describe the selected session policy, never inferred Android enforcement. */
@Composable
private fun SanctuaryRestrictionSummary(session: SanctuarySession, dndStatus: String?) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = SanctuaryShape, color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(14.dp).testTag("sanctuary-restriction-summary"),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Session restrictions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(if (session.enableGuardian) "App Guardian requested · see protection status above"
                else "App Guardian off for this session", style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider()
            Text(if (session.allowExternalApps) "Mode allows approved Android app shortcuts"
                else "Android app shortcuts off", style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider()
            Text(dndStatus ?: if (session.enableDnd) "Do Not Disturb requested" else "Sanctuary Do Not Disturb off",
                style = MaterialTheme.typography.bodyMedium)
            Text("Android manages priority call and message exceptions. Phone and emergency access remain available.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

private fun sanctuaryClock(remaining: Long): String {
    val seconds = (remaining.coerceAtLeast(0L) + 999) / 1000
    return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
}

@Composable
private fun SanctuaryTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun SanctuaryModeTile(
    mode: SanctuaryMode,
    minutes: Int,
    selected: Boolean,
    premium: Boolean,
    modifier: Modifier,
    tag: String = "sanctuary-mode-${mode.name.lowercase(Locale.ROOT)}",
    onClick: () -> Unit,
) {
    val detail = when (mode) {
        SanctuaryMode.GAMING -> "Games and entertainment"
        SanctuaryMode.LEARNING -> "Study and development"
        SanctuaryMode.SELF_CARE -> "Calm and trusted connection"
        SanctuaryMode.WORK -> "Work apps and navigation"
        SanctuaryMode.PANIC -> "Extended breathing room"
    }
    val colors = MaterialTheme.colorScheme
    val accent = mode.sanctuaryAccent(premium)
    val base = colors.surfaceContainer
    val panel = if (premium) lerp(base, accent, if (selected) .14f else .025f)
        else if (selected) colors.secondaryContainer else base
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 72.dp).semantics { this.selected = selected }
            .testTag(tag),
        shape = RoundedCornerShape(if (premium) 20.dp else 17.dp),
        color = panel, contentColor = colors.onSurface,
        border = when {
            selected -> BorderStroke(1.5.dp, accent)
            premium -> BorderStroke(1.dp, accent.copy(alpha = .24f))
            else -> null
        },
    ) {
        Row(Modifier.fillMaxWidth().novaPanel(accent, selected, panel, RoundedCornerShape(if (premium) 20.dp else 17.dp))
            .padding(horizontal = 12.dp, vertical = if (premium) 14.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            SanctuaryIcon(mode.symbol, accent)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(mode.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                Text(sanctuaryDuration(minutes), style = MaterialTheme.typography.labelLarge, color = accent)
            }
            if (selected) Icon(Icons.Default.Check, "Selected", Modifier.size(20.dp), tint = accent)
        }
    }
}

@Composable
internal fun SanctuaryIcon(icon: ImageVector, accent: Color) {
    Surface(shape = RoundedCornerShape(13.dp), color = accent.copy(alpha = .1f),
        border = BorderStroke(1.dp, accent.copy(alpha = .32f))) {
        Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(24.dp), tint = accent)
        }
    }
}

@Composable
private fun SanctuaryPresetEditor(
    mode: SanctuaryMode, initial: SanctuaryPreset, androidApps: Map<String, String>, novaApps: Map<String, String>,
    novaAppUrls: Map<String, String>, onBack: () -> Unit, onSave: (SanctuaryPreset) -> Boolean,
) {
    var duration by remember(mode) { mutableStateOf(initial.minutes.toString()) }
    var android by remember(mode) { mutableStateOf(initial.androidApps) }
    var blockedNova by remember(mode) { mutableStateOf(initial.blockedNovaApps) }
    var allowWhatsApp by remember(mode) { mutableStateOf(initial.allowWhatsApp) }
    val configurableNova = novaApps.filterKeys { id ->
        id !in sanctuaryEssentialNovaRoutes && !SanctuaryWhatsApp.isRelatedApp(id) &&
            novaAppUrls[id]?.let(SanctuaryWhatsApp::isRelatedUrl) != true
    }
    var dnd by remember(mode) { mutableStateOf(initial.enableDnd) }
    var pinning by remember(mode) { mutableStateOf(initial.offerPinning) }
    var guardian by remember(mode) { mutableStateOf(initial.enableGuardian) }
    var externalApps by remember(mode) { mutableStateOf(initial.allowExternalApps) }
    var error by remember(mode) { mutableStateOf(false) }
    val minutes = duration.toIntOrNull()?.takeIf { it in 1..1440 }
    SanctuaryScaffold(mode.label, "Mode preferences", onBack, "sanctuary-preset-editor") {
        OutlinedTextField(
            value = duration, onValueChange = { duration = it.take(4).filter { c -> c in '0'..'9' } },
            label = { Text("Duration in minutes") },
            supportingText = { Text("1 to 1440 minutes · defaults to ${mode.defaultMinutes}") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("sanctuary-preset-duration"),
        )
        Button(
            onClick = {
                minutes?.let {
                    error = !onSave(initial.copy(
                        minutes = it,
                        androidApps = android,
                        blockedNovaApps = blockedNova,
                        allowWhatsApp = allowWhatsApp,
                        enableDnd = dnd,
                        offerPinning = pinning,
                        enableGuardian = guardian,
                        allowExternalApps = externalApps,
                    ))
                }
            },
            enabled = minutes != null,
            modifier = Modifier.heightIn(min = 48.dp).testTag("sanctuary-save-preset"),
        ) { Text("Save mode") }
        if (error) Text("Could not save this preset.", color = MaterialTheme.colorScheme.error)
        SanctuaryTitle("Focus options")
        SanctuaryModeSwitch("Do Not Disturb", "Filters interruptions through Android. Calls and alerts follow your system exceptions.",
            dnd, "sanctuary-option-dnd") { dnd = it }
        SanctuaryModeSwitch("Offer Android screen pinning", "You decide when to pin. Pinning makes Android app switching harder.",
            pinning, "sanctuary-option-pinning") { pinning = it }
        SanctuaryModeSwitch("App Guardian", "Shows the blocking screen when Android detects an unapproved app and permissions are granted.",
            guardian, "sanctuary-option-guardian") { guardian = it }
        SanctuaryModeSwitch("Allow approved Android apps", "Shows your selected Android apps in the launcher. Phone and recovery controls stay available.",
            externalApps, "sanctuary-option-external-apps") { externalApps = it }
        SanctuaryTitle("NovaOS apps")
        Text(
            "Installed NovaOS apps are approved by default. Untick an app to restrict it in this mode. " +
                "Recovery controls stay available.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (mode == SanctuaryMode.PANIC) {
            Text("During Panic, WhatsApp is available only through the selected Friends profile in Nova Launcher.",
                style = MaterialTheme.typography.bodySmall)
        } else {
            SanctuaryModeSwitch(
                "Allow WhatsApp inside NovaOS",
                "Off by default. Turning this on permits WhatsApp destinations, including WhatsApp Web. " +
                    "Chat Lite and the Favourites filter do not isolate conversations.",
                allowWhatsApp, "sanctuary-option-whatsapp",
            ) { allowWhatsApp = it }
        }
        SanctuaryChoices(configurableNova, configurableNova.keys - blockedNova, "internal") { id, enabled ->
            blockedNova = if (enabled) blockedNova - id else blockedNova + id
        }
        SanctuaryTitle("Android apps")
        if (externalApps && mode == SanctuaryMode.PANIC) {
            Text("Panic approves YouTube Music, YouTube, ChatGPT, Samsung Internet and the selected Friends WhatsApp profile.",
                style = MaterialTheme.typography.bodySmall)
            androidApps.filterKeys { it in panicSanctuaryPersonalApps }.values.forEach { label -> Text(label) }
        } else if (externalApps) {
            Text("Select installed apps. Essential device and recovery controls stay available.", style = MaterialTheme.typography.bodySmall)
            SanctuaryChoices(androidApps, android, "android") { id, enabled -> android = if (enabled) android + id else android - id }
        } else {
            Text("The Android allowlist is saved for when this option is enabled again.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun SanctuaryModeSwitch(title: String, description: String, enabled: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(enabled, role = Role.Switch, onValueChange = onChange)
                .testTag(tag).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = enabled, onCheckedChange = null)
        }
    }
}

@Composable
private fun SanctuaryChoices(apps: Map<String, String>, selected: Set<String>, group: String, onChange: (String, Boolean) -> Unit) {
    if (apps.isEmpty()) Text("No available apps in this group.", style = MaterialTheme.typography.bodySmall)
    apps.entries.sortedBy { it.value.lowercase(Locale.ROOT) }.forEach { (id, name) ->
        val checked = id in selected
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onChange(id, it) })
                .testTag("sanctuary-allow-$group-$id").padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Checkbox(checked = checked, onCheckedChange = null)
        }
        HorizontalDivider()
    }
}

@Composable
private fun SanctuaryLauncher(
    session: SanctuarySession, androidApps: Map<String, String>, novaApps: Map<String, String>,
    novaAppUrls: Map<String, String>, onAndroid: (String) -> Unit, onNova: (String) -> Unit, wide: Boolean,
    premium: Boolean, novaAppIcon: (@Composable (String) -> Unit)?,
) {
    SanctuaryTitle("Approved apps")
    val internal = novaApps.filterKeys { session.allowsNovaApp(it, novaAppUrls[it]) }
    val external = androidApps
    if (premium) {
        if (wide && session.allowExternalApps) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) { SanctuaryPremiumLaunchGroup("Inside NovaOS", internal, "internal", onNova, novaAppIcon) }
                Column(Modifier.weight(1f)) { SanctuaryPremiumLaunchGroup("Android apps", external, "android", onAndroid, null) }
            }
        } else {
            if (session.allowExternalApps) SanctuaryPremiumLaunchGroup("Android apps", external, "android", onAndroid, null)
            SanctuaryPremiumLaunchGroup("Inside NovaOS", internal, "internal", onNova, novaAppIcon)
            if (!session.allowExternalApps) Text("Approved Android app shortcuts are off for this mode.", style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    if (!session.allowExternalApps) {
        SanctuaryLaunchGroup("Inside NovaOS", internal, "internal", onNova)
        Text("Approved Android app shortcuts are off for this mode.", style = MaterialTheme.typography.bodySmall)
    } else if (wide) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) { SanctuaryLaunchGroup("Inside NovaOS", internal, "internal", onNova) }
            Column(Modifier.weight(1f)) { SanctuaryLaunchGroup("Android apps", external, "android", onAndroid) }
        }
    } else {
        SanctuaryLaunchGroup("Inside NovaOS", internal, "internal", onNova)
        SanctuaryLaunchGroup("Android apps", external, "android", onAndroid)
    }
}

/** Icons are presentation only, resolved for already-approved app IDs after filtering. */
@Composable
private fun SanctuaryPremiumLaunchGroup(
    label: String, apps: Map<String, String>, group: String, launch: (String) -> Unit,
    novaAppIcon: (@Composable (String) -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = SanctuaryShape, color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
            if (apps.isEmpty()) Text("No available apps in this list.", style = MaterialTheme.typography.bodySmall)
            BoxWithConstraints {
                val count = if (maxWidth >= 260.dp) 3 else 2
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    apps.entries.sortedBy { it.value.lowercase(Locale.ROOT) }.chunked(count).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { (id, name) ->
                                Surface(onClick = { launch(id) }, shape = RoundedCornerShape(15.dp),
                                    color = colors.surfaceContainerHigh, border = BorderStroke(1.dp, colors.outlineVariant),
                                    modifier = Modifier.weight(1f).heightIn(min = 78.dp)
                                        .testTag("sanctuary-launch-$group-$id")) {
                                    Column(Modifier.padding(horizontal = 5.dp, vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (group == "internal" && novaAppIcon != null) novaAppIcon(id)
                                        else SanctuaryAppArtwork(id, group)
                                        Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 2,
                                            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                                    }
                                }
                            }
                            repeat(count - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SanctuaryAppArtwork(id: String, group: String) {
    val context = LocalContext.current.applicationContext
    val bitmap = remember(context, id, group) {
        if (group != "android") null else runCatching {
            context.packageManager.getApplicationIcon(id).toBitmap(64, 64).asImageBitmap()
        }.getOrNull()
    }
    if (bitmap != null) Image(bitmap, null, Modifier.size(36.dp))
    else SanctuaryIcon(Icons.Default.Apps, MaterialTheme.colorScheme.primary)
}

@Composable
private fun SanctuaryLaunchGroup(label: String, apps: Map<String, String>, group: String, launch: (String) -> Unit) {
    Surface(shape = SanctuaryShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Text(apps.size.toString(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
            if (apps.isEmpty()) Text("No available apps in this list.", style = MaterialTheme.typography.bodySmall)
            apps.entries.sortedBy { it.value.lowercase(Locale.ROOT) }.forEach { (id, name) ->
                TextButton(
                    onClick = { launch(id) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("sanctuary-launch-$group-$id"),
                ) {
                    Icon(Icons.Default.Apps, null, Modifier.size(17.dp))
                    Text(name, Modifier.weight(1f).padding(horizontal = 8.dp))
                    Icon(Icons.Default.ChevronRight, null, Modifier.size(17.dp))
                }
            }
        }
    }
}

@Composable
private fun SanctuaryBreathing() {
    var running by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(running) {
        while (running) {
            delay(1000)
            seconds = (seconds + 1) % 14
        }
    }
    val prompt = when {
        !running -> "Take a breath"
        seconds < 4 -> "Breathe in · ${4 - seconds}"
        seconds < 8 -> "Hold gently · ${8 - seconds}"
        else -> "Breathe out · ${14 - seconds}"
    }
    Surface(shape = SanctuaryShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("A moment of calm", style = MaterialTheme.typography.titleMedium)
            Text(prompt, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("sanctuary-breathing-phase"))
            Text("Try naming five things you see, four you feel and three you hear.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { running = !running; seconds = 0 }) { Text(if (running) "Stop breathing timer" else "Start breathing timer") }
        }
    }
}

@Composable
private fun SanctuaryCheckIn(remaining: Long, onExtend: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var response by remember { mutableStateOf<String?>(null) }
    val endingSoon = remaining in 1L..(30 * 60 * 1000L)
    Surface(shape = SanctuaryShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (endingSoon) "Your session ends soon" else "Wellbeing check-in", style = MaterialTheme.typography.titleMedium)
            Text("Take a moment if it feels useful. A response never changes your timer.", style = MaterialTheme.typography.bodySmall)
            if (open || endingSoon) {
                Text("How are you feeling?", style = MaterialTheme.typography.bodyLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Steady", "Unsure", "Overwhelmed").forEach { mood ->
                        TextButton(
                            onClick = { response = mood },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sanctuary-mood-${mood.lowercase(Locale.ROOT)}"),
                            contentPadding = PaddingValues(horizontal = 3.dp),
                        ) { Text(if (response == mood) "✓ $mood" else mood, textAlign = TextAlign.Center) }
                    }
                }
            } else {
                TextButton(onClick = { open = true }, modifier = Modifier.testTag("sanctuary-open-check-in")) { Text("Check in") }
            }
            Text("Extend voluntarily", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(1, 3, 6, 12).forEach { hours ->
                    OutlinedButton(
                        onClick = { onExtend(hours) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sanctuary-extend-$hours"),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) { Text("+${hours}h") }
                }
            }
        }
    }
}

@Composable
private fun SanctuaryLiveAndroidApprovals(
    session: SanctuarySession,
    apps: Map<String, String>,
    onBack: () -> Unit,
    onSave: (Set<String>) -> Boolean,
) {
    var selected by remember(session.id, session.androidApps) { mutableStateOf(session.androidApps) }
    var saveFailed by remember { mutableStateOf(false) }
    SanctuaryScaffold("Approved Android apps", session.mode.label, onBack, "sanctuary-live-android-apps") {
        Text("Changes take effect after you save. Emergency and system recovery apps stay available.")
        if (!session.allowExternalApps) {
            Text("This session disables external apps. Your choices will be available for future sessions that allow them.")
        }
        if (apps.isEmpty()) Text("No installed Android apps are visible.")
        apps.forEach { (packageName, label) ->
            val checked = packageName in selected
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox) { enabled ->
                    selected = if (enabled) selected + packageName else selected - packageName
                    saveFailed = false
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked, onCheckedChange = null)
                Spacer(Modifier.width(10.dp))
                Text(label)
            }
        }
        Button(
            onClick = { saveFailed = !onSave(selected) },
            enabled = selected != session.androidApps,
            modifier = Modifier.testTag("sanctuary-save-live-android-approvals"),
        ) { Text("Save approved apps") }
        if (saveFailed) Text("Could not save changes. Your current approvals are intact.")
    }
}

@Composable
private fun SanctuaryAdaptiveExtensionHistory(count: Int, offsets: List<Long>) {
    if (count <= 0) return
    var expanded by remember { mutableStateOf(false) }
    SanctuaryMenuRow(
        "Extension history", "$count owner-reviewed extensions", { expanded = !expanded },
        "sanctuary-adaptive-extension-history",
    )
    if (expanded) {
        val unavailable = (count - offsets.size).coerceAtLeast(0)
        if (unavailable > 0) Text("$unavailable earlier extensions · individual times unavailable",
            style = MaterialTheme.typography.bodySmall)
        offsets.forEachIndexed { index, offset ->
            val seconds = offset / 1_000L
            Text("Extension ${unavailable + index + 1} · +5 min at ${seconds / 60}m ${seconds % 60}s after start",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SanctuaryHistory(store: SanctuaryStore, onBack: () -> Unit) {
    val entries = remember(store) { store.history() }
    val approvals = remember(store) { store.approvalHistory() }
    val dates = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    SanctuaryScaffold("Session history", "Stored locally on this device", onBack, "sanctuary-history-screen") {
        if (entries.isEmpty()) Text("Completed sessions will appear here.")
        entries.forEach { entry ->
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(entry.mode.label, style = MaterialTheme.typography.titleMedium)
                    Text(dates.format(Date(entry.startedAt)), style = MaterialTheme.typography.bodySmall)
                    Text("${entry.outcome.name.lowercase(Locale.ROOT).replaceFirstChar(Char::uppercaseChar)} · ${entry.extensions} extensions",
                        style = MaterialTheme.typography.bodySmall)
                    entry.adaptiveReason?.let {
                        Text(it.label, style = MaterialTheme.typography.bodySmall)
                        SanctuaryAdaptiveExtensionHistory(entry.extensions, entry.adaptiveExtensionOffsetsMillis)
                    }
                }
            }
        }
        if (approvals.isNotEmpty()) {
            SanctuaryTitle("Approved app changes")
            approvals.forEach { change ->
                Text(
                    "${if (change.approved) "Approved" else "Revoked"} · ${change.packageName}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text("${change.mode.label} · ${dates.format(Date(change.at))}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** A neutral route only: availability/activation status stays behind What’s Up authentication.
 * No permission grant, cancellation, message metadata or automatic manual-session entry here. */
@Composable
internal fun SanctuaryAutomaticGuardianEntry(onReview: () -> Unit) {
    SanctuaryMenuRow(
        "Automatic Guardian pause",
        "Review or change one-time Main WhatsApp permission in authenticated What’s Up. Separate from manual Sanctuary modes.",
        onReview,
        "sanctuary-review-automatic-guardian",
    )
}

@Composable
private fun SanctuaryMenuRow(title: String, subtitle: String, onClick: () -> Unit, tag: String) {
    Surface(
        onClick = onClick, shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().heightIn(min = 62.dp).testTag(tag),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Default.ChevronRight, null)
        }
    }
}

@Composable
private fun SanctuaryRecoveryNote() {
    Text("Recovery and trusted contact", style = MaterialTheme.typography.titleMedium)
    Text(
        "Android Phone, emergency calling and device Settings remain available. To switch Home apps, open Android Settings → Apps → Default apps → Home app. If Nova Launcher cannot open, use the Settings gear from Android Quick Settings. Guardian availability depends on Android.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        "WhatsApp Favourites cannot isolate conversations reliably. Use your phone or an approved trusted communication app.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
