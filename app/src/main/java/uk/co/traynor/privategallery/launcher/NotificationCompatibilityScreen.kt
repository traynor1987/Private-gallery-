package uk.co.traynor.privategallery.launcher

import uk.co.traynor.privategallery.ui.NovaCompactCard
import uk.co.traynor.privategallery.ui.NovaCompactSection
import uk.co.traynor.privategallery.ui.NovaCompactStatus
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.guardian.GuardianCallSource
import uk.co.traynor.privategallery.core.guardian.GuardianCapture
import uk.co.traynor.privategallery.core.guardian.GuardianRetention89
import uk.co.traynor.privategallery.core.guardian.GuardianCaptureStore
import uk.co.traynor.privategallery.core.guardian.GuardianNotificationListener
import uk.co.traynor.privategallery.core.guardian.GuardianPipelineDiagnostics
import uk.co.traynor.privategallery.core.guardian.GuardianPresentationAction
import uk.co.traynor.privategallery.core.guardian.ProbeAccount
import uk.co.traynor.privategallery.core.guardian.ProbeResult
import uk.co.traynor.privategallery.core.guardian.SyntheticResult

@Composable
internal fun NotificationCompatibilityScreen(
    foldProbe: Boolean = false,
    onOpenLauncher: (() -> Unit)? = null,
    allowPermissionChanges: Boolean = true,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val status by GuardianNotificationListener.state.collectAsState()
    var access by remember { mutableStateOf(GuardianNotificationListener.hasAccess(context)) }
    var settingsUnavailable by remember { mutableStateOf(false) }
    val cloneSerial by produceState<Long?>(null, context, foldProbe) {
        if (foldProbe) value = withContext(Dispatchers.IO) {
            runCatching {
                LauncherAppDirectory(context).apps()
                    .filter { it.packageName == "com.whatsapp" && it.profile?.isClone == true }
                    .mapNotNull { it.profileSerial }.distinct().singleOrNull()
            }.getOrNull()
        }
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        access = GuardianNotificationListener.hasAccess(context)
    }
    LaunchedEffect(status.connected) { access = GuardianNotificationListener.hasAccess(context) }
    var canPost by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED) }
    val posting = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { canPost = it }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                access = GuardianNotificationListener.hasAccess(context)
                canPost = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    BackHandler(onBack = onBack)

    LauncherPanel("Notification compatibility", onBack) {
        Column(
            Modifier.weight(1f).align(Alignment.CenterHorizontally).widthIn(max = 680.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NovaCompactStatus(
                when {
                    !access -> "Permission Required"
                    !status.connected -> "Compatibility Issue · Android listener disconnected"
                    else -> "Notification listener connected"
                }, "Android notification access", Icons.Default.Notifications,
            )
            NovaCompactCard {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Android notification access can expose notification content. During a test, NovaOS counts WhatsApp " +
                        "events and checks whether text is available. It keeps these counts in memory and never displays or saves message text.",
                        style = MaterialTheme.typography.bodySmall)
            OutlinedButton(enabled = allowPermissionChanges, onClick = {
                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                val system = context.packageManager.resolveActivity(intent, PackageManager.MATCH_SYSTEM_ONLY)?.activityInfo
                settingsUnavailable = system == null || runCatching {
                    settings.launch(intent.setComponent(ComponentName(system.packageName, system.name)))
                }.isFailure
            }) { Text("Review Android notification access") }
            if (settingsUnavailable) Text("Open Android Settings to review Notification access.")
            if (!allowPermissionChanges) Text("Permission changes are available outside Sanctuary protection.")
            val dndAccess = context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true
            Text("Do Not Disturb policy access · " + if (dndAccess) "Granted" else "Off")
            Text("Android interruption filter · " + when (status.filter) {
                NotificationManager.INTERRUPTION_FILTER_ALL -> "Off"
                NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "Priority only"
                NotificationManager.INTERRUPTION_FILTER_ALARMS -> "Alarms only"
                NotificationManager.INTERRUPTION_FILTER_NONE -> "No interruptions"
                else -> "Unavailable"
            })
                }
            }
            NovaCompactSection("Processing trace") {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    GuardianProcessingTrace()
                }
            }
            NovaCompactSection("Compatibility test") {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        "The five-minute test continues while you switch apps or lock the device. Use harmless messages from both accounts. " +
                            "Try one at a time with Samsung Do Not Disturb off and on. Compare which profile counter changes. " +
                            if (foldProbe) "The test app checks for one Android-reported WhatsApp clone."
                            else "Use Sanctuary’s existing Friends enrollment to identify the Dual Messenger profile.",
                    )
                    if (foldProbe) {
                        Text(if (cloneSerial != null) "Android reports one WhatsApp clone."
                            else "A unique WhatsApp clone is unavailable to this test app.")
                    }
                    Button(
                        onClick = {
                            if (status.running) GuardianNotificationListener.stopProbe()
                            else GuardianNotificationListener.startProbe(context, cloneSerial)
                        },
                        enabled = access && status.connected,
                    ) { Text(if (status.running) "Stop test" else "Start five-minute test") }
                    if (status.running) Text("Listening for new WhatsApp test notifications")
                    ProbeAccount.entries.forEach { account ->
                        val result = status.results[account] ?: ProbeResult()
                        Text(account.label, style = MaterialTheme.typography.titleMedium)
                        Text("Notification events ${result.posts} · Text available ${result.withText} · Under DND ${result.underDnd}")
                        val estimated = if (result.unestimatedEvents > 0 && result.estimatedMessages == 0) "Unavailable"
                            else result.estimatedMessages.toString()
                        Text("Estimated unique messages $estimated · Updates ${result.updates} · Group summaries ${result.summaries}")
                        if (result.unestimatedEvents > 0) {
                            Text("Events without a reliable message estimate · ${result.unestimatedEvents}",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Text("Quiet-channel ranking ${result.quietChannel} · Grouped ${result.grouped} · While locked ${result.whileLocked}")
                    }
                    Text("Call notification observations", style = MaterialTheme.typography.titleMedium)
                    Text("Only Android call and missed-call notification events visible to the probe are counted.")
                    GuardianCallSource.entries.forEach { source ->
                        val observed = status.calls[source]
                        Text(if (observed == null) "${source.label} · Not observed"
                            else "${source.label} · Events ${observed.events} · Missed ${observed.missed} · Under DND ${observed.underDnd}")
                    }
                    OutlinedButton(onClick = GuardianNotificationListener::clearProbe) { Text("Clear probe results") }
                }
            }
            NovaCompactSection("NovaOS presentation") {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("NovaOS test notification", style = MaterialTheme.typography.titleMedium)
                    Text("These checks use a notification created by this app. They never dismiss WhatsApp or system alerts.")
                    if (!canPost) OutlinedButton(enabled = allowPermissionChanges,
                        onClick = { posting.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                        Text("Allow NovaOS test notifications")
                    }
                    val canTest = canPost && access && status.connected &&
                        status.synthetic !in setOf(SyntheticResult.WAITING, SyntheticResult.DISMISSING)
                    Button(onClick = { GuardianNotificationListener.postSynthetic(context) }, enabled = canTest) {
                        Text("Test notification presentation")
                    }
                    OutlinedButton(onClick = { GuardianNotificationListener.dismissPresentedTest(context) },
                        enabled = status.synthetic !in setOf(SyntheticResult.WAITING, SyntheticResult.DISMISSING)) {
                        Text("Test dismissal of NovaOS notification")
                    }
                    Surface(
                        Modifier.fillMaxWidth().testTag("guardian-presentation-banner")
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Nova Guardian test", style = MaterialTheme.typography.titleSmall)
                            Text(status.synthetic.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    val dismissal = status.dismissal
                    if (dismissal.posted) Text("Test notification posted")
                    if (dismissal.matched) Text("Test notification identity matched")
                    if (dismissal.requested) Text("Cancellation requested · ${dismissal.mechanism}")
                    dismissal.stillActive?.let { Text(if (it) "Exact notification still active" else "Exact notification removed") }
                    dismissal.failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    status.syntheticDndMatch?.let { Text(if (it) "Notification matched the current interruption filter."
                        else "Android ranking marks the test notification as suppressed by the interruption filter.") }
                    Text("Check the Samsung shade and lock screen to confirm visible behaviour on your Fold.")
                }
            }
            if (allowPermissionChanges) NovaCompactSection("Protected notification handling") {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (allowPermissionChanges) {
                        var foldAccepted by remember { mutableStateOf(GuardianNotificationListener.foldDismissalAccepted(context)) }
                        var externalError by remember { mutableStateOf<String?>(null) }
                            Text("External notification dismissal", style = MaterialTheme.typography.titleMedium)
                        Text("Use the harmless ADB fixture on your Fold. This test only targets that exact shell notification.")
                        OutlinedButton(enabled = access && status.connected && status.synthetic != SyntheticResult.DISMISSING,
                            onClick = {
                                externalError = if (GuardianNotificationListener.dismissExternalTestFixture(context,
                                        GuardianNotificationListener.FOLD_FIXTURE_TAG)) null
                                    else "No matching dismissible test fixture was found."
                            }) { Text("Dismiss harmless external fixture") }
                        if (status.foldFixtureVerified && !foldAccepted) {
                            OutlinedButton(onClick = {
                                foldAccepted = GuardianNotificationListener.confirmFoldDismissal(context)
                            }) { Text("I saw the fixture disappear from Samsung’s panel") }
                        }
                        var mainAccepted by remember { mutableStateOf(GuardianNotificationListener.mainDismissalAccepted(context)) }
                        var automatic by remember { mutableStateOf(GuardianNotificationListener.automaticDismissalEnabled(context)) }
                        if (foldAccepted && !mainAccepted) {
                            Text("Arm the test, then send the exact phrase below as a single message to Main WhatsApp. The test expires after 60 seconds.")
                            status.mainTestMessage?.let { phrase ->
                                androidx.compose.foundation.text.selection.SelectionContainer { Text(phrase) }
                            }
                            OutlinedButton(enabled = status.connected, onClick = {
                                externalError = if (GuardianNotificationListener.armMainDismissalTest(context)) null
                                    else "Connect the listener and enable encrypted capture before testing."
                            }) { Text("Arm one Main WhatsApp dismissal test") }
                        }
                        if (status.mainTestRemoved && !mainAccepted) {
                            OutlinedButton(onClick = { mainAccepted = GuardianNotificationListener.confirmMainDismissal(context) }) {
                                Text("I saw the Main WhatsApp test disappear on my Fold")
                            }
                        }
                        LauncherToggle("Automatically dismiss held Main WhatsApp notifications", automatic) { enabled ->
                            if (GuardianNotificationListener.setAutomaticDismissal(context, enabled)) automatic = enabled
                            else externalError = "Verify the Main WhatsApp test on your Fold before enabling automatic dismissal."
                        }
                        val capture by GuardianCapture.state.collectAsState()
                        if (capture.enabled && !capture.busy && status.connected &&
                            GuardianNotificationListener.configuredFriendsSerial(context) != null) {
                            LauncherToggle("Retain incoming Friends WhatsApp messages", capture.includesFriends) { enabled ->
                                GuardianCapture.setFriendsCapture(context, enabled)
                            }
                            Text("Encrypted device storage · applies to the enrolled Friends profile and respects conversation exclusions.")
                        }
                        var friends by remember { mutableStateOf(GuardianNotificationListener.friendsDismissalEnabled(context)) }
                        LauncherToggle("Dismiss held Friends WhatsApp notifications", friends) { enabled ->
                            if (GuardianNotificationListener.setFriendsDismissal(context, enabled)) friends = enabled
                            else externalError = "The Friends WhatsApp setting could not be saved."
                        }
                        Text("Ordinary alerts stay with WhatsApp. Explicit quiet-collection rules still apply. Friends dismissal requires a verified Dual Messenger profile and permission to retain that conversation.")
                        var recheck by remember { mutableStateOf<String?>(null) }
                        var confirmReconciliation by remember { mutableStateOf(false) }
                        OutlinedButton(enabled = status.connected, onClick = {
                            recheck = GuardianNotificationListener.recheckMainNotifications(context)
                            confirmReconciliation = true
                        }) { Text("Recheck protected notifications") }
                        recheck?.let { Text(it) }
                        if (confirmReconciliation && automatic) {
                            Text("Reconciliation verifies encrypted capture before requesting removal of eligible originals.")
                            OutlinedButton(enabled = status.connected, onClick = {
                                recheck = GuardianNotificationListener.recheckMainNotifications(context, reconcile = true)
                                confirmReconciliation = false
                            }) { Text("Confirm Main WhatsApp reconciliation") }
                        }
                        status.mainDismissal?.let { Text("Main WhatsApp · $it") }
                        var friendsInspection by remember { mutableStateOf<String?>(null) }
                        OutlinedButton(enabled = status.connected, onClick = {
                            friendsInspection = GuardianNotificationListener.inspectFriendsNotifications(context)
                        }) { Text("Check active Friends WhatsApp notifications") }
                        friendsInspection?.let { Text(it) }
                        status.friendsDismissal?.let { Text("Friends WhatsApp · $it") }
                        Text("Samsung may briefly show a notification before Guardian can dismiss it.")

                        externalError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            NovaCompactCard {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    GuardianCaptureControls(allowChanges = allowPermissionChanges, listenerReady = access && status.connected)
                }
            }
            onOpenLauncher?.let { open ->
                OutlinedButton(onClick = open) { Text("Open Guardian Home test launcher") }
            }
        }
    }
}

@Composable
private fun GuardianProcessingTrace() {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide processing trace" else "WhatsApp processing trace") }
    if (!expanded) return
    val observations by GuardianPipelineDiagnostics.recent.collectAsState()
    Text("Saved presentation · ${GuardianSafeNotifications.presentationMode(context).label}")
    Text("This session records counts and outcomes only. Entries with the same slot are updates to the same Android notification.")
    if (observations.isEmpty()) Text("No WhatsApp notification callbacks recorded.")
    observations.takeLast(8).asReversed().forEach { event ->
        val flags = listOfNotNull(if (event.grouped) "grouped" else null, if (event.summary) "summary" else null,
            if (!event.clearable) "non-clearable" else null, if (event.locked) "locked" else null,
            if (event.dnd) "Do Not Disturb" else null)
        Text((listOf("Event ${event.sequence}", "Slot ${event.slot}", event.account.name) + flags).joinToString(" · "),
            style = MaterialTheme.typography.titleSmall)
        Text("${event.mode.label} · ${event.capture}" + (event.entries?.let { " · $it inbound entries" } ?: ""))
        event.assessed?.let { Text("$it assessed · ${event.held ?: 0} held" + (event.latest?.let { latest -> " · ${latest.label}" } ?: "")) }
        event.action?.let { Text(when (it) {
            GuardianPresentationAction.KEEP_ORIGINAL -> "Keep the original"
            GuardianPresentationAction.DISMISS_SILENTLY -> "Dismiss silently"
            GuardianPresentationAction.REPLACE -> "Dismiss and replace"
        }) }
        event.removal?.let { Text(it) }
        event.delivery?.let { Text(it) }
    }
    TextButton(onClick = GuardianPipelineDiagnostics::clear) { Text("Clear processing trace") }
}

@Composable
private fun GuardianCaptureControls(allowChanges: Boolean, listenerReady: Boolean) {
    val context = LocalContext.current
    val health by GuardianCapture.state.collectAsState()
    val captureStage by GuardianCapture.mainCaptureStage.collectAsState()
    val overflows by GuardianCapture.queueOverflows.collectAsState()
    var consent by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    LaunchedEffect(context) { GuardianCapture.refresh(context) }

    Text("Encrypted notification capture", style = MaterialTheme.typography.titleMedium)
    Text("Choose to capture Main WhatsApp, or only conversations selected in Monitored Contacts. " +
        "SMS/MMS always requires a selected conversation. Friends WhatsApp is excluded.")
    Text(when {
        health.busy -> "Checking encrypted archive"
        health.limited -> "Limited Protection · encrypted capture or storage could not be fully verified"
        health.enabled && !listenerReady -> "Limited Protection · notification access or listener connection required"
        health.enabled -> "Capture enabled · ${health.retained ?: 0} retained"
        else -> "Capture off · ${health.retained ?: 0} retained"
    })
    if (health.enabled) Text(if (health.includesMain) "Scope · Main WhatsApp and selected SMS/MMS" else "Scope · Selected conversations only")
    Text(captureStage?.label ?: "No Main notification intake result in this session")
    if (overflows > 0) Text("Capture queue reached capacity · $overflows notification updates could not be processed in this session")
    val diagnostics = health.diagnostics
    Text("Last retained capture · " + (diagnostics?.lastCaptureAt?.let {
        java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it))
    } ?: "Unavailable"))
    Text("Latest local assessment · " + (diagnostics?.decision ?: "Unavailable"))
    if (!health.busy && health.enabled && health.learningCount == null) {
        Text("Local rules available · saved learning examples could not be read")
    }
    Text("The presentation setting controls which original alerts Guardian keeps or replaces. Find captured messages in Guardian Inbox.")
    OutlinedButton(
        enabled = allowChanges && !health.busy && (health.enabled || listenerReady),
        onClick = {
            if (health.enabled) GuardianCapture.setEnabled(context, false) else consent = true
        },
    ) { Text(if (health.enabled) "Stop encrypted capture" else "Enable encrypted capture") }
    if (health.enabled && allowChanges) {
        TextButton(enabled = listenerReady && !health.busy, onClick = { consent = true }) { Text("Change capture scope") }
    }
    Text("Capture · ${GuardianRetention89.label(health.retentionDays)}")
    GuardianRetention89.choices.forEach { days ->
        OutlinedButton(
            enabled = allowChanges && !health.busy && days != health.retentionDays,
            onClick = { GuardianCapture.setRetention(context, days) },
        ) { Text(GuardianRetention89.label(days)) }
    }
    OutlinedButton(enabled = allowChanges && !health.busy, onClick = { confirmClear = true }) {
        Text("Archive Inbox — keep all originals")
    }
    if (consent && allowChanges) GuardianAlertDialog(
        onDismissRequest = { consent = false },
        title = { Text("Choose encrypted capture scope") },
        text = {
            Column {
                Text("Main WhatsApp captures supported incoming messages even before you select contacts. " +
                    "Explicit contact exclusions still apply. Friends WhatsApp is excluded from both options.")
                TextButton(enabled = listenerReady, onClick = {
                    consent = false
                    GuardianCapture.setEnabled(context, true, includeMain = true)
                }) { Text("Capture Main WhatsApp") }
            }
        },
        confirmButton = { TextButton(enabled = listenerReady, onClick = {
            consent = false
            GuardianCapture.setEnabled(context, true)
        }) { Text("Selected conversations only") } },
        dismissButton = { TextButton(onClick = { consent = false }) { Text("Cancel") } },
    )
    if (confirmClear && allowChanges) GuardianAlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Move Inbox messages to History?") },
        text = { Text("This archives messages without deleting any original, recovery copy, training evidence or encryption key. Active holds are skipped. Permanent individual or bulk deletion is a separate confirmed action in Guardian Settings → Messages, retention & recovery.") },
        confirmButton = { TextButton(onClick = {
            confirmClear = false
            GuardianCapture.clear(context)
        }) { Text("Archive Inbox") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}
