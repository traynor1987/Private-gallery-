package uk.co.traynor.privategallery.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.R

internal data class NovaSettingsDestination(
    val title: String, val subtitle: String, val icon: ImageVector,
    val tag: String, val terms: String = "", val enabled: Boolean = true,
    val open: () -> Unit,
) {
    fun matches(query: String) = query.trim().split(Regex("\\s+")).all {
        "$title $subtitle $terms".contains(it, ignoreCase = true)
    }
}

private val Navy = Color(0xFF102731)
private val Deep = Color(0xFF0B1E28)
private val Line = Color(0xFF355661)
private val Teal = Color(0xFF65E3E1)
private val White = Color(0xFFF2F8FA)
private val Muted = Color(0xFFABC8D8)

@Composable
internal fun NovaPremiumSettingsHub(
    query: String, onQuery: (String) -> Unit,
    version: String, status: String, onAbout: () -> Unit,
    quick: List<NovaSettingsDestination>, groups: List<Pair<String, List<NovaSettingsDestination>>>,
) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Teal, onPrimary = Deep, surface = Navy,
        onSurface = White, surfaceVariant = Deep, onSurfaceVariant = Muted, outline = Line)) {
        Column(Modifier.fillMaxWidth().testTag("nova-premium-settings-hub"),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(query, onQuery, modifier = Modifier.fillMaxWidth().testTag("space-settings-search"),
                singleLine = true, label = { Text("Search settings") },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = Teal) },
                shape = RoundedCornerShape(24.dp),
                trailingIcon = if (query.isBlank()) null else ({
                    IconButton(onClick = { onQuery("") }) { Icon(Icons.Default.Close, "Clear search") }
                }))
            if (query.isBlank()) {
                Surface(onClick = onAbout, color = Navy, border = BorderStroke(1.dp, Line),
                    shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().testTag("settings-version-card")) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Image(painterResource(R.drawable.nova_identity), null, Modifier.size(60.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("NovaOS", color = White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(version, color = White, style = MaterialTheme.typography.titleMedium)
                            Text(status, color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = Teal)
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val count = if (maxWidth >= 620.dp) 4 else 2
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        quick.chunked(count).forEach { items ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items.forEach { item -> QuickTile(item, Modifier.weight(1f)) }
                                repeat(count - items.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
            val visible = if (query.isBlank()) groups else listOf("Search results" to
                (quick + groups.flatMap { it.second }).distinctBy { it.tag }.filter { it.matches(query) })
            if (visible.all { it.second.isEmpty() }) Text("No settings match your search.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            visible.filter { it.second.isNotEmpty() }.forEach { (title, entries) ->
                Text(title, color = White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Surface(color = Navy, border = BorderStroke(1.dp, Line), shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                        entries.forEachIndexed { index, item ->
                            if (index > 0) HorizontalDivider(color = Line)
                            NovaUpdatesActionRow(item.title, item.icon, enabled = item.enabled,
                                modifier = Modifier.testTag(item.tag), subtitle = item.subtitle, onClick = item.open)
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun QuickTile(item: NovaSettingsDestination, modifier: Modifier) {
    Surface(onClick = item.open, enabled = item.enabled, color = Navy, border = BorderStroke(1.dp, Line),
        shape = RoundedCornerShape(16.dp), modifier = modifier.heightIn(min = 78.dp).testTag(item.tag)) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Icon(item.icon, null, tint = Teal, modifier = Modifier.size(25.dp))
            Text(item.title, color = if (item.enabled) White else Muted, modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Icon(Icons.Default.ChevronRight, null, tint = Muted, modifier = Modifier.size(16.dp))
        }
    }
}
