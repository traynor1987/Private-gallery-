package uk.co.traynor.privategallery.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uk.co.traynor.privategallery.core.companion.CompanionIncomingSignal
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

/** Original Nova orb. Expression is decorative, not a claim about AI or connection state. */
@Composable
private fun NovaCompanionCharacter(modifier: Modifier = Modifier) {
    Canvas(modifier.testTag("nova-companion-character")) {
        val r = size.minDimension / 2f
        val dark = Color(0xFF102642)
        val light = Color(0xFFD4F7FF)
        drawCircle(Brush.radialGradient(listOf(Color(0xFF4BAAD5), dark), center = center, radius = r),
            radius = r * .91f)
        drawCircle(Color(0xFF90D9EE), radius = r * .84f, style = Stroke(r * .045f))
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

/** No message content, credentials, conversation data or privilege lives in this floating UI. */
@Composable
internal fun NovaCompanion(
    canNavigate: (CompanionPolicy.Destination) -> Boolean,
    onDestination: (CompanionPolicy.Destination) -> Boolean,
    modifier: Modifier = Modifier,
    onStartSide: Boolean = false,
    onMoveSide: (() -> Unit)? = null,
    onBubblePositioned: (LayoutCoordinates?) -> Unit = {},
    onPanelPositioned: (LayoutCoordinates?) -> Unit = {},
    panelMaxHeight: Dp = 440.dp,
    signalSurfaceAllowed: () -> Boolean = { false },
    onSignalReview: (() -> Boolean)? = null,
) {
    if (uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION) return
    var expanded by remember { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    fun collapse() { expanded = false; unavailable = false }
    BackHandler(expanded) { collapse() }
    val latestMoveSide by rememberUpdatedState(onMoveSide)
    val latestStartSide by rememberUpdatedState(onStartSide)
    val latestRtl by rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Rtl)
    val dockGesture = if (onMoveSide != null) Modifier.pointerInput(Unit) {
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
                    collapse()
                    move()
                }
                horizontalDrag = 0f
            },
        )
    } else Modifier
    // Accessibility services may hold an old action when Home is removed.
    var attached by remember { mutableStateOf(true) }
    DisposableEffect(Unit) {
        attached = true
        onDispose {
            attached = false
            onBubblePositioned(null)
        }
    }
    val context = LocalContext.current
    val window = LocalWindowInfo.current
    val liveSignalSurface by rememberUpdatedState(signalSurfaceAllowed)
    val liveSignalReview by rememberUpdatedState(onSignalReview)
    val signalScope = rememberCoroutineScope()
    val signalPrefs = remember(context) { context.getSharedPreferences("nova-companion", android.content.Context.MODE_PRIVATE) }
    var optedIn by remember(context) { mutableStateOf(CompanionIncomingSignal.optedIn(context)) }
    var lease by remember { mutableStateOf<CompanionIncomingSignalPolicy.Lease?>(null) }
    var signal by remember { mutableStateOf(false) }
    fun visibleSignalSurface() = attached && optedIn && window.isWindowFocused && liveSignalReview != null && liveSignalSurface()
    DisposableEffect(Unit) { onDispose { CompanionIncomingSignal.close(lease); signal = false } }
    LaunchedEffect(context, optedIn, window.isWindowFocused) {
        try {
            while (attached) {
                if (!visibleSignalSurface() || !CompanionIncomingSignal.allowed(context)) {
                    CompanionIncomingSignal.close(lease); lease = null; signal = false
                } else {
                    if (!CompanionIncomingSignal.current(lease)) lease = CompanionIncomingSignal.arm(context, ::visibleSignalSurface)
                    signal = CompanionIncomingSignal.check(context, lease, ::visibleSignalSurface)
                }
                delay(500)
            }
        } finally { CompanionIncomingSignal.close(lease); lease = null; signal = false }
    }
    val signalShown = signal && CompanionIncomingSignal.current(lease) && visibleSignalSurface() && CompanionIncomingSignal.allowed(context)
    fun reviewSignal() {
        val expected = lease
        signalScope.launch {
            if (CompanionIncomingSignal.check(context, expected, ::visibleSignalSurface, consume = true) &&
                visibleSignalSurface()) {
                signal = false
                if (liveSignalReview?.invoke() == true) collapse()
            } else signal = false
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
                        NovaCompanionCharacter(Modifier.size(44.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Nova Companion", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = ::collapse) { Text("Close") }
                    }
                    val destinations = listOf(
                        "Ask Nova" to CompanionPolicy.Destination.ASK_NOVA,
                        "New reminder" to CompanionPolicy.Destination.NEW_REMINDER,
                        "Reminders & today" to CompanionPolicy.Destination.BRIEFING,
                        "Guardian" to CompanionPolicy.Destination.GUARDIAN,
                        "Held messages" to CompanionPolicy.Destination.HELD,
                        "Review messages" to CompanionPolicy.Destination.MESSAGES,
                        "Notes" to CompanionPolicy.Destination.NOTES,
                        "Tasks" to CompanionPolicy.Destination.TASKS,
                        "Calendar" to CompanionPolicy.Destination.CALENDAR,
                        "Notifications" to CompanionPolicy.Destination.NOTIFICATIONS,
                    )
                    destinations.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { (label, destination) ->
                                OutlinedButton(modifier = Modifier.weight(1f),
                                    enabled = canNavigate(destination),
                                    onClick = {
                                        if (canNavigate(destination) && onDestination(destination)) collapse()
                                        else unavailable = true
                                    }) { Text(label, style = MaterialTheme.typography.labelMedium) }
                            }
                        }
                    }
                    if (liveSignalReview != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Incoming notification marker", style = MaterialTheme.typography.labelMedium)
                                Text("Off by default. Reveals only that a new eligible captured notification arrived while Nova is visible; never its content, source or count.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(checked = optedIn, enabled = attached && liveSignalSurface(),
                                onCheckedChange = { enabled ->
                                    if (attached && liveSignalSurface() &&
                                        runCatching { signalPrefs.edit().putBoolean(CompanionIncomingSignal.PREF,enabled).commit() }.getOrDefault(false)) {
                                        optedIn = enabled
                                        if (!enabled) { CompanionIncomingSignal.revoke(); signal = false }
                                    }
                                }, modifier = Modifier.testTag("companion-incoming-signal-opt-in"))
                        }
                        if (signalShown) OutlinedButton(onClick = ::reviewSignal) { Text("Review captured notification") }
                    }
                    if (unavailable) Text("Unavailable under the current settings.", style = MaterialTheme.typography.bodySmall)
                    Text("Open the existing Nova tool to review, create or approve actions.",
                        style = MaterialTheme.typography.bodySmall)
                    if (onMoveSide != null) TextButton(onClick = onMoveSide) { Text("Move to other side") }
                }
            }
        }
        FloatingActionButton(onClick = { if (expanded) collapse() else if (signalShown) reviewSignal() else expanded = true },
            modifier = Modifier.size(56.dp).testTag("nova-companion-bubble")
                .then(dockGesture)
                .onGloballyPositioned { onBubblePositioned(it) }
                .semantics {
                    contentDescription = if (expanded) "Close Nova Companion" else if (signalShown) "Review captured notification" else "Open Nova Companion"
                    if (onMoveSide != null) customActions = listOf(
                        CustomAccessibilityAction("Move Companion to other side") {
                            val move = latestMoveSide
                            if (!attached || move == null) false
                            else {
                                collapse()
                                move()
                                true
                            }
                        }
                    )
                }) {
            if (signalShown && !expanded) Text("Review", style = MaterialTheme.typography.labelSmall)
            else NovaCompanionCharacter(Modifier.size(48.dp))
        }
    }
}

@Composable
internal fun NovaCompanionSetting(enabled: Boolean, available: Boolean, onChange: (Boolean) -> Unit) {
    if (uk.co.traynor.privategallery.BuildConfig.NOVAOS_TEST_EDITION) return
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Nova Companion", style = MaterialTheme.typography.titleMedium)
            Text("Floating shortcut on Nova Home. Tap to open or swipe inward to move sides. Outside-app sessions are separately enabled.",
                style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.size(12.dp))
        Switch(checked = enabled, onCheckedChange = onChange, enabled = available,
            modifier = Modifier.testTag("nova-companion-setting").semantics { contentDescription = "Enable Nova Companion on Home" })
    }
}
