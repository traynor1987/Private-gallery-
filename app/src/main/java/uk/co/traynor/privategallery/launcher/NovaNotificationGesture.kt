package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

// Only the foreground launcher provides this action. Other hosts, including secure screens,
// keep the default null action even if they reuse a launcher panel.
internal val LocalNotificationSwipe = compositionLocalOf<(() -> Unit)?> { null }

/** Let embedded RemoteViews own gestures begun inside their actual host bounds. */
internal class WidgetTouchOrigin {
    var pointer: PointerId? = null
}

internal fun Modifier.recordWidgetTouch(origin: WidgetTouchOrigin): Modifier = pointerInput(origin) {
    awaitEachGesture {
        origin.pointer = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).id
    }
}

/** Downward touch from the top of a Home page or a non-scrolling panel title.
 * A horizontal pager swipe, scroll back to the top, long press or second finger cancels.
 */
@Composable
internal fun Modifier.novaNotificationSwipe(
    enabled: Boolean = true,
    atTop: () -> Boolean = { true },
    widgetTouch: WidgetTouchOrigin? = null,
): Modifier {
    val action = LocalNotificationSwipe.current ?: return this
    return launcherDownSwipe(enabled, atTop, widgetTouch, action)
}

/** Reusable gesture arbitration; Library uses it to reveal apps instead of opening notifications. */
@Composable
internal fun Modifier.launcherDownSwipe(
    enabled: Boolean = true,
    atTop: () -> Boolean = { true },
    widgetTouch: WidgetTouchOrigin? = null,
    action: () -> Unit,
): Modifier {
    if (!enabled) return this
    val open by rememberUpdatedState(action)
    val canStart by rememberUpdatedState(atTop)
    return pointerInput(widgetTouch) {
        val threshold = 64.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            widgetTouch?.pointer = null
            if (down.type != PointerType.Touch || !canStart()) return@awaitEachGesture
            var claimed = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.singleOrNull() ?: return@awaitEachGesture
                if (change.id != down.id || change.isConsumed || widgetTouch?.pointer == down.id) return@awaitEachGesture
                val delta = change.position - down.position
                if (!change.pressed) {
                    if (claimed) {
                        change.consume()
                        if (delta.y >= threshold && delta.y > abs(delta.x) * 1.5f && canStart()) open()
                    }
                    return@awaitEachGesture
                }
                if (!claimed) {
                    if (change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis)
                        return@awaitEachGesture
                    if (delta.getDistance() <= viewConfiguration.touchSlop) continue
                    if (delta.y <= abs(delta.x) * 1.5f || !canStart()) return@awaitEachGesture
                    claimed = true
                }
                change.consume()
            }
        }
    }
}
