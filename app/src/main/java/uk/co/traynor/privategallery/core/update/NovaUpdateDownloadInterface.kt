package uk.co.traynor.privategallery.core.update

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import uk.co.traynor.privategallery.R
import uk.co.traynor.privategallery.core.ui.NovaBundledComponents

private val UpdateDeep = Color(0xFF071823)
private val UpdateCard = Color(0xFF102731)
private val UpdateBorder = Color(0xFF355661)
private val UpdateTeal = Color(0xFF65E3E1)
private val UpdateText = Color(0xFFF2F8FA)
private val UpdateMuted = Color(0xFFABC8D8)

@Composable
private fun UpdatePanel(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = UpdateCard, shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, UpdateBorder), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun UpdateStage(label: String, status: String, complete: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(if (complete) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
            contentDescription = null, tint = if (complete) UpdateTeal else UpdateBorder,
            modifier = Modifier.size(24.dp))
        Text(label, Modifier.weight(1f), color = UpdateText)
        Text(status, color = if (complete) UpdateTeal else UpdateMuted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun WifiOnlyChoice() {
    val context = LocalContext.current
    var wifi by remember { mutableStateOf(UpdateDownloadPolicy.wifiOnly(context)) }
    var failed by remember { mutableStateOf(false) }
    UpdatePanel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Wi-Fi-only downloads", fontWeight = FontWeight.SemiBold)
                Text("Prevent APK downloads over the cellular network.", color = UpdateMuted,
                    style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = wifi, onCheckedChange = { next ->
                failed = !UpdateDownloadPolicy.setWifiOnly(context, next)
                wifi = UpdateDownloadPolicy.wifiOnly(context)
            }, modifier = Modifier.testTag("update-wifi-only"))
        }
        if (failed) Text("Setting could not be saved. Try again.", color = MaterialTheme.colorScheme.error)
    }
}

/** Presentation only: READY is emitted by the existing verified package path, not a UI timer. */
@Composable
internal fun NovaUpdateDownloadInterface(state: NovaUpdateState, onCancel: () -> Unit, onRetry: () -> Unit, onOpen: () -> Unit = {}, onPause: (() -> Unit)? = null) {
    var visible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.phase) {
        if (state.phase == UpdatePhase.DOWNLOADING) visible = true
        if (state.phase == UpdatePhase.UP_TO_DATE || state.phase == UpdatePhase.CANCELLED) visible = false
    }
    val transferring = state.phase == UpdatePhase.DOWNLOADING || state.phase == UpdatePhase.VERIFYING
    val paused = state.phase == UpdatePhase.PAUSED
    val stopping = state.phase == UpdatePhase.PAUSING || state.phase == UpdatePhase.CANCELLING
    val verified = state.phase == UpdatePhase.READY || state.phase == UpdatePhase.INSTALLATION_REQUESTED
    if (!visible) {
        if (transferring || paused || stopping || verified || (state.release != null && state.phase in setOf(UpdatePhase.AVAILABLE, UpdatePhase.FAILED))) {
            TextButton(onClick = { onOpen(); visible = true }) {
                Text(if (transferring || paused || stopping) "View download" else "View update details")
            }
        }
        return
    }

    Dialog(onDismissRequest = { visible = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        MaterialTheme(colorScheme = darkColorScheme(primary = UpdateTeal, onPrimary = UpdateDeep,
            surface = UpdateCard, onSurface = UpdateText, background = UpdateDeep,
            onBackground = UpdateText, onSurfaceVariant = UpdateMuted, outline = UpdateBorder)) {
            Surface(Modifier.fillMaxSize().testTag("update-full-screen"), color = UpdateDeep) {
                Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                    Column(Modifier.widthIn(max = 600.dp).fillMaxHeight().fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { visible = false }) {
                                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = UpdateText)
                            }
                            Text("NovaOS · Software update", style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (transferring || paused || stopping) {
                                    Image(painterResource(R.drawable.nova_identity), null, Modifier.size(44.dp))
                                    val progress = state.progress
                                    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                        if (progress != null && (state.phase == UpdatePhase.DOWNLOADING || (paused && state.bytes > 0))) {
                                            CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(112.dp),
                                                strokeWidth = 9.dp, color = UpdateTeal, trackColor = UpdateBorder)
                                            Text("${(progress * 100).toInt()}%", Modifier.testTag("update-percent"),
                                                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                                        } else if (!paused) CircularProgressIndicator(Modifier.size(112.dp), strokeWidth = 9.dp,
                                            color = UpdateTeal, trackColor = UpdateBorder)
                                    }
                                } else if (verified) {
                                    Icon(Icons.Default.Shield, null, tint = UpdateTeal, modifier = Modifier.size(78.dp))
                                } else {
                                    Image(painterResource(R.drawable.nova_identity), null, Modifier.size(78.dp))
                                }
                                val heading = when (state.phase) {
                                    UpdatePhase.DOWNLOADING -> "Downloading update"
                                    UpdatePhase.PAUSING -> "Pausing update"
                                    UpdatePhase.PAUSED -> "Download paused"
                                    UpdatePhase.CANCELLING -> "Cancelling update"
                                    UpdatePhase.VERIFYING -> "Verifying update"
                                    UpdatePhase.READY -> "Ready to install"
                                    UpdatePhase.INSTALLATION_REQUESTED -> "Installing update"
                                    UpdatePhase.FAILED -> "Update interrupted"
                                    UpdatePhase.AVAILABLE -> "Update available"
                                    else -> state.message
                                }
                                Text(heading, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                state.release?.let { release ->
                                    Text("NovaOS ${release.version.raw} · Build ${release.versionCode ?: "—"}", color = UpdateMuted)
                                    if (!transferring && !verified && !paused && !stopping) release.apkSizeBytes?.let {
                                        Text("${updateMegabytes(it)} MB", color = UpdateMuted)
                                    }
                                }
                                Text(state.message, Modifier.testTag("update-transfer-status"), color = UpdateMuted)
                            }
                            when (state.phase) {
                                UpdatePhase.DOWNLOADING, UpdatePhase.PAUSED -> {
                                    UpdatePanel {
                                        Text(if (paused && state.bytes == 0L) "Saved progress unavailable until resume"
                                            else if (state.total > 0) "${updateMegabytes(state.bytes)} / ${updateMegabytes(state.total)} MB"
                                            else "${updateMegabytes(state.bytes)} MB downloaded · total unavailable",
                                            Modifier.testTag("update-byte-count"))
                                        val speed = state.bytesPerSecond?.takeIf { it > 0 }
                                        if (speed != null) {
                                            Text("${updateMegabytes(speed)} MB/s")
                                            if (state.total > state.bytes) {
                                                val seconds = 1 + (state.total - state.bytes - 1) / speed
                                                Text(if (seconds < 60) "About $seconds seconds remaining"
                                                    else "About ${1 + (seconds - 1) / 60} minutes remaining", color = UpdateMuted)
                                            }
                                        } else if(!paused) Text("Download speed and time remaining unavailable", color = UpdateMuted)
                                    }
                                }
                                UpdatePhase.VERIFYING -> Text("Checking SHA-256, NovaOS package, original signing certificate and build number.",
                                    color = UpdateMuted)
                                UpdatePhase.READY -> Text("Verification passed. Continue to Android to review and confirm installation.",
                                    color = UpdateMuted)
                                UpdatePhase.INSTALLATION_REQUESTED -> Text("Confirm the update in Android. NovaOS will check the installed version when you return.",
                                    color = UpdateMuted)
                                else -> Unit
                            }
                            if (transferring || paused || stopping || verified) {
                                UpdatePanel {
                                    UpdateStage("Download", when {
                                        paused -> "Paused"
                                        stopping -> "Stopping"
                                        state.phase == UpdatePhase.DOWNLOADING -> "In progress"
                                        else -> "Complete"
                                    }, state.phase == UpdatePhase.VERIFYING || verified)
                                    HorizontalDivider(color = UpdateBorder)
                                    UpdateStage("Verify package", if (verified) "Verified" else if (state.phase == UpdatePhase.VERIFYING) "In progress" else "Pending", verified)
                                    HorizontalDivider(color = UpdateBorder)
                                    UpdateStage("Ready to install", if (verified) "Ready" else "Pending", verified)
                                    HorizontalDivider(color = UpdateBorder)
                                    UpdateStage("Install", if (state.phase == UpdatePhase.INSTALLATION_REQUESTED) "Awaiting Android" else "Pending", false)
                                }
                            }
                            if (verified) {
                                UpdatePanel {
                                    UpdateStage("Download complete", "Passed", true)
                                    UpdateStage("Package integrity verified", "Passed", true)
                                    UpdateStage("Signing certificate verified", "Passed", true)
                                    UpdateStage("Package and version validated", "Passed", true)
                                }
                            }
                            if (paused || state.phase == UpdatePhase.AVAILABLE || state.phase == UpdatePhase.FAILED) {
                                NovaBundledComponents.publicReleaseNotes(state.release?.notes)?.let { notes ->
                                    UpdatePanel { Text("What's new", fontWeight = FontWeight.Bold); Text(notes) }
                                }
                                WifiOnlyChoice()
                            }
                        }
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            when {
                                state.phase == UpdatePhase.DOWNLOADING && onPause != null -> {
                                    Button(onClick = onPause, modifier = Modifier.fillMaxWidth()) { Text("Pause download") }
                                    OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel download") }
                                }
                                transferring -> OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                                    Text("Cancel download")
                                }
                                paused -> {
                                    Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Resume download") }
                                    OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel download") }
                                }
                                stopping -> Unit
                                state.phase == UpdatePhase.AVAILABLE && state.release != null ->
                                    Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Download update") }
                                state.phase == UpdatePhase.FAILED && state.release != null ->
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Retry download") }
                                        OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel download") }
                                    }
                                state.phase == UpdatePhase.READY ->
                                    Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Continue to Android installer") }
                            }
                            OutlinedButton(onClick = { visible = false }, modifier = Modifier.fillMaxWidth()) {
                                Text(when {
                                    transferring -> "Keep downloading"
                                    state.phase == UpdatePhase.READY -> "Install later"
                                    state.phase == UpdatePhase.AVAILABLE -> "Later"
                                    else -> "Close"
                                })
                            }
                            if (transferring || stopping || paused) Text("Android can continue an active download in the background with a software-update notification. If Android stops the transfer, check for updates and resume safely. Saved bytes are revalidated; the download may restart if the server cannot resume.",
                                color = UpdateMuted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

