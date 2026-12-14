package uk.co.traynor.privategallery.launcher

import uk.co.traynor.privategallery.ui.LocalNovaPremium
import uk.co.traynor.privategallery.ui.novaPremiumBackdrop
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.ui.NovaAppearanceStyle
import uk.co.traynor.privategallery.ui.currentNovaAppearance

/** A single scalable mark for Home, the secure entry screen and the conversation header. */
@Composable
internal fun WhatsUpMark(modifier: Modifier) {
    Canvas(modifier.testTag("whats-up-mark")) {
        val d = size.minDimension
        val outline = Path().apply {
            moveTo(.13f*d, .9f*d)
            lineTo(.19f*d, .74f*d)
            cubicTo(-.04f*d, .42f*d, .19f*d, .08f*d, .5f*d, .08f*d)
            cubicTo(1.05f*d, .08f*d, 1.05f*d, .89f*d, .5f*d, .89f*d)
            lineTo(.32f*d, .85f*d)
            close()
        }
        drawPath(outline, Brush.linearGradient(listOf(Color(0xFF13539F), Color(0xFF041839))))
        drawPath(outline, Color(0x49378FFF), style = Stroke(d*.11f, join = StrokeJoin.Round))
        drawPath(outline, Brush.linearGradient(listOf(Color(0xFF71F9FF), Color(0xFF1784FF))),
            style = Stroke(d*.047f, join = StrokeJoin.Round))
        val letter = Path().apply {
            moveTo(.295f*d, .35f*d)
            lineTo(.39f*d, .63f*d)
            lineTo(.50f*d, .39f*d)
            lineTo(.61f*d, .63f*d)
            lineTo(.705f*d, .35f*d)
        }
        drawPath(letter, Color.White, style = Stroke(d*.066f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun whatsUpBackground(): Brush {
    val c = MaterialTheme.colorScheme
    return if (LocalNovaPremium.current) novaPremiumBackdrop()
    else Brush.verticalGradient(listOf(c.surface, c.surface, c.surface, c.surface))
}

@Composable
internal fun WhatsUpLocked(
    allowed: Boolean, fingerprint: Boolean, pending: Boolean, failure: String?,
    onFingerprint: () -> Unit, onPin: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(whatsUpBackground()).verticalScroll(rememberScrollState())
        .padding(24.dp).testTag("whats-up-auth"), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
        WhatsUpMark(Modifier.size(94.dp))
        Text("What’s Up", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold)
        Text(if (allowed) "Unlock to open your conversations."
            else "What’s Up is unavailable during Sanctuary protection.",
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (allowed) {
            if (fingerprint) Button(onClick = onFingerprint, enabled = !pending) {
                Icon(Icons.Outlined.Fingerprint, null)
                Spacer(Modifier.width(8.dp))
                Text("Use fingerprint")
            }
            OutlinedButton(onClick = onPin, enabled = !pending) {
                Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Use device PIN")
            }
            if (failure != null) Text("Unlock failed. Please try again.", color = MaterialTheme.colorScheme.error)
        }
    }
}
