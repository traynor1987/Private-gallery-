package uk.co.traynor.privategallery.novaos2

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog as ComposeAlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import java.time.Instant
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.home2.CoreWorkspaceHeader
import uk.co.traynor.privategallery.home2.NovaClipboardLibrary
import uk.co.traynor.privategallery.home2.NovaNote
import uk.co.traynor.privategallery.home2.NovaNotesLibrary
import uk.co.traynor.privategallery.home2.NovaSnippet
import uk.co.traynor.privategallery.home2.NovaTask
import uk.co.traynor.privategallery.home2.NovaTaskLibrary
import uk.co.traynor.privategallery.intelligence.intelligencePrivateAllowed

internal const val NOVA_SHARE_TEXT_LIMIT = 8_000
internal const val NOVA_SHARE_TASK_LIMIT = 4_096
private const val NOVA_SHARE_TITLE_LIMIT = 200

internal fun parseNovaSharedText(value: CharSequence?): String? {
    if (value == null || value.length !in 1..NOVA_SHARE_TEXT_LIMIT) return null
    val text = value.toString().replace("\r\n", "\n").replace('\r', '\n')
    return text.takeIf { it.isNotBlank() && it.none { char -> char.isISOControl() && char !in "\n\t" } }
}

internal fun novaShareTitle(text: String): String = text.lineSequence().map(String::trim)
    .firstOrNull(String::isNotBlank)?.let { first ->
        first.take(NOVA_SHARE_TITLE_LIMIT).trimEnd().let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }
    }.orEmpty()

/** Android text shares only stage a bounded review in memory. Main owns authentication. */
class NovaShareTargetActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = if (savedInstanceState == null && intelligencePrivateAllowed(this)) {
            runCatching { acceptedNovaShare(intent) }.getOrNull()
        } else null
        setIntent(Intent())
        if (text == null) { finish(); return }
        AlertDialog.Builder(this)
            .setTitle("Open Nova Share Hub?")
            .setMessage("Unlock Primary Space to review this text and choose where to save or share it.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Continue") { _, _ ->
                if (intelligencePrivateAllowed(this)) {
                    openNovaPrimaryPresentation(this) { space, done, canUse -> NovaShareHub(space, text, done, canUse) }
                }
            }
            .setOnDismissListener { finish() }
            .show()
    }
}

internal fun acceptedNovaShare(intent: Intent): String? {
    if (intent.action != Intent.ACTION_SEND || intent.type != "text/plain" || intent.data != null ||
        intent.selector != null || intent.hasExtra(Intent.EXTRA_STREAM)) return null
    intent.clipData?.let { clips ->
        if (clips.itemCount != 1) return null
        val clip = clips.getItemAt(0)
        if (clip.uri != null || clip.intent != null) return null
    }
    return parseNovaSharedText(intent.getCharSequenceExtra(Intent.EXTRA_TEXT))
}

private class NovaOutboundReview(val token: NovaShareReviewGate.Token, val uri: Uri?)
private enum class ShareDestination { NOTES, TASKS, CLIPBOARD }

@Composable
internal fun NovaShareHub(space: SpaceContext, inbound: String?, onBack: () -> Unit, canUse: () -> Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ownerLifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycle by ownerLifecycle.currentStateAsState()
    val resumed = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val gate = remember(space) { NovaShareReviewGate() }
    val foreground = remember(space, ownerLifecycle) { AtomicBoolean(ownerLifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var retired by remember(space) { mutableStateOf(false) }
    var text by remember(space) { mutableStateOf(if (space.spaceId == "primary") inbound.orEmpty() else "") }
    var title by remember(space) { mutableStateOf(novaShareTitle(text)) }
    var status by remember(space) { mutableStateOf<String?>(null) }
    var working by remember(space) { mutableStateOf(false) }
    var pickingDocument by remember(space) { mutableStateOf(false) }
    var selectedDocument by remember(space) { mutableStateOf<Uri?>(null) }
    var review by remember(space) { mutableStateOf<NovaOutboundReview?>(null) }
    var writePermit by remember(space) { mutableStateOf<AtomicBoolean?>(null) }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (pickingDocument && uri?.scheme == "content" && !uri.authority.isNullOrBlank() && space.current()) {
            selectedDocument = uri
        } else working = false
        pickingDocument = false
    }

    fun authorized() = !retired && foreground.get() && ownerLifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
        space.spaceId == "primary" && space.current() && canUse()

    fun cancelReview() {
        gate.revoke()
        review = null
        working = false
        status = "Share approval cancelled."
    }

    DisposableEffect(gate, ownerLifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && !retired) foreground.set(true)
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_DESTROY) {
                foreground.set(false)
                gate.revoke()
                writePermit?.set(false)
                if (review != null) cancelReview()
            }
        }
        ownerLifecycle.addObserver(observer)
        val disposed = AtomicBoolean(false)
        val retirement = space.onRetire {
            foreground.set(false)
            gate.revoke()
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (!disposed.get()) {
                    retired = true
                    writePermit?.set(false)
                    review = null
                    selectedDocument = null
                    pickingDocument = false
                    working = false
                    text = ""
                    title = ""
                    status = null
                }
            }
        }
        onDispose {
            disposed.set(true)
            retirement.close()
            foreground.set(false)
            gate.revoke()
            writePermit?.set(false)
            ownerLifecycle.removeObserver(observer)
        }
    }

    fun openReview(uri: Uri?) {
        val body = parseNovaSharedText(text) ?: run { working = false; return }
        val target = uri?.toString().orEmpty()
        val operation = if (uri == null) NovaShareReviewGate.Operation.ANDROID_CHOOSER else NovaShareReviewGate.Operation.DOCUMENT_WRITE
        val token = gate.issue(operation, body, target, SystemClock.elapsedRealtime(), authorized())
        if (token == null) { working = false; return }
        working = true
        status = null
        review = NovaOutboundReview(token, uri)
    }

    // Choosing a document alone never authorizes writing text. Await a fresh
    // explicit review in the returned, still-authenticated Primary screen.
    LaunchedEffect(resumed, selectedDocument) {
        val uri = selectedDocument ?: return@LaunchedEffect
        if (!resumed) return@LaunchedEffect
        selectedDocument = null
        if (authorized()) openReview(uri) else working = false
    }
    LaunchedEffect(review) {
        val pending = review ?: return@LaunchedEffect
        delay(NovaShareReviewGate.REVIEW_MILLIS)
        if (review === pending) {
            cancelReview()
            status = "Share approval expired. Review again."
        }
    }

    fun completeReview(pending: NovaOutboundReview) {
        val body = parseNovaSharedText(text)
        val uri = pending.uri
        val operation = if (uri == null) NovaShareReviewGate.Operation.ANDROID_CHOOSER else NovaShareReviewGate.Operation.DOCUMENT_WRITE
        if (review !== pending || body == null ||
            !gate.consume(pending.token, operation, body, uri?.toString().orEmpty(), SystemClock.elapsedRealtime(), authorized())) {
            cancelReview()
            return
        }
        review = null
        if (uri == null) {
            working = false
            if (!authorized()) return
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body)
            val chooser = Intent.createChooser(send, "Share this text").putExtra(
                Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(android.content.ComponentName(context, NovaShareTargetActivity::class.java)))
            status = if (runCatching { context.startActivity(chooser) }.isSuccess)
                "Choose a recipient in Android Share." else "Android Share is unavailable."
            return
        }
        val permit = AtomicBoolean(true)
        writePermit = permit
        scope.launch {
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    fun current() = permit.get() && foreground.get() && space.current() && canUse()
                    val payload = body.toByteArray(Charsets.UTF_8)
                    try {
                        check(current())
                        val stream = checkNotNull(context.contentResolver.openOutputStream(uri, "w"))
                        stream.use {
                            var offset = 0
                            while (offset < payload.size) {
                                check(current())
                                val count = minOf(1024, payload.size - offset)
                                it.write(payload, offset, count)
                                offset += count
                            }
                            check(current())
                        }
                        check(current())
                    } finally { payload.fill(0) }
                }.isSuccess
            }
            permit.set(false)
            writePermit = null
            working = false
            if (authorized()) status = if (written) "Text saved in the selected document."
                else "Text write was interrupted or unavailable; the selected document may be incomplete."
        }
    }

    fun save(destination: ShareDestination) {
        if (!authorized() || working) return
        val body = parseNovaSharedText(text) ?: return
        val name = title.trim().ifBlank { novaShareTitle(body) }
        if (name.isBlank() || (destination == ShareDestination.TASKS && body.length > NOVA_SHARE_TASK_LIMIT)) return
        working = true
        status = null
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        when (destination) {
                            ShareDestination.NOTES -> saveNovaSharedRecord(space, name, body, true, canUse)
                            ShareDestination.TASKS -> saveNovaSharedRecord(space, name, body, false, canUse)
                            ShareDestination.CLIPBOARD -> saveNovaSharedSnippet(space, name, body, canUse)
                        }
                    }.getOrDefault(false)
                }
                if (!authorized()) return@launch
                status = when {
                    !saved -> "The destination could not be saved. Retry when it is available."
                    destination == ShareDestination.NOTES -> "Saved to Nova Notes."
                    destination == ShareDestination.TASKS -> "Added to Nova Tasks."
                    else -> "Saved as a sensitive snippet in Nova Clipboard."
                }
                if (saved) { text = ""; title = "" }
            } finally { working = false }
        }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(16.dp).testTag("nova-share-review"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoreWorkspaceHeader("Nova Share Hub", true, onBack)
        if (!authorized()) {
            Text("Share review is paused while Primary Space is unavailable.")
        } else {
            Text("Review the text and choose where to send it.", style = MaterialTheme.typography.bodyMedium)
            val selectable = parseNovaSharedText(text)
            OutlinedTextField(title, { value -> title = value.filterNot(Char::isISOControl).take(NOVA_SHARE_TITLE_LIMIT) }, enabled = !working,
                label = { Text("Title") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(text, { if (it.length <= NOVA_SHARE_TEXT_LIMIT) text = it }, enabled = !working,
                label = { Text("Shared text") }, modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 10)
            Button(onClick = { save(ShareDestination.NOTES) }, enabled = selectable != null && !working,
                modifier = Modifier.fillMaxWidth()) { Text("Save to Nova Notes") }
            OutlinedButton(onClick = { save(ShareDestination.TASKS) }, enabled = selectable != null && !working &&
                text.length <= NOVA_SHARE_TASK_LIMIT, modifier = Modifier.fillMaxWidth()) { Text("Add to Nova Tasks") }
            if (text.length > NOVA_SHARE_TASK_LIMIT) Text("Tasks accept up to 4,096 characters.")
            OutlinedButton(onClick = { save(ShareDestination.CLIPBOARD) }, enabled = selectable != null && !working,
                modifier = Modifier.fillMaxWidth()) { Text("Save to Nova Clipboard as sensitive") }
            Text("Android Files may create an empty document before you approve writing.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = {
                if (selectable == null || !authorized() || working) return@OutlinedButton
                pickingDocument = true
                working = true
                status = null
                if (runCatching { saveFile.launch("nova-share.txt") }.isFailure) {
                    pickingDocument = false
                    working = false
                    status = "Android Files is unavailable."
                }
            }, enabled = selectable != null && !working, modifier = Modifier.fillMaxWidth()) { Text("Save as a text file") }
            OutlinedButton(onClick = {
                if (selectable == null || !authorized() || working) return@OutlinedButton
                openReview(null)
            }, enabled = selectable != null && !working, modifier = Modifier.fillMaxWidth()) { Text("Choose an app to share with") }
            status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            review?.let { pending ->
                ComposeAlertDialog(
                    onDismissRequest = ::cancelReview,
                    modifier = Modifier.testTag("nova-share-outbound-confirmation"),
                    title = { Text(if (pending.uri == null) "Confirm external share" else "Confirm document write") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (pending.uri == null)
                                "Android Share will receive this exact text. Select the recipient there; NovaOS cannot recall text after handoff."
                            else "This text will be written only to the document you selected in Android Files. The provider may keep it outside NovaOS.")
                            Text(parseNovaSharedText(text).orEmpty())
                        }
                    },
                    dismissButton = { TextButton(onClick = ::cancelReview) { Text("Cancel") } },
                    confirmButton = { TextButton(onClick = { completeReview(pending) }) {
                        Text(if (pending.uri == null) "Approve and choose recipient" else "Approve writing this text")
                    } },
                )
            }
        }
    }
}

internal fun saveNovaSharedSnippet(space: SpaceContext, title: String, text: String, canUse: () -> Boolean): Boolean {
    if (space.spaceId != "primary" || !space.current() || !canUse()) return false
    require(title.isNotBlank() && title.length <= NOVA_SHARE_TITLE_LIMIT && title.none(Char::isISOControl) &&
        parseNovaSharedText(text) == text)
    val now = Instant.now()
    val library = NovaClipboardLibrary(space)
    val before = library.read(now)
    if (!space.current() || !canUse()) return false
    val snippet = NovaSnippet(UUID.randomUUID().toString(), title, text, "", false, true, now)
    return library.save(before, before.retention, before.snippets + snippet, now) != null
}

internal fun saveNovaSharedRecord(
    space: SpaceContext, title: String, body: String, toNotes: Boolean, canUse: () -> Boolean,
): Boolean {
    if (space.spaceId != "primary" || !space.current() || !canUse()) return false
    require(title.isNotBlank() && title.length <= NOVA_SHARE_TITLE_LIMIT && title.none(Char::isISOControl) &&
        parseNovaSharedText(body) == body)
    require(toNotes || body.length <= NOVA_SHARE_TASK_LIMIT)
    val id = UUID.randomUUID().toString()
    return if (toNotes) {
        val notes = NovaNotesLibrary(space)
        val before = notes.read()
        canUse() && notes.save(before, before.notes + NovaNote(id, title, body)) != null
    } else {
        val tasks = NovaTaskLibrary(space)
        val before = tasks.read()
        canUse() && tasks.save(before, before.tasks + NovaTask(id, title, body)) != null
    }
}
