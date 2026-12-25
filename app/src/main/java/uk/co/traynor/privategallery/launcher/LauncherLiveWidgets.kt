package uk.co.traynor.privategallery.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

// Only actual Home hosts participate. Widget Studio and Sanctuary never supply a callback.
internal val LocalEditHomeWidget = compositionLocalOf<(() -> Unit)?> { null }

@Composable
internal fun BoxScope.LauncherLiveWidgets(
    widgets: List<LauncherWidget>,
    geometry: LauncherHomePage,
    editable: NovaLauncherState?,
    actions: LauncherUiActions?,
    widgetTouch: WidgetTouchOrigin?,
    cellWidth: Dp,
    cellHeight: Dp,
    bounds: (LauncherCellRect) -> Modifier,
    renderWidget: @Composable (LauncherWidget) -> Unit,
) {
    val sizes = actions?.widgetSizes
    var selected by remember(editable != null, cellWidth, cellHeight) { mutableStateOf<Int?>(null) }
    val widget = widgets.singleOrNull { it.id == selected }
    val rect = widget?.let { geometry.widgets[it.id] }
    val spans = remember(widget, geometry, cellWidth, cellHeight) {
        widget?.let { sizes?.invoke(it) }.orEmpty()
    }
    var preview by remember(editable, widget, cellWidth, cellHeight) { mutableStateOf<LauncherCellRect?>(null) }
    var invalid by remember(editable, widget, cellWidth, cellHeight) { mutableStateOf(false) }

    for (item in widgets) {
        val actual = geometry.widgets[item.id] ?: continue
        key(item.id) {
            val edit: (() -> Unit)? = if (editable == null || sizes == null) null else ({
                if (sizes(item).isNotEmpty()) selected = item.id
            })
            CompositionLocalProvider(LocalEditHomeWidget provides edit) {
                Box(bounds(if (item == widget) preview ?: actual else actual).clipToBounds()
                    .testTag("launcher-home-widget-${item.id}")) { renderWidget(item) }
            }
        }
    }
    if (widget == null || rect == null || editable == null || actions == null || sizes == null || spans.isEmpty()) return
    BackHandler { selected = null }
    val horizontal = spans.any { it.columns != rect.span.columns }
    val vertical = spans.any { it.rows != rect.span.rows }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val save by rememberUpdatedState(actions.save)
    val supported by rememberUpdatedState(sizes)

    // The gesture surface stays fixed to the grid while the actual provider and handles snap.
    // Using the moving handle's local coordinates would subtract its own previous displacement.
    Box(Modifier.matchParentSize().pointerInput(editable, widget, cellWidth, cellHeight, rtl, spans) {
        val w = cellWidth.toPx()
        val h = cellHeight.toPx()
        val occupied = geometry.occupied(exceptWidget = widget.id)
        fun logical(p: Offset) = if (rtl) Offset(size.width - p.x, p.y) else p
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            widgetTouch?.pointer = down.id
            down.consume()
            val origin = logical(down.position)
            val x = origin.x - rect.column * w
            val y = origin.y - rect.row * h
            val width = rect.span.columns * w
            val height = rect.span.rows * h
            val edge = 24.dp.toPx()
            val drag = when {
                x !in 0f..width || y !in 0f..height -> null
                horizontal && kotlin.math.abs(y - height / 2) < edge && x < edge -> WidgetDrag.START
                horizontal && kotlin.math.abs(y - height / 2) < edge && width - x < edge -> WidgetDrag.END
                vertical && kotlin.math.abs(x - width / 2) < edge && y < edge -> WidgetDrag.TOP
                vertical && kotlin.math.abs(x - width / 2) < edge && height - y < edge -> WidgetDrag.BOTTOM
                else -> WidgetDrag.MOVE
            }
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed) break
                    change.consume()
                    if (drag == null) {
                        if (!change.pressed) { selected = null; break }
                        continue
                    }
                    val delta = logical(change.position) - origin
                    val next = drag.change(rect, (delta.x / w).roundToInt(), (delta.y / h).roundToInt())
                    val target = next?.takeIf { it.span in spans && geometry.grid.canPlace(it, occupied) }
                    invalid = target == null
                    preview = target
                    if (!change.pressed) {
                        if (target != null && target != rect && target.span in supported(widget)) {
                            editable.placeWidget(widget, widget.page, target.span, target.cell)?.let(save)
                        }
                        break
                    }
                }
            } finally {
                preview = null
                invalid = false
            }
        }
    })
    val shown = preview ?: rect
    val tint = if (invalid) Color(0xFFFF9191) else Color(0xFF86E4FF)
    val shape = RoundedCornerShape(16.dp)
    Box(bounds(shown).border(2.dp, tint, shape).background(tint.copy(alpha = .08f), shape)) {
        @Composable fun handle(drag: WidgetDrag, position: Alignment, side: Boolean) {
            Box(Modifier.align(position).size(if (side) 10.dp else 30.dp, if (side) 30.dp else 10.dp)
                .background(tint, shape).semantics { contentDescription = drag.label })
        }
        if (horizontal) {
            handle(WidgetDrag.START, Alignment.CenterStart, true)
            handle(WidgetDrag.END, Alignment.CenterEnd, true)
        }
        if (vertical) {
            handle(WidgetDrag.TOP, Alignment.TopCenter, false)
            handle(WidgetDrag.BOTTOM, Alignment.BottomCenter, false)
        }
        Text(if (invalid) "No fit" else "${shown.span.columns} × ${shown.span.rows}",
            Modifier.align(Alignment.Center).background(Color(0xED092033), shape)
                .padding(horizontal = 6.dp, vertical = 3.dp).semantics { contentDescription = WidgetDrag.MOVE.label },
            color = tint, style = MaterialTheme.typography.labelMedium)
    }
}
