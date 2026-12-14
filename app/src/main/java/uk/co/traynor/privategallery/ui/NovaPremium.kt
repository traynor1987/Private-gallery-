package uk.co.traynor.privategallery.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

internal val LocalNovaPremium = staticCompositionLocalOf { false }

@Composable
internal fun novaPremiumBackdrop(): Brush {
    val c = MaterialTheme.colorScheme
    return Brush.verticalGradient(listOf(c.surfaceContainerHigh, c.background, c.background, c.surfaceContainerLow))
}

@Composable
internal fun Modifier.novaScene(): Modifier =
    if (LocalNovaPremium.current) background(novaPremiumBackdrop()) else this

@Composable
internal fun NovaFeatureSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier, color = colors.surface, contentColor = colors.onSurface) {
        Box(Modifier.novaScene()) { content() }
    }
}

@Composable
internal fun NovaFeaturePanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    ElevatedCard(modifier, shape = shape, colors = CardDefaults.elevatedCardColors(
        containerColor = colors.surfaceContainer, contentColor = colors.onSurface,
    )) {
        Column(Modifier.fillMaxWidth().novaPanel(shape = shape).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

/** Apply to a card's content so the underlying component keeps its original semantics and ripple. */
@Composable
internal fun Modifier.novaPanel(
    accent: Color = MaterialTheme.colorScheme.primary,
    emphasis: Boolean = false,
    base: Color = MaterialTheme.colorScheme.surfaceContainer,
    shape: Shape = RectangleShape,
): Modifier {
    if (!LocalNovaPremium.current) return this
    val dark = base.luminance() < .35f
    val upper = lerp(base, accent, if (dark) .19f else .09f)
    val lower = lerp(base, accent, if (dark) .045f else .025f)
    val edge = accent.copy(alpha = if (emphasis) .83f else .35f)
    return background(Brush.linearGradient(listOf(upper, base, lower)))
        .border(1.dp, Brush.linearGradient(listOf(edge, edge.copy(alpha = .10f), edge.copy(alpha = .58f))), shape)
}

internal class NovaSegment(
    val label: String,
    val icon: ImageVector,
    val open: () -> Unit,
    val testTag: String? = null,
)

@Composable
internal fun NovaSegments(
    selected: String,
    segments: List<NovaSegment>,
    modifier: Modifier = Modifier,
    stacked: Boolean = false,
) {
    val c = MaterialTheme.colorScheme
    val group = RoundedCornerShape(24.dp)
    val shape = RoundedCornerShape(if (stacked) 16.dp else 22.dp)
    Row(modifier.fillMaxWidth().selectableGroup()
        .background(c.surfaceContainerLow, group).border(1.dp, c.outlineVariant, group).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (segment in segments) {
            val active = selected == segment.label
            val foreground = if (active) c.onPrimaryContainer else c.onSurfaceVariant
            val cell = Modifier.weight(1f).clip(shape)
                .then(segment.testTag?.let { Modifier.testTag(it) } ?: Modifier)
                .selectable(active, role = Role.Tab, onClick = segment.open)
                .then(if (active) Modifier.novaPanel(emphasis = true, base = c.primaryContainer, shape = shape) else Modifier)
                .heightIn(min = 48.dp).padding(horizontal = 3.dp, vertical = 6.dp)
            if (stacked) {
                Column(cell, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(segment.icon, null, Modifier.size(18.dp), tint = if (active) c.primary else foreground)
                    Text(segment.label, color = foreground, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                }
            } else {
                BoxWithConstraints(cell, contentAlignment = Alignment.Center) {
                    val iconVisible = maxWidth >= 100.dp
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (iconVisible) Icon(segment.icon, null, Modifier.size(17.dp), tint = if (active) c.primary else foreground)
                        Text(segment.label, color = foreground, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
internal fun NovaPanelAction(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    if (!LocalNovaPremium.current) {
        TextButton(onClick = onClick, enabled = enabled) { Text(label) }
        return
    }
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(15.dp)
    Surface(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth(), shape = shape,
        color = c.primaryContainer, contentColor = if (enabled) c.onPrimaryContainer else c.onSurfaceVariant,
        border = BorderStroke(1.dp, c.primary.copy(alpha = if (enabled) .47f else .20f))) {
        Row(Modifier.novaPanel(base = c.primaryContainer, shape = shape).heightIn(min = 44.dp)
            .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Icon(icon, null, Modifier.size(19.dp), tint = if (enabled) c.primary else c.onSurfaceVariant)
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
internal fun NovaIlluminatedIcon(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.size(36.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = .25f), Color.Transparent)))
            drawCircle(colors.primaryContainer.copy(alpha = .28f), radius = size.minDimension * .42f)
        }
        Icon(icon, null, Modifier.size(22.dp), tint = tint)
    }
}
