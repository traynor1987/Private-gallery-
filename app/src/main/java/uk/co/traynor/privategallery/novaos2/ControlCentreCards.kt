package uk.co.traynor.privategallery.novaos2

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.launcher.LauncherApp
import uk.co.traynor.privategallery.launcher.LauncherAppIcon
import uk.co.traynor.privategallery.ui.novaPanel

private val cardShape = RoundedCornerShape(18.dp)

@Composable
internal fun ControlActionCard(
    title: String,
    icon: ImageVector,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    Surface(onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth(),
        shape = cardShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.novaPanel(shape = cardShape).heightIn(min = 52.dp).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ControlIcon(icon)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.labelLarge)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun ControlInformationCard(
    title: String, icon: ImageVector, detail: String, body: String? = null,
) {
    Row(Modifier.fillMaxWidth().novaPanel(shape = cardShape).padding(10.dp),
        verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ControlIcon(icon)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(detail, style = MaterialTheme.typography.bodyMedium)
            body?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
internal fun ControlIcon(icon: ImageVector, active: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(12.dp), color = if (active) colors.primaryContainer else colors.surfaceVariant) {
        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(18.dp), tint = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ControlQuickLaunchTile(app: LauncherApp, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, modifier = modifier, shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.novaPanel(shape = cardShape).heightIn(min = 94.dp).padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            LauncherAppIcon(app, Modifier.size(36.dp))
            Text(app.label, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            app.profileLabel?.let { Text(it, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
internal fun ControlPermissionCards(grants: ControlPrivacyPermissions?, enabled: Boolean, onManage: () -> Unit) {
    val records = listOf(
        Triple("Camera", Icons.Default.CameraAlt, grants?.camera?.let { if (it) "Allowed" else "Denied" }),
        Triple("Microphone", Icons.Default.Mic, grants?.microphone?.let { if (it) "Allowed" else "Denied" }),
        Triple("Location", Icons.Default.LocationOn, grants?.location),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        records.forEach { (name, icon, status) ->
            Surface(onClick = onManage, enabled = enabled, shape = cardShape, modifier = Modifier.weight(1f)) {
                Column(Modifier.novaPanel(shape = cardShape).heightIn(min = 92.dp).padding(7.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ControlIcon(icon, status != null && status != "Denied")
                    Text(name, style = MaterialTheme.typography.labelMedium)
                    Text(status ?: "Unavailable", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun ControlMediaArtwork(playback: ControlPlayback?, modifier: Modifier = Modifier) {
    val artwork = remember(playback?.artwork) { playback?.artwork?.asImageBitmap() }
    Surface(modifier.size(64.dp), shape = cardShape, color = MaterialTheme.colorScheme.primaryContainer) {
        Box(contentAlignment = Alignment.Center) {
            if (artwork == null) Icon(Icons.Default.MusicNote, null, Modifier.size(27.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer)
            else Image(artwork, "Track artwork", Modifier.fillMaxSize().clip(cardShape), contentScale = ContentScale.Crop)
        }
    }
}
