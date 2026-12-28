package uk.co.traynor.privategallery.novaos2

import uk.co.traynor.privategallery.ui.NovaCompactStatus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.ui.LocalNovaPremium
import uk.co.traynor.privategallery.ui.novaPanel

@Composable
internal fun NovaSystemIconTile(icon: ImageVector) {
    Surface(shape = RoundedCornerShape(11.dp), color = MaterialTheme.colorScheme.primaryContainer) {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(8.dp).size(20.dp),
            tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
internal fun NovaSystemOverview(title: String, detail: String, icon: ImageVector, modifier: Modifier = Modifier) {
    if (!LocalNovaPremium.current) return
    NovaCompactStatus(title, detail, icon, modifier)
}

@Composable
internal fun NovaSystemMetricBar(label: String, value: String, amount: Long, scale: Long) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val fraction = if (scale <= 0L) 0f else (amount.coerceIn(0, scale).toDouble() / scale).toFloat()
        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
    }
}
