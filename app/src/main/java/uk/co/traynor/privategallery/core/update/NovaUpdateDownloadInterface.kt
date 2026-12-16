package uk.co.traynor.privategallery.core.update

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import uk.co.traynor.privategallery.ui.novaScene

/** Presentation only. The transfer, APK identity checks and Android installer remain in the updater. */
@Composable
internal fun NovaUpdateDownloadInterface(state: NovaUpdateState, onCancel: () -> Unit, onRetry: () -> Unit) {
    var visible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.phase) {
        if (state.phase == UpdatePhase.DOWNLOADING) visible = true
        if (state.phase == UpdatePhase.UP_TO_DATE || state.phase == UpdatePhase.CANCELLED) visible = false
    }
    val transferring = state.phase == UpdatePhase.DOWNLOADING || state.phase == UpdatePhase.VERIFYING
    if (!visible) {
        if (transferring) TextButton(onClick = { visible = true }) { Text("View download") }
        return
    }

    Dialog(onDismissRequest = { visible = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().testTag("update-full-screen")) {
            Box(Modifier.fillMaxSize().novaScene().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 600.dp).fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("NovaOS update", style = MaterialTheme.typography.headlineSmall)
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        state.release?.let { release ->
                            Text("${release.version.raw} · Build ${release.versionCode ?: "—"}",
                                style = MaterialTheme.typography.titleMedium)
                        }
                        if (transferring) {
                            val progress = state.progress
                            Box(Modifier.fillMaxWidth().padding(vertical = 20.dp),
                                contentAlignment = Alignment.Center) {
                                if (progress != null && state.phase == UpdatePhase.DOWNLOADING) {
                                    CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(112.dp),
                                        strokeWidth = 7.dp)
                                    Text("${(progress * 100).toInt()}%", Modifier.testTag("update-percent"),
                                        style = MaterialTheme.typography.headlineMedium)
                                } else CircularProgressIndicator(modifier = Modifier.size(112.dp), strokeWidth = 7.dp)
                            }
                        }
                        Text(state.message, Modifier.testTag("update-transfer-status"))
                        when (state.phase) {
                            UpdatePhase.DOWNLOADING -> {
                                Text(if (state.total > 0) "${updateMegabytes(state.bytes)} / ${updateMegabytes(state.total)} MB"
                                    else "${updateMegabytes(state.bytes)} MB downloaded · total unavailable",
                                    Modifier.testTag("update-byte-count"))
                                state.bytesPerSecond?.takeIf { it > 0 }?.let { speed ->
                                    Text("${updateMegabytes(speed)} MB/s")
                                    if (state.total > state.bytes) {
                                        val remaining = state.total - state.bytes
                                        val seconds = 1 + (remaining - 1) / speed
                                        Text(if (seconds < 60) "About $seconds seconds remaining"
                                            else "About ${1 + (seconds - 1) / 60} minutes remaining")
                                    }
                                }
                            }
                            UpdatePhase.VERIFYING ->
                                Text("Checking SHA-256, NovaOS package, original signing certificate and build number.")
                            UpdatePhase.READY ->
                                Text("Verification passed. Continue to Android to review and confirm installation.")
                            UpdatePhase.INSTALLATION_REQUESTED ->
                                Text("Confirm the update in Android. NovaOS will check the installed version when you return.")
                            else -> Unit
                        }
                        state.release?.notes?.takeIf { it.isNotBlank() }?.let {
                            HorizontalDivider()
                            Text("Release notes", style = MaterialTheme.typography.titleSmall)
                            Text(it)
                        }
                    }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        when {
                            transferring -> OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                                Text("Cancel download")
                            }
                            state.phase == UpdatePhase.FAILED && state.release != null ->
                                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Retry download") }
                            state.phase == UpdatePhase.READY ->
                                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Continue to Android installer") }
                        }
                        TextButton(onClick = { visible = false }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (transferring) "Keep downloading" else "Close")
                        }
                    }
                }
            }
        }
    }
}
