package uk.co.traynor.privategallery.launcher

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Card
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uk.co.traynor.privategallery.core.companion.CompanionIncomingSignal
import uk.co.traynor.privategallery.core.companion.CompanionIncomingAnalysis
import uk.co.traynor.privategallery.core.companion.CompanionIncomingSignalPolicy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import uk.co.traynor.privategallery.core.companion.CompanionDockPolicy
import uk.co.traynor.privategallery.core.companion.CompanionPolicy
import uk.co.traynor.privategallery.core.companion.CompanionChat
import uk.co.traynor.privategallery.core.companion.CompanionVoiceInput
import uk.co.traynor.privategallery.core.companion.companionChatAuthority
import uk.co.traynor.privategallery.home2.openCompanionScheduledReminder
import uk.co.traynor.privategallery.core.companion.CompanionReminderDraft
import uk.co.traynor.privategallery.intelligence.ASSISTANT_QUESTION_LIMIT
import uk.co.traynor.privategallery.intelligence.IntelligenceExchange

/** Original Nova orb. Expression is decorative, not a claim about AI or connection state. */
@Composable
private fun NovaCompanionCharacter(modifier: Modifier = Modifier, attention: CompanionIncomingAnalysis = CompanionIncomingAnalysis.NONE) {
    Canvas(modifier.testTag("nova-companion-character")) {
        val r = size.minDimension / 2f
        val dark = Color(0xFF102642)
        val light = Color(0xFFD4F7FF)
        drawCircle(Brush.radialGradient(listOf(Color(0xFF4BAAD5), dark), center = center, radius = r),
            radius = r * .91f)
        val rim = when (attention) {
            CompanionIncomingAnalysis.HARMFUL -> Color(0xFFFF6868)
            CompanionIncomingAnalysis.CAUTION -> Color(0xFFFFC85C)
            else -> Color(0xFF90D9EE)
        }
        drawCircle(rim, radius = r * .84f, style = Stroke(r * if (attention.warning) .085f else .045f))
        drawRoundRect(dark, topLeft = Offset(center.x - r * .61f, center.y - r * .36f),
            size = Size(r * 1.22f, r * .77f), cornerRadius = CornerRadius(r * .30f))
        drawCircle(light, r * .13f, Offset(center.x - r * .25f, center.y - r * .06f))
        drawCircle(light, r * .13f, Offset(center.x + r * .25f, center.y - r * .06f))
        drawArc(light, 18f, 144f, false,
            topLeft = Offset(center.x - r * .25f, center.y + r * .02f),
            size = Size(r * .50f, r * .26f), style = Stroke(r * .045f, cap = StrokeCap.Round))
        drawCircle(light.copy(alpha = .75f), radius = r * .065f,
            center = Offset(center.x - r * .48f, center.y - r * .57f))
    }
}

/** The orb supplies no authority; completed dialogue may survive a manual minimize in RAM only. */
@Composable
internal fun NovaCompanion(
    canNavigate: (CompanionPolicy.Destination) -> Boolean,
    onDestination: (CompanionPolicy.Destination) -> Boolean,
    modifier: Modifier = Modifier,
    onStartSide: Boolean = false,
    onMoveSide: (() -> Unit)? = null,
    onMoveBy: ((Float, Float) -> Unit)? = null,
    onMoveEnd: (() -> Unit)? = null,
    onBubblePositioned: (LayoutCoordinates?) -> Unit = {},
    onPanelPositioned: (LayoutCoordinates?) -> Unit = {},
    panelMaxHeight: Dp = 440.dp,
    signalSurfaceAllowed: () -> Boolean = { false },
    onSignalReview: ((String) -> Boolean)? = null,
    onMessageAssistant: (() -> Boolean)? = null,
) {
    if (uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION) return
    var expanded by remember { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    var moreTools by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val window = LocalWindowInfo.current
    val liveWindow by rememberUpdatedState(window)
    val liveCanNavigate by rememberUpdatedState(canNavigate)
    // These are composition-scoped, never rememberSaveable or a persistent transcript.
    var attached by remember { mutableStateOf(true) }
    var panelChat by remember { mutableStateOf<CompanionChat?>(null) }
    var minimizedDialogue by remember { mutableStateOf(emptyList<IntelligenceExchange>()) }
    fun mayChat() = runCatching {
        attached && liveWindow.isWindowFocused && liveCanNavigate(CompanionPolicy.Destination.ASK_NOVA)
    }.getOrDefault(false)
    fun mayKeepMinimizedDialogue() = mayChat() &&
        (minimizedDialogue.isEmpty() || companionChatAuthority(context))
    fun closePanel(keepDialogue: Boolean) {
        if (expanded) {
            // Only completed exchanges survive explicit minimization. Retire the old controller
            // immediately, cancelling any review/request/reminder and discarding input.
            minimizedDialogue = if (keepDialogue && mayChat())
                panelChat?.takeIf { it.active() }?.current?.value
                    ?.takeIf { it.memoryReady && !it.memorySaving && it.memoryId == null }
                    ?.exchanges.orEmpty()
            else emptyList()
            panelChat?.retire()
        } else if (!keepDialogue || !mayKeepMinimizedDialogue()) minimizedDialogue = emptyList()
        expanded = false
        unavailable = false
        moreTools = false
    }
    fun collapse() = closePanel(keepDialogue = false)
    fun minimize() = closePanel(keepDialogue = true)
    BackHandler(expanded) { minimize() }
    val latestMoveSide by rememberUpdatedState(onMoveSide)
    val latestStartSide by rememberUpdatedState(onStartSide)
    val latestRtl by rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Rtl)
    val latestMoveBy by rememberUpdatedState(onMoveBy)
    val latestMoveEnd by rememberUpdatedState(onMoveEnd)
    val dockGesture = if (onMoveBy != null) Modifier.pointerInput(Unit) {
        detectDragGestures(
            onDragStart = { minimize() },
            onDragEnd = { latestMoveEnd?.invoke() },
            onDragCancel = { latestMoveEnd?.invoke() },
            onDrag = { change, amount ->
                change.consume()
                latestMoveBy?.invoke(amount.x, amount.y)
            },
        )
    } else if (onMoveSide != null) Modifier.pointerInput(Unit) {
        var horizontalDrag = 0f
        var startSide = latestStartSide
        var rtl = latestRtl
        detectHorizontalDragGestures(
            onDragStart = {
                horizontalDrag = 0f
                startSide = latestStartSide
                rtl = latestRtl
            },
            onHorizontalDrag = { change, amount ->
                change.consume()
                horizontalDrag += amount
            },
            onDragCancel = { horizontalDrag = 0f },
            onDragEnd = {
                val move = latestMoveSide
                if (move != null && startSide == latestStartSide && rtl == latestRtl &&
                    CompanionDockPolicy.shouldSwap(startSide, rtl, horizontalDrag / density)) {
                    minimize()
                    move()
                }
                horizontalDrag = 0f
            },
        )
    } else Modifier
    // Accessibility services may hold an old action when Home is removed.
    DisposableEffect(Unit) {
        attached = true
        onDispose {
            attached = false
            minimizedDialogue = emptyList()
            panelChat?.retire()
            onBubblePositioned(null)
        }
    }
    // The Home gate removes this composition on protection, mode, or lifecycle loss.
    // Window focus can be lost while the orb remains; the volatile dialogue must not survive it.
    LaunchedEffect(window.isWindowFocused) {
        while (attached) {
            if (!mayChat() || !companionChatAuthority(context)) {
                minimizedDialogue = emptyList()
                if (expanded) collapse() else panelChat?.retire()
            } else if (minimizedDialogue.isNotEmpty() && !companionChatAuthority(context)) {
                // No controller (or conversation-memory read) is started while minimized.
                minimizedDialogue = emptyList()
            }
            delay(250)
        }
    }
    val liveSignalSurface by rememberUpdatedState(signalSurfaceAllowed)
    val liveSignalReview by rememberUpdatedState(onSignalReview)
    val signalScope = rememberCoroutineScope()
    val signalPrefs = remember(context) { context.getSharedPreferences("nova-companion", android.content.Context.MODE_PRIVATE) }
    var optedIn by remember(context) { mutableStateOf(CompanionIncomingSignal.optedIn(context)) }
    var lease by remember { mutableStateOf<CompanionIncomingSignalPolicy.Lease?>(null) }
    var signal by remember { mutableStateOf(CompanionIncomingAnalysis.NONE) }
    fun visibleSignalSurface() = attached && optedIn && window.isWindowFocused && liveSignalReview != null && liveSignalSurface()
    DisposableEffect(Unit) { onDispose { CompanionIncomingSignal.close(lease); signal = CompanionIncomingAnalysis.NONE } }
    LaunchedEffect(context, optedIn, window.isWindowFocused) {
        try {
            while (attached) {
                if (!visibleSignalSurface() || !CompanionIncomingSignal.allowed(context)) {
                    CompanionIncomingSignal.close(lease); lease = null; signal = CompanionIncomingAnalysis.NONE
                } else {
                    if (!CompanionIncomingSignal.current(lease)) lease = CompanionIncomingSignal.arm(context, ::visibleSignalSurface)
                    signal = CompanionIncomingSignal.check(context, lease, ::visibleSignalSurface)
                }
                delay(500)
            }
        } finally { CompanionIncomingSignal.close(lease); lease = null; signal = CompanionIncomingAnalysis.NONE }
    }
    val incoming = signal.takeIf {
        CompanionIncomingSignal.current(lease) && visibleSignalSurface() && CompanionIncomingSignal.allowed(context)
    } ?: CompanionIncomingAnalysis.NONE
    val signalShown = incoming.visible()
    val signalWarning = incoming.warning
    fun reviewSignal() {
        val expected = lease
        signalScope.launch {
            val token = CompanionIncomingSignal.reviewToken(context, expected, ::visibleSignalSurface)
            signal = CompanionIncomingAnalysis.NONE
            if (token != null) {
                val launched = visibleSignalSurface() && runCatching { liveSignalReview?.invoke(token) == true }.getOrDefault(false)
                if (launched) collapse() else CompanionIncomingSignal.discardReview(token)
            }
        }
    }
    Column(modifier, horizontalAlignment = if (onStartSide) Alignment.Start else Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (expanded) {
            DisposableEffect(Unit) { onDispose { onPanelPositioned(null) } }
            Card(Modifier.widthIn(max = 320.dp).heightIn(max = panelMaxHeight).testTag("nova-companion-panel")
                .onGloballyPositioned { onPanelPositioned(it) }) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NovaCompanionCharacter(Modifier.size(44.dp), attention = incoming)
                        Spacer(Modifier.size(8.dp))
                        Text("Nova Companion", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = ::minimize) { Text("Close") }
                    }
                    // A live permitted marker is the first thing to review, not another entry in a shortcut grid.
                    // Until the authenticated review opens, never expose source identity, content or counts.
                    // The chat remains the primary interface. Incoming processing is
                    // a separate generic status until an authenticated exact-source review.
                    Text("How can I help?", style = MaterialTheme.typography.titleMedium)
                    if (signalShown) {
                        Surface(color = when (incoming) {
                            CompanionIncomingAnalysis.HARMFUL -> MaterialTheme.colorScheme.errorContainer
                            CompanionIncomingAnalysis.CAUTION -> MaterialTheme.colorScheme.tertiaryContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth().testTag(if (signalWarning)
                                "nova-companion-attention" else "nova-companion-incoming-status")) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(incoming.label, style = MaterialTheme.typography.titleSmall)
                                Text(when (incoming) {
                                    CompanionIncomingAnalysis.PENDING -> "Waiting for the existing approved analysis. No preview or warning is available yet."
                                    CompanionIncomingAnalysis.CAUTION -> "Nova found possible concern in a saved AI prediction. Unlock to review; Guardian protection is unchanged."
                                    CompanionIncomingAnalysis.HARMFUL -> "Nova found a potentially harmful pattern in a saved AI prediction. Unlock to review; Guardian protection is unchanged."
                                    CompanionIncomingAnalysis.LOWER -> "No concern warning from the saved prediction. Unlock if you want to review the message."
                                    CompanionIncomingAnalysis.INSUFFICIENT -> "The saved prediction does not establish a concern. Unlock if you want to review."
                                    CompanionIncomingAnalysis.EXCLUDED -> "No automatic AI result for this notification. You can choose local review."
                                    else -> "No verified AI result is available. You can choose local review."
                                }, style = MaterialTheme.typography.bodyMedium)
                                if (incoming.reviewable) Button(onClick = ::reviewSignal, modifier = Modifier.fillMaxWidth()) {
                                    Text("Review captured notification")
                                }
                            }
                        }
                    } else if (optedIn && liveSignalReview != null && visibleSignalSurface() && CompanionIncomingSignal.allowed(context)) {
                        Text("No incoming attention marker right now.", style = MaterialTheme.typography.bodySmall)
                    }
                    fun navigate(destination: CompanionPolicy.Destination) {
                        if (attached && canNavigate(destination) && onDestination(destination)) collapse()
                        else unavailable = true
                    }
                    FloatingCompanionConversation(
                        allowed = { expanded && mayChat() },
                        takeMinimizedDialogue = {
                            val retained = if (mayKeepMinimizedDialogue()) minimizedDialogue else emptyList()
                            minimizedDialogue = emptyList()
                            retained
                        },
                        onPanelChat = { panelChat = it },
                        onTransferred = ::collapse,
                    )
                    if (onMessageAssistant != null && !signalShown) {
                        OutlinedButton(enabled = attached && canNavigate(CompanionPolicy.Destination.MESSAGES),
                            onClick = {
                                if (attached && canNavigate(CompanionPolicy.Destination.MESSAGES) &&
                                    runCatching { onMessageAssistant() }.getOrDefault(false)) collapse()
                                else unavailable = true
                            }, modifier = Modifier.fillMaxWidth().testTag("companion-message-assistant")) {
                            Text("Review with Nova")
                        }
                    }
                    TextButton(enabled = canNavigate(CompanionPolicy.Destination.ASK_NOVA),
                        onClick = { navigate(CompanionPolicy.Destination.ASK_NOVA) },
                        modifier = Modifier.fillMaxWidth()) { Text("Open full Ask Nova") }
                    val destinations = if (moreTools) listOf(
                        "New reminder" to CompanionPolicy.Destination.NEW_REMINDER,
                        "Reminders & today" to CompanionPolicy.Destination.BRIEFING,
                        "Held messages" to CompanionPolicy.Destination.HELD,
                        "Review messages" to CompanionPolicy.Destination.MESSAGES,
                        "Guardian" to CompanionPolicy.Destination.GUARDIAN,
                        "Notes" to CompanionPolicy.Destination.NOTES,
                        "Tasks" to CompanionPolicy.Destination.TASKS,
                        "Calendar" to CompanionPolicy.Destination.CALENDAR,
                        "Notifications" to CompanionPolicy.Destination.NOTIFICATIONS,
                    ) else emptyList()
                    destinations.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { (label, destination) ->
                                OutlinedButton(modifier = Modifier.weight(1f),
                                    enabled = canNavigate(destination),
                                    onClick = { navigate(destination) }) {
                                    Text(label, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    TextButton(onClick = { moreTools = !moreTools }) {
                        Text(if (moreTools) "Fewer tools" else "More tools")
                    }
                    if (moreTools && liveSignalReview != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Incoming attention", style = MaterialTheme.typography.labelMedium)
                                Text("Off by default. Shows the analysis status of a new eligible notification while Nova is visible; never its content, source or count.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(checked = optedIn, enabled = attached && liveSignalSurface(),
                                onCheckedChange = { enabled ->
                                    if (attached && liveSignalSurface() &&
                                        runCatching { signalPrefs.edit().putBoolean(CompanionIncomingSignal.PREF,enabled).commit() }.getOrDefault(false)) {
                                        optedIn = enabled
                                        if (!enabled) { CompanionIncomingSignal.revoke(); signal = CompanionIncomingAnalysis.NONE }
                                    }
                                }, modifier = Modifier.testTag("companion-incoming-signal-opt-in"))
                        }
                    }
                    if (unavailable) Text("Unavailable under the current settings.", style = MaterialTheme.typography.bodySmall)
                    if (onMoveSide != null) TextButton(onClick = onMoveSide) { Text("Move to other side") }
                }
            }
        }
        FloatingActionButton(onClick = {
            if (attached) {
                if (expanded) minimize()
                else {
                    if (!mayKeepMinimizedDialogue()) minimizedDialogue = emptyList()
                    expanded = true
                }
            }
        },
            modifier = Modifier.size(56.dp).testTag("nova-companion-bubble")
                .then(dockGesture)
                .onGloballyPositioned { onBubblePositioned(it) }
                .semantics {
                    contentDescription = if (expanded) "Close Nova Companion" else if (incoming == CompanionIncomingAnalysis.HARMFUL) "Open Nova Companion, potentially harmful message" else if (signalWarning) "Open Nova Companion, caution" else "Open Nova Companion"
                    if (onMoveSide != null) customActions = listOf(
                        CustomAccessibilityAction("Move Companion to other side") {
                            val move = latestMoveSide
                            if (!attached || move == null) false
                            else {
                                minimize()
                                move()
                                true
                            }
                        }
                    )
                }) {
            NovaCompanionCharacter(Modifier.size(48.dp), attention = incoming)
        }
    }
}

@Composable
internal fun NovaCompanionSetting(enabled: Boolean, available: Boolean, onChange: (Boolean) -> Unit) {
    if (uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION) return
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Nova Companion", style = MaterialTheme.typography.titleMedium)
            Text("Floating assistant on Nova Home. Tap to chat and drag to move. Outside-app sessions are separately enabled.",
                style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.size(12.dp))
        Switch(checked = enabled, onCheckedChange = onChange, enabled = available,
            modifier = Modifier.testTag("nova-companion-setting").semantics { contentDescription = "Enable Nova Companion on Home" })
    }
}


@Composable
private fun FloatingCompanionConversation(
    allowed: () -> Boolean,
    takeMinimizedDialogue: () -> List<IntelligenceExchange>,
    onPanelChat: (CompanionChat?) -> Unit,
    onTransferred: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val liveAllowed by rememberUpdatedState(allowed)
    val chat = remember(context) { CompanionChat(context, scope) { liveAllowed() } }
    DisposableEffect(chat) {
        onPanelChat(chat)
        onDispose {
            onPanelChat(null)
            chat.retire()
        }
    }
    var input by remember { mutableStateOf("") }
    val state by chat.current.collectAsState()
    fun canEnter() = chat.active() && chat.current.value.let {
        it.memoryReady && !it.memorySaving && !it.busy && it.review == null
    }
    val voice = remember(chat) { CompanionVoiceInput(context, scope, ::canEnter) { transcript ->
        input = transcript
    } }
    val voiceState by voice.current.collectAsState()
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        voice.permissionResult(it)
    }
    DisposableEffect(voice) { onDispose { voice.retire() } }
    LaunchedEffect(chat) {
        chat.restoreRemembered(takeMinimizedDialogue())
        while (chat.active()) delay(250)
        input = ""
        voice.retire()
        chat.retire()
    }
    var chatSettings by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(chat.providerTitle(), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = { chatSettings = !chatSettings }) { Text(if (chatSettings) "Hide settings" else "Chat settings") }
    }
    Text(state.connectionStatus, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("companion-connection-status"))
    if (chatSettings) TextButton(enabled = !state.checkingConnection && !state.busy && state.review == null && chat.active(),
        onClick = { chat.checkConnection() }, modifier = Modifier.testTag("companion-check-connection")) { Text("Check connection") }
    if (state.memorySaving) Text("Checking encrypted chat memory…", style = MaterialTheme.typography.bodySmall)
    if (state.memoryError) Text("Chat memory unavailable. Nothing new was saved.", style = MaterialTheme.typography.bodySmall)
    if (state.memoryReady && !state.memorySaving && !state.busy && state.review == null && state.exchanges.isNotEmpty())
        TextButton(onClick = chat::newChat) { Text("New chat") }
    state.exchanges.forEach { exchange ->
        Column(Modifier.fillMaxWidth(), horizontalAlignment=Alignment.End) {
            Surface(color=MaterialTheme.colorScheme.primaryContainer,shape=MaterialTheme.shapes.medium,modifier=Modifier.widthIn(max=258.dp)) {
                Text("You: ${exchange.question}",modifier=Modifier.padding(9.dp),style=MaterialTheme.typography.bodySmall)
            }
        }
        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.Start){
            Surface(color=MaterialTheme.colorScheme.surfaceVariant,shape=MaterialTheme.shapes.medium,modifier=Modifier.widthIn(max=258.dp)){
                Text("Nova: ${exchange.answer}",modifier=Modifier.padding(9.dp),style=MaterialTheme.typography.bodyMedium)
            }
        }
    }
    if (chatSettings && state.reminder == null) TextButton(enabled = canEnter(), onClick = chat::newReminder,
        modifier = Modifier.testTag("companion-create-reminder")) { Text("Create reminder here") }
    state.reminder?.let { draft ->
        CompanionScheduleForm(draft, canConfirm = { chat.active() && !chat.current.value.memorySaving &&
            chat.current.value.reminder === draft }, onConfirm = { exact ->
            val opened = openCompanionScheduledReminder(context, exact) {
                chat.active() && !chat.current.value.memorySaving && chat.current.value.reminder === draft
            }
            if (opened) { chat.clearReminder(); onTransferred() }
            opened
        }, cancel = chat::clearReminder)
    }
    state.review?.let { review ->
        Surface(color = MaterialTheme.colorScheme.tertiaryContainer) {
            Column(Modifier.padding(8.dp)) {
                Text("Send this exact text to ${review.choice.provider.dataRecipients}? Paid limits apply.")
                Text(review.payload)
                Button(onClick = { chat.approve(review) }) { Text("Confirm send") }
                TextButton(onClick = chat::cancelReview) { Text("Cancel send") }
            }
        }
    }
    if (state.busy) {
        Text("Waiting for Nova…")
        TextButton(onClick = chat::cancelRequest) { Text("Cancel request") }
    }
    OutlinedButton(enabled = canEnter(), onClick = {
        if (!canEnter()) return@OutlinedButton
        if (voiceState.listening) voice.cancel()
        else if (voice.hasPermission()) voice.start()
        else microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
    }, modifier = Modifier.fillMaxWidth().testTag("companion-voice-input")) {
        Text(if (voiceState.listening) "Cancel voice input" else "Voice input (on device)")
    }
    voiceState.label?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("companion-voice-state")) }
    OutlinedTextField(input, onValueChange = { if (chat.active()) input = it.take(ASSISTANT_QUESTION_LIMIT) },
        label = { Text("Ask Nova or paste a message") }, maxLines = 3,
        enabled = state.memoryReady && !state.memorySaving && !state.busy && state.review == null && !voiceState.listening, modifier = Modifier.fillMaxWidth().testTag("companion-chat-input"))
    Button(enabled = input.isNotBlank() && state.memoryReady && !state.memorySaving && !state.busy && state.review == null && !voiceState.listening && chat.active(), onClick = {
        if (chat.active()) {
            val text = input
            input = ""
            chat.send(text)
        }
    }, modifier = Modifier.fillMaxWidth().testTag("companion-chat-send")) { Text("Ask Nova") }
    if (state.memoryReady && !state.memorySaving && !state.busy && state.review == null) {
        if (state.memoryId == null) {
            Text("Optional encrypted memory · future chats only. Shared with Home Ask Nova; separate from Primary. Backup requires separate opt-in.", style=MaterialTheme.typography.labelSmall)
            TextButton(onClick = chat::enableMemory) { Text("Remember future chats") }
            if (state.memoryError) TextButton(onClick = chat::disableMemory) { Text("Delete saved launcher chat") }
        } else {
            Text("Memory on · up to 32 exchanges", style = MaterialTheme.typography.labelSmall)
            if(chatSettings) TextButton(onClick = chat::disableMemory) { Text("Turn off & delete memory") }
        }
    }
}



/** Owner can edit the exact reminder inside Companion before authorizing a real
 * Primary task. No source body, date inference on save, or authority in this form. */
@Composable
internal fun CompanionScheduleForm(
    draft: CompanionReminderDraft,
    canConfirm: () -> Boolean,
    onConfirm: (CompanionReminderDraft) -> Boolean,
    cancel: () -> Unit,
) {
    androidx.compose.runtime.key(draft) {
        var title by remember { mutableStateOf(draft.title) }
        var date by remember { mutableStateOf(draft.date?.toString().orEmpty()) }
        var time by remember { mutableStateOf(draft.time?.toString().orEmpty()) }
        var failure by remember { mutableStateOf(false) }
        val exact = CompanionReminderDraft.confirmed(title, date, time)
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth().testTag("companion-schedule-form")) {
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Confirm reminder", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(title, { if (canConfirm()) title = it.take(200) }, label = { Text("Title") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("companion-reminder-title"))
                OutlinedTextField(date, { if (canConfirm()) date = it.take(10) }, label = { Text("Date (YYYY-MM-DD)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("companion-reminder-date"))
                OutlinedTextField(time, { if (canConfirm()) time = it.take(5) }, label = { Text("Time (HH:MM)") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("companion-reminder-time"))
                Text("Nothing saved yet. Confirm these exact details, then unlock Primary to create the reminder.",
                    style = MaterialTheme.typography.bodySmall)
                if (exact == null) Text("Choose an unambiguous future date and time.", style = MaterialTheme.typography.bodySmall)
                if (failure) Text("Could not open secure confirmation. Nothing was saved.", style = MaterialTheme.typography.bodySmall)
                Button(enabled = exact != null && canConfirm(), onClick = {
                    val fresh = CompanionReminderDraft.confirmed(title, date, time)
                    if (fresh != null && canConfirm()) failure = !onConfirm(fresh)
                }, modifier = Modifier.fillMaxWidth().testTag("companion-confirm-reminder")) { Text("Confirm & unlock to save") }
                TextButton(onClick = cancel) { Text("Cancel reminder") }
            }
        }
    }
}
