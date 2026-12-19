package uk.co.traynor.privategallery.launcher

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.Magnifier
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import uk.co.traynor.privategallery.core.security.ScreenPrivacyPreference
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed
import java.util.Locale

internal val novaLensZoomRange = 1.5f..4f
internal val novaLensOutlineColor = Color.rgb(93, 234, 255)

internal fun novaLensPopupCenterY(sourceY: Float, viewHeight: Int, diameter: Int, gap: Float): Float {
    val above = sourceY >= diameter + gap || sourceY >= viewHeight / 2f
    val offset = diameter / 2f + gap
    return if (above) sourceY - offset else sourceY + offset
}

@Composable
internal fun novaLensAllowed(): Boolean {
    val context = LocalContext.current
    val policy = remember(context) { ScreenPrivacyPreference(context) }
    var allowed by remember(policy) { mutableStateOf(policy.isAllowed) }
    DisposableEffect(policy) {
        val observation = policy.observe { allowed = policy.isAllowed }
        onDispose { observation.close() }
    }
    return allowed
}

@Composable
internal fun NovaLensZoomSetting(zoom: Float, onZoom: (Float) -> Unit) {
    Text("Magnification ${String.format(Locale.getDefault(), "%.1f", zoom)}×")
    Slider(value = zoom, onValueChange = onZoom, valueRange = novaLensZoomRange, steps = 4,
        modifier = Modifier.testTag("nova-lens-zoom"))
}

private fun novaLensLiveAllowed(activity: Activity, view: View, life: Lifecycle, policy: ScreenPrivacyPreference): Boolean =
    runCatching {
        view.isAttachedToWindow && view.hasWindowFocus() &&
            life.currentState.isAtLeast(Lifecycle.State.RESUMED) && policy.isAllowed &&
            activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0 &&
            intelligencePrivateAllowed(activity)
    }.getOrDefault(false)

/** Deliberate stationary hold on this control alone. No global gesture interception. */
@Composable
internal fun NovaLensHoldControl(
    exiting: Boolean,
    allowed: () -> Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activity = LocalActivity.current ?: return
    val view = LocalView.current
    val life = LocalLifecycleOwner.current.lifecycle
    val policy = remember(activity) { ScreenPrivacyPreference(activity) }
    val currentAllowed by rememberUpdatedState(allowed)
    val toggle by rememberUpdatedState(onToggle)
    val text = if (exiting) "Lens off · 5s" else "Lens · 5s"
    Surface(modifier.heightIn(min = 44.dp).widthIn(min = 76.dp, max = 116.dp)
        .testTag(if (exiting) "nova-lens-exit-hold" else "nova-lens-home-hold")
        .semantics { contentDescription = if (exiting) "Hold Lens off for five seconds, or Android Back"
            else "Hold Lens for five seconds to pause Home controls and magnify" }
        .pointerInput(activity, view, life, exiting) {
            fun permitted() = currentAllowed() && novaLensLiveAllowed(activity, view, life, policy)
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Initial)
                if (down.type != PointerType.Touch || !permitted()) return@awaitEachGesture
                down.consume()
                val held = withTimeoutOrNull(5_000L) {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull()
                            ?: return@withTimeoutOrNull false
                        if (change.id != down.id || change.isConsumed || !change.pressed ||
                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop || !permitted()) {
                            return@withTimeoutOrNull false
                        }
                        change.consume()
                        if (change.uptimeMillis - down.uptimeMillis >= 5_000L) return@withTimeoutOrNull true
                    }
                    @Suppress("UNREACHABLE_CODE")
                    false
                } ?: true
                if (held && permitted()) toggle()
            }
        }, shape = MaterialTheme.shapes.medium, tonalElevation = 6.dp) {
        Box(Modifier.heightIn(min = 44.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Explicit one-shot or repeat touch target above Home. The platform window handles drawing the lens.
 * NovaOS never reads a bitmap or changes the window's screen capture policy.
 */
@Composable
internal fun BoxScope.NovaLensOverlay(zoom: Float, onDismiss: () -> Unit, repeatMode: Boolean = false,
    stillEligible: () -> Boolean = { true }) {
    val activity = LocalActivity.current ?: return
    val view = LocalView.current
    val life = LocalLifecycleOwner.current.lifecycle
    val policy = remember(activity) { ScreenPrivacyPreference(activity) }
    val dismiss by rememberUpdatedState(onDismiss)
    val eligible by rememberUpdatedState(stillEligible)
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var magnifying by remember { mutableStateOf(false) }
    var activeLens by remember { mutableStateOf<Magnifier?>(null) }

    fun closeNativeLens() {
        activeLens?.dismiss()
        activeLens = null
        magnifying = false
    }
    fun closeLens() {
        closeNativeLens()
        dismiss()
    }

    BackHandler(onBack = ::closeLens)
    DisposableEffect(life, view, policy, repeatMode) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) closeLens()
        }
        life.addObserver(observer)
        val focus = ViewTreeObserver.OnWindowFocusChangeListener { focused -> if (!focused) closeLens() }
        val tree = view.viewTreeObserver
        tree.addOnWindowFocusChangeListener(focus)
        // A secure flag transition can precede a route/lifecycle state update. Never
        // retain an explicitly armed repeat surface across that redraw.
        val secureDraw = ViewTreeObserver.OnPreDrawListener {
            if (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) closeLens()
            true
        }
        if (repeatMode) tree.addOnPreDrawListener(secureDraw)
        val privacy = policy.observe { if (!policy.isAllowed) closeLens() }
        val resize = View.OnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (left != oldLeft || top != oldTop || right != oldRight || bottom != oldBottom) closeLens()
        }
        view.addOnLayoutChangeListener(resize)
        onDispose {
            activeLens?.dismiss()
            activeLens = null
            privacy.close()
            life.removeObserver(observer)
            view.removeOnLayoutChangeListener(resize)
            if (tree.isAlive) {
                tree.removeOnWindowFocusChangeListener(focus)
                if (repeatMode) tree.removeOnPreDrawListener(secureDraw)
            }
        }
    }

    Box(Modifier.matchParentSize().testTag(if (magnifying) "nova-lens-active" else "nova-lens-touch")
        .onGloballyPositioned { coordinates = it }
        .pointerInput(view, zoom, repeatMode) {
            fun permitted() = eligible() && novaLensLiveAllowed(activity, view, life, policy)

            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                down.consume()
                if (down.type != PointerType.Touch || !permitted()) {
                    dismiss()
                    return@awaitEachGesture
                }
                val holdMillis = viewConfiguration.longPressTimeoutMillis
                var source = down.position
                // The overlay owns DOWN and all subsequent events. Keep the hold here so
                // another gesture detector cannot treat our consumed touch as a cancellation.
                val interrupted = withTimeoutOrNull(holdMillis) {
                    var duration = 0L
                    while (duration < holdMillis) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull()
                        if (change == null || change.id != down.id || change.isConsumed) return@withTimeoutOrNull true
                        change.consume()
                        if (!change.pressed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            return@withTimeoutOrNull true
                        }
                        source = change.position
                        duration = change.uptimeMillis - down.uptimeMillis
                    }
                    false
                } ?: false
                if (!permitted() || minOf(view.width, view.height) <= 0) {
                    closeLens()
                    return@awaitEachGesture
                }
                if (interrupted) {
                    if (!repeatMode) closeLens()
                    return@awaitEachGesture
                }

                val diameter = minOf(144.dp.roundToPx(), view.width, view.height)
                val gap = 32.dp.toPx()
                val origin = IntArray(2)
                fun show(magnifier: Magnifier, touch: Offset): Boolean {
                    val layout = coordinates?.takeIf { it.isAttached } ?: return false
                    if (!permitted() || minOf(view.width, view.height) <= 0) return false
                    val windowPoint = layout.localToWindow(touch)
                    if (!windowPoint.x.isFinite() || !windowPoint.y.isFinite()) return false
                    view.getLocationInWindow(origin)
                    val x = (windowPoint.x - origin[0]).coerceIn(0f, (view.width - 1).toFloat())
                    val y = (windowPoint.y - origin[1]).coerceIn(0f, (view.height - 1).toFloat())
                    val popupY = novaLensPopupCenterY(y, view.height, diameter, gap).coerceAtLeast(0f)
                    magnifier.show(x, y, x, popupY)
                    return true
                }
                var ordinaryRelease = false
                try {
                    val outline = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.TRANSPARENT)
                        setStroke(3.dp.roundToPx().coerceAtLeast(1), novaLensOutlineColor)
                    }
                    val magnifier = Magnifier.Builder(view)
                        .setSize(diameter, diameter)
                        .setCornerRadius(diameter / 2f)
                        .setInitialZoom(zoom)
                        .setClippingEnabled(true)
                        .setOverlay(outline)
                        .build()
                    activeLens = magnifier
                    if (!show(magnifier, source)) return@awaitEachGesture
                    magnifying = true
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed) break
                        change.consume()
                        if (!change.pressed) {
                            ordinaryRelease = permitted()
                            break
                        }
                        if (!show(magnifier, change.position)) break
                    }
                } catch (_: IllegalStateException) {
                    // Window or surface disappeared while moving between Android displays.
                } finally {
                    if (repeatMode && ordinaryRelease) closeNativeLens() else closeLens()
                }
            }
        }) {
        Surface(Modifier.align(Alignment.TopCenter).padding(12.dp), shape = MaterialTheme.shapes.medium,
            tonalElevation = 6.dp) {
            Text(if (magnifying) "Release to dismiss" else if (repeatMode)
                "Home controls paused · Hold and drag to magnify" else "Hold and drag to magnify",
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
    // Sibling above the magnification touch region: the region's Initial-pass consumer
    // cannot steal the dedicated exit hold. Android Back remains immediate exit.
    if (repeatMode) NovaLensHoldControl(exiting = true, allowed = { eligible() }, onToggle = ::closeLens,
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
}
