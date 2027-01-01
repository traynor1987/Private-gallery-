package uk.co.traynor.privategallery.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.hidden.PrimaryCopyAccess
import uk.co.traynor.privategallery.core.vault.VaultItem
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PrimaryCopyDialog(access: PrimaryCopyAccess, onClose: () -> Unit, onComplete: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val alive = remember(access) { AtomicBoolean(true) }
    var pin by remember(access) { mutableStateOf("") }
    var entries by remember(access) { mutableStateOf<List<VaultItem>?>(null) }
    var selected by remember(access) { mutableStateOf<Set<String>>(emptySet()) }
    var busy by remember(access) { mutableStateOf(false) }
    var error by remember(access) { mutableStateOf<String?>(null) }
    var progress by remember(access) { mutableStateOf(0 to 0) }
    var showHistory by remember(access) {mutableStateOf(false)}
    var moveConfirmation by remember(access) {mutableStateOf<List<String>?>(null)}
    var moving by remember(access) {mutableStateOf(false)}
    val cancelled=remember(access) {AtomicBoolean(false)}
    val close = {
        cancelled.set(true);moveConfirmation=null;access.close(); pin = ""; selected = emptySet(); entries = null
        if (alive.compareAndSet(true, false)) onClose()
    }
    DisposableEffect(access) { onDispose { alive.set(false);cancelled.set(true);access.close() } }
    LaunchedEffect(access) {
        while (access.isActive()) delay(100)
        cancelled.set(true);pin = ""; selected = emptySet(); entries = null;moveConfirmation=null
        if (alive.compareAndSet(true, false)) onClose()
    }
    fun transfer(ids:List<String>,move:Boolean) {
        if(busy||ids.isEmpty()||!alive.get()||!access.isActive())return
        busy=true;moving=move;cancelled.set(false);progress=0 to ids.size
        scope.launch {
            val result=withContext(Dispatchers.IO) {
                runCatching { access.transfer(ids,move,{cancelled.get()}) { done,total ->
                    scope.launch {if(alive.get()&&access.isActive())progress=done to total}
                }}
            }
            if(alive.get()&&access.isActive()) {
                val message=result.fold({ value ->
                    val remaining=value.total-value.verified-value.failed
                    if(move) {
                        val state=if(value.interrupted)"Transfer interrupted" else if(value.failed>0||value.moved<value.verified)"Transfer partially complete" else "Transfer complete"
                        "$state: ${value.verified}/${value.total} verified Hidden copies; ${value.moved} moved to Nova Space Recently Deleted; ${value.verified-value.moved} copied with originals retained; ${value.failed} failed; $remaining unprocessed."
                    } else {
                        "${if(value.interrupted)"Copy interrupted. " else ""}Verified ${value.verified} of ${value.total} in Hidden; ${value.failed} failed; $remaining unprocessed. Nova Space originals unchanged."
                    }
                },{
                    if(move)"Move interrupted. Verified copies may remain in Hidden. Check transfer history for moved or retained originals."
                    else "Copy interrupted. Verified items remain in Hidden; Nova Space originals unchanged."
                })
                // Claim delivery before retirement wakes the session watcher.
                if(alive.compareAndSet(true,false)){access.close();onComplete(message)}
            }
        }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn)) {
        Surface(Modifier.fillMaxSize()) {
            if (entries == null) {
                PasscodeKeypad(
                    pin = pin, onPinChange = { if (!busy) pin = it.take(12) },
                    appTitle = "Copy from Nova Space", action = if (busy) "Verifying…" else "Continue",
                    message = error, enabled = !busy,
                    secondary = { TextButton(onClick = close) { Text("Cancel") } },
                    onSubmit = {
                    if (busy || pin.length !in 6..12) return@PasscodeKeypad
                    val input = pin.toCharArray(); pin = ""; busy = true; error = null
                    scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                        val result = try { withContext(Dispatchers.IO) { runCatching { access.authenticate(input); access.items() } } }
                        finally { input.fill('\u0000') }
                        if (alive.get() && access.isActive()) {
                            busy = false
                            result.onSuccess { entries = it }.onFailure { error = "Nova Space authentication failed. Check your PIN and try again." }
                        }
                    }
                })
            } else {
                Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp)) {
                    Text("Nova Space", style = MaterialTheme.typography.headlineSmall)
                    Text("Copy or move to Hidden · up to 2 GiB each")
                    FlowRow {
                        TextButton(enabled=!busy,onClick={selected=entries.orEmpty().filter {it.plaintextSize<=uk.co.traynor.privategallery.core.hidden.HiddenChunkStore.MAX_BYTES}.mapTo(linkedSetOf()){it.id}}) {Text("Select all")}
                        TextButton(enabled=!busy,onClick={selected=emptySet()}) {Text("Deselect all")}
                        TextButton(enabled=!busy,onClick={showHistory=true}) {Text("Transfer history")}
                    }
                    if(showHistory) TransferHistoryDialog(access,onDismiss={showHistory=false})
                    if (busy) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("${if(moving) "Moving" else "Copying"} ${progress.first} of ${progress.second}")
                    }
                    LazyVerticalGrid(columns = GridCells.Adaptive(100.dp), modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(entries.orEmpty(), key = { it.id }) { item ->
                            val enabled = !busy && item.plaintextSize <= uk.co.traynor.privategallery.core.hidden.HiddenChunkStore.MAX_BYTES
                            Column(Modifier.clickable(enabled = enabled) {
                                selected = if (item.id in selected) selected - item.id else selected + item.id
                            }) {
                                PrimaryCopyPreview(access, item, !busy)
                                Row {
                                    Checkbox(checked = item.id in selected, onCheckedChange = null, enabled = enabled)
                                    Text(item.displayName, maxLines = 2, modifier = Modifier.weight(1f))
                                }
                                if (item.plaintextSize > uk.co.traynor.privategallery.core.hidden.HiddenChunkStore.MAX_BYTES) Text("Over 2 GiB")
                            }
                        }
                    }
                    if (entries.orEmpty().isEmpty()) Text("No Nova Space media available.")
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = {if(busy)cancelled.set(true) else close()}) { Text(if(busy)"Stop after this item" else "Cancel") }
                        Button(enabled = !busy && selected.isNotEmpty(), onClick = {transfer(selected.toList(),false)}) { Text("Copy to Hidden (${selected.size})") }
                        OutlinedButton(enabled=!busy&&selected.isNotEmpty(),onClick={moveConfirmation=selected.toList()}) {Text("Move to Hidden (${selected.size})")}
                    }
                }
            }
        }
    }
    moveConfirmation?.let {ids->
        androidx.compose.material3.AlertDialog(
            onDismissRequest={moveConfirmation=null},
            properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
            title={Text("Move ${ids.size} selected media to Hidden?")},
            text={Text("Each encrypted Hidden copy is verified before its matching Nova Space original is moved to Recently Deleted. Items not verified and moved retain their originals. Completed moves remain even if you stop later. Copy instead to leave all originals in Nova Space.")},
            confirmButton={TextButton(onClick={moveConfirmation=null;transfer(ids,true)}){Text("Verify and move")}},
            dismissButton={TextButton(onClick={moveConfirmation=null}){Text("Cancel move")}},
        )
    }
}

@Composable
private fun PrimaryCopyPreview(access: PrimaryCopyAccess, item: VaultItem, load: Boolean) {
    var bitmap by remember(access,item.id) { mutableStateOf<Bitmap?>(null) }
    DisposableEffect(access,item.id) { onDispose { bitmap?.recycle(); bitmap = null } }
    LaunchedEffect(access,item.id, load) {
        if (load && bitmap == null && item.plaintextSize <= 16L * 1024 * 1024) {
            var pending: Bitmap? = null
            try {
                withContext(Dispatchers.IO) { pending = runCatching { access.preview(item.id) }.getOrNull() }
                if (access.isActive()) { bitmap = pending; pending = null }
            } finally { pending?.recycle() }
        }
    }
    Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
        bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}
