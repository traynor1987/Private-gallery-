package uk.co.traynor.privategallery.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@Composable
internal fun GuardianShieldMark() {
    val accent = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(46.dp)) {
        val u = size.minDimension / 48f
        val shield = Path().apply {
            moveTo(24*u, 4*u)
            lineTo(40*u, 10*u)
            cubicTo(40*u, 31*u, 37*u, 36*u, 24*u, 44*u)
            cubicTo(11*u, 36*u, 8*u, 31*u, 8*u, 10*u)
            close()
        }
        drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = .32f), Color.Transparent)))
        drawPath(shield, accent, style = Stroke(2*u, join = StrokeJoin.Round))
        val mark = Path().apply {
            moveTo(18*u, 29*u); lineTo(18*u, 16*u); lineTo(30*u, 29*u); lineTo(30*u, 16*u)
        }
        drawPath(mark, accent, style = Stroke(2.7f*u, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GuardianTabs(selected: String, destinations: List<Pair<String, () -> Unit>>) {
    FlowRow(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(18.dp))
        .padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        destinations.forEach { (name, open) ->
            FilterChip(selected == name, onClick = open, label = { Text(name) },
                modifier = Modifier.testTag("guardian-tab-$name"), shape = RoundedCornerShape(14.dp))
        }
    }
}

// Keep the protected dashboard's familiar navy in dark mode. The lighter
// presentation needs deeper ink for status labels on chips and cards.
internal val guardianBackdrop: Color
    @Composable get() = if (MaterialTheme.colorScheme.surface.luminance() > .35f)
        MaterialTheme.colorScheme.background else GuardianNavy

internal val guardianPositive: Color
    @Composable get() = if (MaterialTheme.colorScheme.surface.luminance() > .35f)
        Color(0xFF06513E) else GuardianMint

internal val guardianCaution: Color
    @Composable get() = if (MaterialTheme.colorScheme.surface.luminance() > .35f)
        Color(0xFF743800) else GuardianAmber
