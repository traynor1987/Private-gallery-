package uk.co.traynor.privategallery.launcher

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import uk.co.traynor.privategallery.core.companion.CompanionOutsideService
import uk.co.traynor.privategallery.core.companion.CompanionChat
import uk.co.traynor.privategallery.core.companion.CompanionCloudConsentPolicy
import uk.co.traynor.privategallery.core.companion.CompanionLocalData
import uk.co.traynor.privategallery.core.companion.CompanionMenuSection
import uk.co.traynor.privategallery.core.companion.CompanionVoiceInput
import uk.co.traynor.privategallery.core.companion.companionChatAuthority
import uk.co.traynor.privategallery.home2.openCompanionScheduledReminder
import uk.co.traynor.privategallery.core.companion.CompanionReminderDraft
import uk.co.traynor.privategallery.intelligence.ASSISTANT_QUESTION_LIMIT
import uk.co.traynor.privategallery.intelligence.IntelligenceExchange

/** Original Nova orb. Expression is decorative, not a claim about AI or connection state. */
@Composable
private fun NovaCompanionCharacter(modifier: Modifier = Modifier, attention: CompanionIncomingAnalysis = CompanionIncomingAnalysis.NONE,
    practicalReady: Boolean = false, hasCard: Boolean = false) {
    var pulse by remember { mutableStateOf(false) }
    LaunchedEffect(hasCard, attention) {
        pulse = false
        if (hasCard && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            repeat(3) {
                pulse = true
                delay(260)
                pulse = false
                delay(260)
            }
        }
    }
    Box(modifier) {
    Canvas(Modifier.fillMaxSize().testTag("nova-companion-character")) {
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
        if (pulse) {
            drawArc(rim, 145f, 70f, false, topLeft = Offset(center.x-r*.96f, center.y-r*.96f),
                size = Size(r*1.92f,r*1.92f), style = Stroke(r*.045f, cap = StrokeCap.Round))
            drawArc(rim, -35f, 70f, false, topLeft = Offset(center.x-r*.96f, center.y-r*.96f),
                size = Size(r*1.92f,r*1.92f), style = Stroke(r*.045f, cap = StrokeCap.Round))
        }
        drawRoundRect(dark, topLeft = Offset(center.x - r * .61f, center.y - r * .36f),
            size = Size(r * 1.22f, r * .77f), cornerRadius = CornerRadius(r * .30f))
        drawCircle(light, r * .13f, Offset(center.x - r * .25f, center.y - r * .06f))
        drawCircle(light, r * .13f, Offset(center.x + r * .25f, center.y - r * .06f))
        drawArc(light, if (attention.warning) 198f else 18f, 144f, false,
            topLeft = Offset(center.x - r * .25f, center.y + r * .02f),
            size = Size(r * .50f, r * .26f), style = Stroke(r * .045f, cap = StrokeCap.Round))
        drawCircle(light.copy(alpha = .75f), radius = r * .065f,
            center = Offset(center.x - r * .48f, center.y - r * .57f))
        // A small teal marker indicates a private practical suggestion, not severity.
        if (attention.practicalReady(practicalReady)) {
            val badge = Offset(center.x + r * .69f, center.y - r * .69f)
            drawCircle(dark, r * .23f, badge)
            drawCircle(Color(0xFF72E0CC), r * .16f, badge)
        }
    }
    if (hasCard) Surface(Modifier.align(Alignment.TopEnd).size(17.dp), shape = RoundedCornerShape(50),
        color = Color(0xFFE74754), border = BorderStroke(1.dp, Color.White)) {
        Box(contentAlignment = Alignment.Center) {
            Text("1", color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.testTag("nova-companion-current-card-badge"))
        }
    }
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
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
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
            focusManager.clearFocus()
            keyboard?.hide()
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
        var lastRestore=0L
        while (attached) {
            if (!mayChat() || !companionChatAuthority(context)) {
                minimizedDialogue = emptyList()
                if (expanded) collapse() else panelChat?.retire()
            } else if (minimizedDialogue.isNotEmpty() && !companionChatAuthority(context)) {
                // No controller (or conversation-memory read) is started while minimized.
                minimizedDialogue = emptyList()
            }
            val now=android.os.SystemClock.elapsedRealtime()
            // The live focused Home surface is the only automatic process restart
            // admission for an existing explicitly reviewed device-only Always-on grant.
            if(mayChat()&&companionChatAuthority(context)&&now-lastRestore>=5_000L){
                lastRestore=now
                if(!CompanionOutsideService.active.value&&CompanionOutsideService.alwaysGrant(context)!=null)
                    CompanionOutsideService.resumeAlwaysFromHome(context)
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
    var reminderAvailable by remember { mutableStateOf(false) }
    var normalPreviews by remember(context) { mutableStateOf(CompanionIncomingSignal.normalPreviews(context)) }
    var incomingPreview by remember { mutableStateOf<String?>(null) }
    fun visibleSignalSurface() = attached && optedIn && window.isWindowFocused && liveSignalReview != null && liveSignalSurface()
    DisposableEffect(Unit) { onDispose { CompanionIncomingSignal.close(lease); signal = CompanionIncomingAnalysis.NONE } }
    LaunchedEffect(context, optedIn, normalPreviews, window.isWindowFocused) {
        try {
            while (attached) {
                if (!visibleSignalSurface() || !CompanionIncomingSignal.allowed(context)) {
                    CompanionIncomingSignal.close(lease); lease = null; signal = CompanionIncomingAnalysis.NONE
                    reminderAvailable = false
                    incomingPreview = null
                } else {
                    if (!CompanionIncomingSignal.current(lease)) lease = CompanionIncomingSignal.arm(context, ::visibleSignalSurface)
                    val nextSignal = CompanionIncomingSignal.check(context, lease, ::visibleSignalSurface)
                    val nextReminder = nextSignal == CompanionIncomingAnalysis.LOWER &&
                        CompanionIncomingSignal.reminderAvailable(context, lease, ::visibleSignalSurface)
                    // Both hosts may show the same exact marker and separately authorised preview.
                    // Publish only after the exact practical suggestion has been revalidated.
                    val nextPreview = if (nextSignal == CompanionIncomingAnalysis.LOWER && normalPreviews)
                        CompanionIncomingSignal.preview(context, lease, ::visibleSignalSurface) else null
                    signal = nextSignal
                    reminderAvailable = nextReminder
                    incomingPreview = nextPreview
                }
                delay(500)
            }
        } finally { CompanionIncomingSignal.close(lease); lease = null; signal = CompanionIncomingAnalysis.NONE }
    }
    val incoming = signal.takeIf {
        CompanionIncomingSignal.current(lease) && visibleSignalSurface() && CompanionIncomingSignal.allowed(context)
    } ?: CompanionIncomingAnalysis.NONE
    val signalShown = incoming.visible() && (incoming != CompanionIncomingAnalysis.LOWER || (normalPreviews && !reminderAvailable))
    val cardVisible = incoming.reviewable && incoming.popupVisible(normalPreviews, reminderAvailable)
    val safePreview = incomingPreview.takeIf { incoming == CompanionIncomingAnalysis.LOWER &&
        normalPreviews && CompanionIncomingSignal.normalPreviews(context) }
    val showReminder = incoming.practicalReady(reminderAvailable)
    val signalWarning = incoming.warning
    fun reviewSignal(practical: Boolean = false) {
        val expected = lease
        signalScope.launch {
            if (practical && !CompanionIncomingSignal.reminderAvailable(context, expected, ::visibleSignalSurface)) return@launch
            val token = CompanionIncomingSignal.reviewToken(context, expected, ::visibleSignalSurface)
            signal = CompanionIncomingAnalysis.NONE
            incomingPreview = null
            if (token != null) {
                val launched = visibleSignalSurface() && runCatching {
                    if (practical) uk.co.traynor.privategallery.home2.openCompanionIncomingReminder(context, token, ::visibleSignalSurface)
                    else liveSignalReview?.invoke(token) == true
                }.getOrDefault(false)
                if (launched) collapse() else CompanionIncomingSignal.discardReview(token)
            }
        }
    }
    fun reviewSanctuary() {
        val expected = lease
        signalScope.launch {
            val token = CompanionIncomingSignal.sanctuaryReviewToken(context, expected, ::visibleSignalSurface)
            if (token != null) {
                val launched = visibleSignalSurface() && runCatching {
                    uk.co.traynor.privategallery.home2.openCompanionIncomingSanctuary(context, token, ::visibleSignalSurface)
                }.getOrDefault(false)
                if (launched) collapse() else CompanionIncomingSignal.discardSanctuaryReview(token)
            }
        }
    }
    fun dismissSignal() {
        val expected = lease
        signalScope.launch {
            if (CompanionIncomingSignal.dismiss(context, expected, ::visibleSignalSurface)) {
                if (lease == expected) {
                    reminderAvailable = false
                    incomingPreview = null
                    signal = CompanionIncomingAnalysis.NONE
                }
            }
        }
    }
    // This layout has no full-screen pointer modifier. The launcher remains visible and
    // interactive except over the measured panel or actual bubble bounds.
    BoxWithConstraints(Modifier.fillMaxSize().then(if (expanded) Modifier.safeDrawingPadding() else Modifier)) {
        val panelHeight = minOf(panelMaxHeight, (maxHeight - 84.dp).coerceAtLeast(minOf(156.dp, maxHeight - 24.dp)).coerceAtLeast(0.dp))
        if (expanded) {
            DisposableEffect(Unit) { onDispose { onPanelPositioned(null) } }
            Surface(modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 12.dp)
                .widthIn(max = 620.dp).fillMaxWidth().height(panelHeight)
                .testTag("nova-companion-panel").onGloballyPositioned { onPanelPositioned(it) },
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                tonalElevation = 4.dp, shadowElevation = 12.dp) {
                Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        NovaCompanionCharacter(Modifier.size(40.dp), attention = incoming, practicalReady = showReminder)
                        Spacer(Modifier.size(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Nova Companion", style = MaterialTheme.typography.titleMedium)
                            Text("Private chat", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { moreTools = !moreTools }, modifier = Modifier.testTag("companion-menu")) {
                            Icon(Icons.Default.MoreVert, if (moreTools) "Close Companion menu" else "Companion menu")
                        }
                        IconButton(onClick = ::minimize, modifier = Modifier.testTag("companion-minimize")) {
                            Icon(Icons.Default.KeyboardArrowDown, "Minimize Companion")
                        }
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
                        menuOpen = moreTools,
                        closeMenu = { moreTools = false },
                        contextualOffers = {
                            if (signalShown) {
                                Surface(color = when (incoming) {
                                    CompanionIncomingAnalysis.HARMFUL -> MaterialTheme.colorScheme.errorContainer
                                    CompanionIncomingAnalysis.CAUTION -> MaterialTheme.colorScheme.tertiaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                }, shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth().testTag(if (signalWarning)
                                        "nova-companion-attention" else "nova-companion-incoming-status")) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(incoming.label, style = MaterialTheme.typography.titleSmall)
                                        // Never surface identities or protected bodies. The opt-in preview is exact and lower-concern only.
                                        Text(when (incoming) {
                                            CompanionIncomingAnalysis.LOWER -> safePreview ?: "New message · review privately"
                                            CompanionIncomingAnalysis.PENDING -> "Waiting for approved AI analysis. No assessment is available yet."
                                            CompanionIncomingAnalysis.CAUTION -> "A new message may be upsetting. Review privately when you feel ready."
                                            CompanionIncomingAnalysis.HARMFUL -> "A saved AI assessment suggests a potentially harmful message. Review privately when you feel ready."
                                            CompanionIncomingAnalysis.INSUFFICIENT -> "The saved prediction is inconclusive."
                                            CompanionIncomingAnalysis.EXCLUDED -> "No automatic AI result for this notification. You can choose local review."
                                            else -> "No verified AI result is available. You can choose local review."
                                        }, style = MaterialTheme.typography.bodyMedium)
                                        if (incoming.reviewable) Row(verticalAlignment = Alignment.CenterVertically) {
                                            Button(onClick = { reviewSignal() }, modifier = Modifier.weight(1f)) { Text("Review privately") }
                                            TextButton(onClick = ::dismissSignal) { Text("Dismiss") }
                                        }
                                        if (signalWarning) OutlinedButton(onClick = ::reviewSanctuary,
                                            modifier = Modifier.fillMaxWidth().testTag("companion-review-sanctuary")) {
                                            Text("Start Sanctuary…")
                                        }
                                    }
                                }
                            }
                            if (showReminder) Surface(Modifier.fillMaxWidth().testTag("companion-incoming-reminder"),
                                color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(16.dp)) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Possible reminder", style = MaterialTheme.typography.titleSmall)
                                    Text(safePreview ?: "A completed AI assessment suggests a practical request. Unlock to review the exact request, edit the reminder and confirm it.",
                                        style = MaterialTheme.typography.bodySmall)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Button(onClick = { reviewSignal(practical = true) }, modifier = Modifier.weight(1f)) { Text("Review reminder") }
                                        TextButton(onClick = ::dismissSignal) { Text("Dismiss") }
                                    }
                                }
                            }
                        },
                        toolsMenu = {
                            if (onMessageAssistant != null && !signalShown) {
                                OutlinedButton(enabled = attached && canNavigate(CompanionPolicy.Destination.MESSAGES),
                                    onClick = {
                                        if (attached && canNavigate(CompanionPolicy.Destination.MESSAGES) &&
                                            runCatching { onMessageAssistant() }.getOrDefault(false)) collapse()
                                        else unavailable = true
                                    }, modifier = Modifier.fillMaxWidth().testTag("companion-message-assistant")) { Text("Review with Nova") }
                            }
                            TextButton(enabled = canNavigate(CompanionPolicy.Destination.ASK_NOVA),
                                onClick = { navigate(CompanionPolicy.Destination.ASK_NOVA) }) { Text("Open full Ask Nova") }
                            val destinations = listOf(
                                "New reminder" to CompanionPolicy.Destination.NEW_REMINDER,
                                "Reminders & today" to CompanionPolicy.Destination.BRIEFING,
                                "Held messages" to CompanionPolicy.Destination.HELD,
                                "Review messages" to CompanionPolicy.Destination.MESSAGES,
                                "Guardian" to CompanionPolicy.Destination.GUARDIAN,
                                "Notes" to CompanionPolicy.Destination.NOTES,
                                "Tasks" to CompanionPolicy.Destination.TASKS,
                                "Calendar" to CompanionPolicy.Destination.CALENDAR,
                                "Notifications" to CompanionPolicy.Destination.NOTIFICATIONS,
                            )
                            destinations.forEach { (label, destination) ->
                                TextButton(onClick = { navigate(destination) }, enabled = canNavigate(destination)) { Text(label) }
                            }
                            if (unavailable) Text("Unavailable under the current settings.", style = MaterialTheme.typography.bodySmall)
                        },
                        floatingMenu = {
                            if (liveSignalReview != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Incoming attention", style = MaterialTheme.typography.labelMedium)
                                        Text("Off by default. Shows a private status card for an eligible notification. Safe message previews are separately enabled.",
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                    Switch(checked = optedIn, enabled = attached && liveSignalSurface(),
                                        onCheckedChange = { enabled ->
                                            if (attached && liveSignalSurface() &&
                                                runCatching { signalPrefs.edit().putBoolean(CompanionIncomingSignal.PREF,enabled).commit() }.getOrDefault(false)) {
                                                optedIn = enabled
                                                if (!enabled) {
                                                    CompanionIncomingSignal.revoke()
                                                    signal = CompanionIncomingAnalysis.NONE
                                                    reminderAvailable = false
                                                }
                                            }
                                        }, modifier = Modifier.testTag("companion-incoming-signal-opt-in"))
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Normal messages & safe previews", style = MaterialTheme.typography.labelMedium)
                                        Text("Show short lower-concern previews on the unlocked floating Companion. Warning and unverified text stays hidden.",
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                    Switch(checked = normalPreviews, enabled = optedIn && attached && liveSignalSurface(),
                                        onCheckedChange = { enabled ->
                                            if (attached && liveSignalSurface() &&
                                                signalPrefs.edit().putBoolean(CompanionIncomingSignal.PREVIEW_PREF, enabled).commit()) {
                                                normalPreviews = enabled
                                                incomingPreview = null
                                                CompanionIncomingSignal.revoke()
                                            }
                                        }, modifier = Modifier.testTag("companion-normal-preview-opt-in"))
                                }
                            }
                            if (onMoveSide != null) TextButton(onClick = onMoveSide) { Text("Move to other side") }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        if (!expanded && cardVisible && maxHeight >= 230.dp) {
            DisposableEffect(Unit) { onDispose { onPanelPositioned(null) } }
            Surface(Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = 90.dp)
                .widthIn(max = 400.dp).fillMaxWidth().heightIn(max = 200.dp)
                .testTag("nova-companion-incoming-popup").onGloballyPositioned { onPanelPositioned(it) },
                color = Color(0xFF10283E), shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, when (incoming) {
                    CompanionIncomingAnalysis.HARMFUL -> Color(0xFFFF6868)
                    CompanionIncomingAnalysis.CAUTION -> Color(0xFFFFC85C)
                    else -> Color(0xFF72D8EC)
                }), shadowElevation = 12.dp) {
                Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NovaCompanionCharacter(Modifier.size(34.dp), attention = incoming)
                        Spacer(Modifier.size(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Nova Companion", color = Color.White, style = MaterialTheme.typography.titleSmall)
                            Text("Private message", color = Color(0xFF72E0CC), style = MaterialTheme.typography.labelSmall)
                        }
                        IconButton(onClick = ::dismissSignal) {
                            Icon(Icons.Default.KeyboardArrowDown, "Dismiss this alert", tint = Color.White)
                        }
                    }
                    Text(when {
                        incoming == CompanionIncomingAnalysis.HARMFUL -> "Potentially harmful message. Review when ready."
                        incoming == CompanionIncomingAnalysis.CAUTION -> "A message may be upsetting. Review when ready."
                        showReminder -> safePreview ?: "A message may contain a reminder."
                        incoming == CompanionIncomingAnalysis.LOWER -> safePreview ?: "New message · review privately"
                        else -> incoming.label
                    }, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium)
                    if (incoming.reviewable) Button(onClick = { reviewSignal(practical = showReminder) },
                        modifier = Modifier.fillMaxWidth().testTag("nova-companion-popup-action")) {
                        Text(if (showReminder) "Set reminder" else if (incoming.warning) "Review safely" else "View")
                    }
                }
            }
        }
        // Expanded bubble is above the card, leaving composer/keyboard unobstructed.
        // Closing restores the exact saved normalized bubble position.
        val expandedBubble = Modifier.align(if (onStartSide) Alignment.BottomStart else Alignment.BottomEnd)
            .offset(y = -panelHeight - 20.dp).padding(horizontal = 12.dp)
        val collapsedBubble = if (modifier == Modifier)
            Modifier.align(if (onStartSide) Alignment.BottomStart else Alignment.BottomEnd).padding(12.dp)
        else Modifier.align(AbsoluteAlignment.TopLeft).then(modifier)
        val bubbleVisible = !expanded || maxHeight >= panelHeight + 84.dp
        LaunchedEffect(bubbleVisible) { if (!bubbleVisible) onBubblePositioned(null) }
        if (bubbleVisible) FloatingActionButton(onClick = {
            if (attached) {
                if (expanded) minimize()
                else {
                    if (!mayKeepMinimizedDialogue()) minimizedDialogue = emptyList()
                    expanded = true
                }
            }
        }, shape = RoundedCornerShape(24.dp), containerColor = MaterialTheme.colorScheme.surface,
            modifier = (if (expanded) expandedBubble else collapsedBubble).size(56.dp).testTag("nova-companion-bubble")
                .then(dockGesture)
                .onGloballyPositioned { onBubblePositioned(it) }
                .semantics {
                    contentDescription = if (expanded) "Close Nova Companion" else if (incoming == CompanionIncomingAnalysis.HARMFUL) "Open Nova Companion, potentially harmful message" else if (signalWarning) "Open Nova Companion, caution" else if (showReminder) "Open Nova Companion, possible reminder" else "Open Nova Companion"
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
            NovaCompanionCharacter(Modifier.size(48.dp), attention = incoming, practicalReady = showReminder, hasCard = cardVisible)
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
    menuOpen: Boolean,
    closeMenu: () -> Unit,
    contextualOffers: @Composable () -> Unit,
    toolsMenu: @Composable () -> Unit,
    floatingMenu: @Composable () -> Unit,
    modifier: Modifier = Modifier,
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
    var anotherPanel by remember(chat) { mutableStateOf(false) }
    LaunchedEffect(chat) {
        chat.restoreRemembered(takeMinimizedDialogue())
        anotherPanel = chat.current.value.anotherPanelOpen
        while (chat.active()) delay(250)
        input = ""
        voice.retire()
        chat.retire()
    }
    val historyScroll = rememberScrollState()
    val menuScroll = rememberScrollState()
    var menuSection by remember { mutableStateOf(CompanionMenuSection.ROOT) }
    LaunchedEffect(menuOpen) {
        menuSection = CompanionMenuSection.ROOT
        if (menuOpen) chat.refreshCloudConsent()
    }
    LaunchedEffect(menuSection) { menuScroll.scrollTo(0) }
    BackHandler(menuOpen) {
        if (menuSection == CompanionMenuSection.ROOT) closeMenu()
        else menuSection = CompanionMenuSection.ROOT
    }
    LaunchedEffect(state.exchanges.size, state.localResult, state.review, state.busy, state.reminder, menuOpen) {
        if (!menuOpen) historyScroll.scrollTo(historyScroll.maxValue)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Only the chat scrolls. Composer, header, voice and send never scroll away.
        Column(Modifier.weight(1f).fillMaxWidth()
            .verticalScroll(if (menuOpen) menuScroll else historyScroll)
            .testTag(if (menuOpen) "companion-menu-items" else "companion-chat-history")
            .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (anotherPanel) Text("Another Nova Companion panel is open. Minimise this panel and reopen it.", style = MaterialTheme.typography.bodySmall)
            if (state.memorySaving) Text("Checking encrypted chat memory…", style = MaterialTheme.typography.bodySmall)
            if (state.memoryError) Text("Chat memory unavailable. Nothing new was saved.", style = MaterialTheme.typography.bodySmall)
            if (menuOpen) {
                if (menuSection != CompanionMenuSection.ROOT) {
                    TextButton(onClick = { menuSection = CompanionMenuSection.ROOT },
                        modifier = Modifier.testTag("companion-menu-back")) { Text("‹  Companion options") }
                    Text(menuSection.label, style = MaterialTheme.typography.titleMedium)
                }
                when (menuSection) {
                    CompanionMenuSection.ROOT -> {
                        if (state.exchanges.isNotEmpty() || state.localResult != null)
                            TextButton(enabled = canEnter(), onClick = { chat.newChat(); closeMenu() }) {
                                Text("New chat")
                            }
                        listOf(CompanionMenuSection.PERMISSIONS, CompanionMenuSection.AI_MEMORY,
                            CompanionMenuSection.FLOATING, CompanionMenuSection.TOOLS).forEach { section ->
                            TextButton(enabled = chat.active(), onClick = { menuSection = section },
                                modifier = Modifier.fillMaxWidth().testTag("companion-menu-${section.name.lowercase()}")) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(section.glyph, modifier = Modifier.padding(end = 12.dp),
                                        color = MaterialTheme.colorScheme.primary)
                                    Text(section.label, modifier = Modifier.weight(1f))
                                    Text("›")
                                }
                            }
                        }
                    }
                    CompanionMenuSection.PERMISSIONS -> {
                        Text("Local data access · never sent to AI", style = MaterialTheme.typography.titleSmall)
                        CompanionLocalData.Access.entries.forEach { access ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(access.label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                Switch(checked = chat.localAccessEnabled(access), enabled = canEnter(),
                                    onCheckedChange = { chat.setLocalAccess(access, it) })
                            }
                        }
                    }
                    CompanionMenuSection.AI_MEMORY -> {
                        Text(chat.providerTitle(), style = MaterialTheme.typography.titleSmall)
                        Text(state.connectionStatus, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("companion-connection-status"))
                        TextButton(enabled = !state.checkingConnection && !state.busy && state.review == null && chat.active(),
                            onClick = { chat.checkConnection() }, modifier = Modifier.testTag("companion-check-connection")) {
                            Text("Check connection")
                        }
                        Text("Cloud chat consent", style = MaterialTheme.typography.titleSmall)
                        Text(state.cloudConsentStatus?.label ?: "Consent status unavailable", style = MaterialTheme.typography.bodySmall)
                        Text("Separate from automatic and historical message analysis. Every cloud send still requires exact payload confirmation.",
                            style = MaterialTheme.typography.labelSmall)
                        state.cloudConsentNotice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        if (!state.busy && state.review == null &&
                            state.cloudConsentStatus != CompanionCloudConsentPolicy.Status.UNAVAILABLE)
                            TextButton(enabled = chat.active(), onClick = { chat.changeCloudConsent(CompanionCloudConsentPolicy.Mode.ASK_EVERY_TIME) }) {
                                Text("Ask every time")
                            }
                        TextButton(enabled = chat.active(), onClick = { chat.changeCloudConsent(CompanionCloudConsentPolicy.Mode.REVOKED) }) {
                            Text("Revoke cloud consent")
                        }
                        if (canEnter()) {
                            if (state.memoryId == null) {
                                Text("Optional encrypted memory · future chats only. Shared with Home Ask Nova; separate from Primary. Backup requires separate opt-in.",
                                    style = MaterialTheme.typography.labelSmall)
                                TextButton(onClick = chat::enableMemory) { Text("Remember future chats") }
                                if (state.memoryError) TextButton(onClick = chat::disableMemory) { Text("Delete saved launcher chat") }
                            } else {
                                Text("Memory on · up to 32 exchanges; up to 8 earlier exchanges used as permitted AI context",
                                    style = MaterialTheme.typography.labelSmall)
                                TextButton(onClick = chat::disableMemory) { Text("Turn off & delete memory") }
                            }
                        }
                    }
                    CompanionMenuSection.FLOATING -> floatingMenu()
                    CompanionMenuSection.TOOLS -> {
                        if (state.reminder == null) TextButton(enabled = canEnter(),
                            onClick = { chat.newReminder(); closeMenu() },
                            modifier = Modifier.testTag("companion-create-reminder")) {
                            Text("Create reminder here")
                        }
                        toolsMenu()
                    }
                }
            } else {
                if (state.exchanges.isEmpty() && state.localResult == null && !anotherPanel) Row(verticalAlignment = Alignment.Top) {
                    NovaCompanionCharacter(Modifier.size(28.dp))
                    Spacer(Modifier.size(8.dp))
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(14.dp)) {
                        Text("How can I help?", modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                (state.exchanges + listOfNotNull(chat.visibleLocalResult())).forEach { exchange ->
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(.82f)) {
                            Text("You: ${exchange.question}", modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        NovaCompanionCharacter(Modifier.size(28.dp))
                        Spacer(Modifier.size(8.dp))
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(.88f)) {
                            Text("Nova: ${exchange.answer}", modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (state.localPrimaryIntent != null && chat.visibleLocalResult() != null)
                    TextButton(onClick = { if (chat.openLocalPrimary()) onTransferred() }) { Text("Review in authenticated Primary") }
                contextualOffers()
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
                    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Send this exact text to ${review.choice.provider.dataRecipients}? Paid limits apply.")
                            Text("Cloud chat: ${review.consentStatus.label}. Local records stay on this device.", style = MaterialTheme.typography.bodySmall)
                            Text(review.payload)
                            Row {
                                Button(onClick = { chat.approve(review) }) { Text("Confirm send") }
                                TextButton(onClick = chat::cancelReview) { Text("Cancel send") }
                            }
                            if (chat.canGrantCloud(review, CompanionCloudConsentPolicy.Mode.ALLOW_ONE_HOUR))
                                TextButton(onClick = { chat.approve(review, CompanionCloudConsentPolicy.Mode.ALLOW_ONE_HOUR) }) { Text("Allow for one hour & send") }
                            if (chat.canGrantCloud(review, CompanionCloudConsentPolicy.Mode.ALWAYS_ALLOW))
                                TextButton(onClick = { chat.approve(review, CompanionCloudConsentPolicy.Mode.ALWAYS_ALLOW) }) { Text("Always allow & send") }
                            Text("Confirm send allows this request once if no recurring grant exists. Recurring grants still require exact send confirmation; provider access and spending limits remain active.", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                if (state.busy) {
                    Text("Waiting for Nova…")
                    TextButton(onClick = chat::cancelRequest) { Text("Cancel request") }
                }
            }
        }
        voiceState.label?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("companion-voice-state")) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(enabled = canEnter(), onClick = {
                if (canEnter()) {
                    if (voiceState.listening) voice.cancel()
                    else if (voice.hasPermission()) voice.start()
                    else microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                }
            }, modifier = Modifier.testTag("companion-voice-input")) {
                Icon(if (voiceState.listening) Icons.Default.MicOff else Icons.Default.Mic,
                    if (voiceState.listening) "Cancel voice input" else "Voice input (on device)")
            }
            OutlinedTextField(input, onValueChange = { if (chat.active()) input = it.take(ASSISTANT_QUESTION_LIMIT) },
                placeholder = { Text("Ask Nova…") }, maxLines = 2, shape = RoundedCornerShape(24.dp),
                enabled = state.memoryReady && !state.memorySaving && !state.busy && state.review == null && !voiceState.listening,
                modifier = Modifier.weight(1f).testTag("companion-chat-input"))
            Spacer(Modifier.size(4.dp))
            IconButton(enabled = input.isNotBlank() && state.memoryReady && !state.memorySaving && !state.busy &&
                state.review == null && !voiceState.listening && chat.active(), onClick = {
                if (chat.active()) {
                    val text = input
                    input = ""
                    closeMenu()
                    chat.send(text)
                }
            }, modifier = Modifier.testTag("companion-chat-send"),
                colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant)) { Icon(Icons.Default.Send, "Send to Nova") }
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
        var editing by remember { mutableStateOf(exact == null) }
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("companion-schedule-form")) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Confirm reminder", style = MaterialTheme.typography.titleSmall)
                if (editing) {
                    OutlinedTextField(title, { if (canConfirm()) title = it.take(200) }, label = { Text("Title") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("companion-reminder-title"))
                    OutlinedTextField(date, { if (canConfirm()) date = it.take(10) }, label = { Text("Date (YYYY-MM-DD)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("companion-reminder-date"))
                    OutlinedTextField(time, { if (canConfirm()) time = it.take(5) }, label = { Text("Time (HH:MM)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("companion-reminder-time"))
                } else {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    Text("$date · $time", style = MaterialTheme.typography.bodySmall)
                }
                Text("Nothing saved yet. Unlock Primary to save and receive the confirmation with Undo inside Nova.",
                    style = MaterialTheme.typography.bodySmall)
                if (exact == null) Text("Choose an unambiguous future date and time.", style = MaterialTheme.typography.bodySmall)
                if (failure) Text("Could not open secure confirmation. Nothing was saved.", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(enabled = canConfirm() && (!editing || exact != null),
                        onClick = { editing = !editing }) { Text(if (editing) "Done" else "Edit") }
                    Button(enabled = exact != null && canConfirm(), onClick = {
                        val fresh = CompanionReminderDraft.confirmed(title, date, time)
                        if (fresh != null && canConfirm()) failure = !onConfirm(fresh)
                    }, modifier = Modifier.weight(1f).testTag("companion-confirm-reminder")) { Text("Add reminder") }
                    TextButton(onClick = cancel) { Text("Dismiss") }
                }
            }
        }
    }
}
