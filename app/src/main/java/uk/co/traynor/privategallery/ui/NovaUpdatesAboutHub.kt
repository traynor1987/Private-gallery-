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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.R
import uk.co.traynor.privategallery.core.ui.NovaBundledComponents.NovaBundledComponent
import uk.co.traynor.privategallery.core.ui.NovaBundledComponents
import uk.co.traynor.privategallery.core.update.NovaUpdateState
import uk.co.traynor.privategallery.core.update.UpdatePhase

private val HubNavy = Color(0xFF102731)
private val HubDeep = Color(0xFF0B1E28)
private val HubLine = Color(0xFF355661)
private val HubTeal = Color(0xFF65E3E1)
private val HubText = Color(0xFFF2F8FA)
private val HubMuted = Color(0xFFABC8D8)
private val HubShape = RoundedCornerShape(18.dp)

@Composable
internal fun NovaUpdatesAboutHeader(title: String, backLabel: String, onBack: () -> Unit) {
    Surface(shape = HubShape, color = HubNavy, border = BorderStroke(1.dp, HubLine),
        modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = backLabel, tint = HubText)
            }
            Text(title, Modifier.weight(1f).semantics { heading() }.padding(end = 12.dp),
                color = HubText, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun HubCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = HubShape, color = HubNavy, border = BorderStroke(1.dp, HubLine),
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
internal fun NovaUpdatesActionRow(title: String, icon: ImageVector, enabled: Boolean = true,
    modifier: Modifier = Modifier, subtitle: String? = null, trailing: String? = null, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, color = HubNavy,
        shape = RoundedCornerShape(12.dp), modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(color = HubDeep, shape = RoundedCornerShape(13.dp),
                modifier = Modifier.size(46.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = if (enabled) HubTeal else HubMuted,
                        modifier = Modifier.size(26.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = if (enabled) HubText else HubMuted,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                subtitle?.let { Text(it, color = HubMuted, style = MaterialTheme.typography.bodySmall) }
            }
            if (trailing != null) Text(trailing, color = HubMuted,
                style = MaterialTheme.typography.labelMedium)
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = HubMuted,
                modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun VersionTargets(versionName: String, installedBuild: Long,
    onInstalled: () -> Unit, onVersion: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Surface(onClick = onVersion, shape = RoundedCornerShape(9.dp), color = HubNavy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings-about-version")) {
            Box(Modifier.padding(horizontal = 5.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                Text("NovaOS $versionName", color = HubText,
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
        }
        Surface(onClick = onInstalled, shape = RoundedCornerShape(9.dp), color = HubNavy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings-installed-version")) {
            Column(Modifier.padding(horizontal = 5.dp, vertical = 5.dp)) {
                Text("Installed", color = HubMuted, style = MaterialTheme.typography.labelMedium)
                Text("Build $installedBuild", color = HubMuted,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun componentIcon(id: String): ImageVector = when (id) {
    "core", "launcher", "utilities", "store" -> Icons.Default.Apps
    "whats-up" -> Icons.Default.ChatBubbleOutline
    "companion", "intelligence" -> Icons.Default.AutoAwesome
    "guardian", "privacy", "permissions", "sanctuary" -> Icons.Default.Shield
    "photo-search", "gallery", "photo-editor" -> Icons.Default.PhotoLibrary
    "camera" -> Icons.Default.PhotoCamera
    "browser" -> Icons.Default.Language
    "vpn" -> Icons.Default.VpnKey
    "backup" -> Icons.Default.Backup
    "update-centre" -> Icons.Default.SystemUpdate
    "notifications" -> Icons.Default.Notifications
    "control-centre" -> Icons.Default.Settings
    "themes", "lock-studio" -> Icons.Default.Palette
    "desktop" -> Icons.Default.Computer
    "working" -> Icons.Default.DirectionsCar
    "health" -> Icons.Default.Favorite
    "notes", "files", "clipboard" -> Icons.Default.Description
    "calendar" -> Icons.Default.CalendarMonth
    "contacts" -> Icons.Default.Contacts
    "share-hub" -> Icons.Default.Share
    "storage-intelligence" -> Icons.Default.Storage
    "calculator" -> Icons.Default.Calculate
    "arcade" -> Icons.Default.SportsEsports
    else -> Icons.Default.Info
}

@Composable
internal fun NovaUpdatesAboutHub(installedVersion: String, installedBuild: Long,
    state: NovaUpdateState?, updateStatus: String, lastChecked: String, testEdition: Boolean,
    updateAvailable: Boolean, canBackup: Boolean, selectedId: String?,
    onInstalled: () -> Unit, onVersion: () -> Unit, onCheck: () -> Unit,
    onDownload: () -> Unit, onBackup: () -> Unit, onComponent: (String) -> Unit,
    onLicences: () -> Unit, archive: (@Composable () -> Unit)?,
    downloadProgress: (@Composable () -> Unit)?,
    discoveryNotice: Boolean = false) {
    MaterialTheme(colorScheme = darkColorScheme(primary = HubTeal, onPrimary = HubDeep,
        secondary = HubTeal, onSecondary = HubDeep, background = HubDeep, surface = HubNavy,
        onSurface = HubText, surfaceVariant = HubDeep, onSurfaceVariant = HubMuted, outline = HubLine)) {
        Surface(color = HubDeep, modifier = Modifier.fillMaxWidth()) {
        val selected = NovaBundledComponents.entries.firstOrNull { it.id == selectedId }
        if (selected != null && !testEdition) {
            ComponentInformation(selected, installedVersion, installedBuild, state)
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                HubCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Image(painterResource(R.drawable.nova_identity), contentDescription = null,
                            modifier = Modifier.size(76.dp))
                        VersionTargets(installedVersion, installedBuild, onInstalled, onVersion,
                            Modifier.weight(1f))
                    }
                    val phase = state?.phase
                    val indicator = when (phase) {
                        UpdatePhase.UP_TO_DATE -> Color(0xFF83E995)
                        UpdatePhase.FAILED -> Color(0xFFFFB4AB)
                        UpdatePhase.AVAILABLE -> Color(0xFFFFD18A)
                        else -> HubTeal
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(color = indicator, shape = RoundedCornerShape(50), modifier = Modifier.size(10.dp)) {}
                        Text(state?.message ?: updateStatus, color = HubText,
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    if (discoveryNotice) Text("Protected settings unlocked", color = HubMuted)
                    if (testEdition) {
                        Text("Test Edition updates are installed separately.", color = HubMuted)
                    } else {
                        val release = state?.release
                        Text(if (release != null) "Latest: NovaOS ${release.version.raw} · Build ${release.versionCode ?: "—"}"
                            else "Latest: not yet verified", color = HubMuted, style = MaterialTheme.typography.bodyMedium)
                        Text("Last checked: $lastChecked", color = HubMuted, style = MaterialTheme.typography.bodySmall)
                        Button(onClick = onCheck, enabled = state?.busy != true,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                            shape = RoundedCornerShape(28.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = HubTeal, contentColor = HubDeep)) {
                            Text("Check for updates", fontWeight = FontWeight.Bold)
                        }
                        if (archive != null) {
                            HorizontalDivider(color = HubLine)
                            archive()
                        }
                    }
                }
                if (!testEdition && (state?.release != null || updateAvailable ||
                        state?.phase in setOf(UpdatePhase.DOWNLOADING, UpdatePhase.VERIFYING, UpdatePhase.FAILED,
                            UpdatePhase.PAUSED, UpdatePhase.PAUSING, UpdatePhase.CANCELLING, UpdatePhase.CANCELLED, UpdatePhase.INSTALLATION_REQUESTED))) {
                    HubCard {
                        Text("Update package", color = HubText, style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold)
                        state?.release?.apkSizeBytes?.let {
                            Text("Download size: ${uk.co.traynor.privategallery.core.update.updateMegabytes(it)} MB", color = HubMuted)
                        }
                        NovaBundledComponents.publicReleaseNotes(state?.release?.notes)?.let { Text(it, color = HubText) }
                        downloadProgress?.invoke()
                        if (canBackup && state?.release != null && state.phase != UpdatePhase.UP_TO_DATE) {
                            OutlinedButton(onClick = onBackup, enabled = !state.busy,
                                modifier = Modifier.fillMaxWidth()) { Text("Create backup before updating") }
                        }
                        if (state?.release != null && !state.busy && state.phase != UpdatePhase.UP_TO_DATE) {
                            Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                                Text(when (state.phase) {
                                    UpdatePhase.READY -> "Install update"
                                    UpdatePhase.FAILED -> "Retry download"
                                    UpdatePhase.PAUSED -> "Resume download"
                                    else -> "Download update"
                                })
                            }
                        } else if (state == null && updateAvailable) {
                            Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) { Text("Download & Install") }
                        }
                    }
                }
                if (!testEdition) {
                    Text("System components", Modifier.semantics { heading() }, color = HubText,
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    HubCard {
                        NovaBundledComponents.entries.forEachIndexed { index, component ->
                            if (index > 0) HorizontalDivider(color = HubLine)
                            NovaUpdatesActionRow(title = component.title, subtitle = component.purpose,
                                trailing = component.status, icon = componentIcon(component.id),
                                modifier = Modifier.testTag("system-component-${component.id}"),
                                onClick = { onComponent(component.id) })
                        }
                    }
                }
                HubCard {
                    NovaUpdatesActionRow("Licences & legal", Icons.Default.Description,
                        subtitle = "Third-party licences", onClick = onLicences)
                    Text("Media stays in encrypted private app storage until you restore it.",
                        color = HubMuted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        }
    }
}

@Composable
private fun ComponentInformation(component: NovaBundledComponent, installedVersion: String,
    installedBuild: Long, state: NovaUpdateState?) {
    Column(Modifier.fillMaxWidth().testTag("system-component-details"),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        HubCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(color = HubDeep, shape = RoundedCornerShape(16.dp), modifier = Modifier.size(64.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(componentIcon(component.id), contentDescription = null, tint = HubTeal,
                            modifier = Modifier.size(34.dp))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(component.title, color = HubText, style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold)
                    Text(component.versionLabel(installedVersion, installedBuild), color = HubMuted)
                }
            }
            HorizontalDivider(color = HubLine)
            Text("Purpose", style = MaterialTheme.typography.titleMedium, color = HubText)
            Text(component.purpose, color = HubMuted)
            Text("Status", style = MaterialTheme.typography.titleMedium, color = HubText)
            Text(component.status, color = HubTeal)
            Text("Included with NovaOS. Updated as part of the system package, not independently.", color = HubMuted)
        }
        HubCard {
            Text("Changelog", color = HubText, style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold)
            Text("No component-specific changelog is published.", color = HubMuted)
            val release = state?.release
            val notes = NovaBundledComponents.releaseNotesForInstalled(installedVersion, installedBuild,
                release?.version?.raw, release?.versionCode, release?.notes)
            if (notes != null) {
                HorizontalDivider(color = HubLine)
                Text("NovaOS release notes (shared)", color = HubText, style = MaterialTheme.typography.titleMedium)
                Text(notes, color = HubMuted)
            } else {
                Text("No verified release notes for the installed build are available in this update check.", color = HubMuted)
            }
        }
    }
}
