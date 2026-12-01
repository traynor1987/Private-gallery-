package uk.co.traynor.privategallery.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlin.math.roundToInt

/** Both bars share one animation clock; retain their composition while sliding them out. */
@Composable
internal fun BrowserChromeBar(fraction: Float, top: Boolean, content: @Composable () -> Unit) {
    val visibleFraction = fraction.coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth()
        .then(if (visibleFraction <= 0f) Modifier.clearAndSetSemantics { } else Modifier)
        .clipToBounds().layout { measurable, constraints ->
        val child = measurable.measure(constraints.copy(minHeight = 0))
        val visibleHeight = (child.height * visibleFraction).roundToInt()
        layout(child.width, visibleHeight) {
            child.placeRelative(0, if (top) visibleHeight - child.height else 0)
        }
    }) { content() }
}
