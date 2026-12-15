package uk.co.traynor.privategallery.launcher

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.messaging.MAX_NATIVE_MMS_PDU_BYTES
import uk.co.traynor.privategallery.core.messaging.NativeMmsImage
import uk.co.traynor.privategallery.core.messaging.NativeMmsImageType
import uk.co.traynor.privategallery.core.messaging.NativeSmsSim
import uk.co.traynor.privategallery.ui.novaPanel
import uk.co.traynor.privategallery.ui.novaScene

private const val MAX_PHOTOS = 8
private const val MAX_SMS_CHARACTERS = 2_000
private const val MAX_MMS_CHARACTERS = 4_096
private const val MAX_PHOTO_BYTES = MAX_NATIVE_MMS_PDU_BYTES - 32_768

internal class WhatsUpNativeDraft private constructor(
    val recipient: String,
    val message: String,
    val subscriptionId: Int,
    private val photos: List<NativeMmsImage>,
) : AutoCloseable {
    private val open = AtomicBoolean(true)
    private val photoLock = Any()
    val isMms: Boolean get() = photos.isNotEmpty()

    /** The transport owns these temporary copies and clears them after encoding. */
    val images: List<NativeMmsImage>
        get() = synchronized(photoLock) {
            check(open.get())
            photos.map { NativeMmsImage(it.type, it.bytes.copyOf()) }
        }

    fun isOpen(): Boolean = open.get()

    override fun close() {
        open.set(false)
        synchronized(photoLock) { photos.forEach { it.bytes.fill(0) } }
    }

    companion object {
        private val phoneNumber = Regex("""\+?[0-9]{3,20}""")

        fun canReview(recipient: String, message: String, subscriptionId: Int?, photoCount: Int): Boolean {
            if (subscriptionId == null || subscriptionId !in 0 until Int.MAX_VALUE ||
                !phoneNumber.matches(normalizeRecipient(recipient)) || photoCount !in 0..MAX_PHOTOS) return false
            return if (photoCount == 0) message.isNotBlank() && message.length <= MAX_SMS_CHARACTERS
            else message.length <= MAX_MMS_CHARACTERS
        }

        fun prepare(
            recipient: String,
            message: String,
            subscriptionId: Int?,
            images: List<NativeMmsImage>,
        ): WhatsUpNativeDraft? {
            if (!canReview(recipient, message, subscriptionId, images.size) ||
                images.sumOf { it.bytes.size.toLong() } > MAX_PHOTO_BYTES ||
                images.any { !it.type.matches(it.bytes) }) return null
            return WhatsUpNativeDraft(normalizeRecipient(recipient), message, checkNotNull(subscriptionId),
                images.map { NativeMmsImage(it.type, it.bytes.copyOf()) })
        }

        private fun normalizeRecipient(recipient: String): String = recipient.filterNot { it in " -()" }
    }
}

private class ComposerPhoto(val image: NativeMmsImage, val preview: Bitmap)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WhatsUpNativeComposer(
    sims: List<NativeSmsSim>,
    canSendMms: Boolean,
    canUse: () -> Boolean,
    pickedImages: List<Uri>,
    onPickImages: (() -> Unit)?,
    onSend: suspend (WhatsUpNativeDraft, stillApproved: () -> Boolean) -> String?,
    onClose: () -> Unit,
    initialRecipient: String = "",
    initialMessage: String = "",
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val currentCanUse by rememberUpdatedState(canUse)
    val currentSims by rememberUpdatedState(sims)
    val currentCanSendMms by rememberUpdatedState(canSendMms)
    val screenOpen = remember { AtomicBoolean(true) }
    var recipient by remember { mutableStateOf(initialRecipient.take(40)) }
    var message by remember { mutableStateOf(initialMessage.take(MAX_SMS_CHARACTERS)) }
    var simId by remember { mutableStateOf(sims.singleOrNull()?.subscriptionId) }
    var photos by remember { mutableStateOf(emptyList<ComposerPhoto>()) }
    var draft by remember { mutableStateOf<WhatsUpNativeDraft?>(null) }
    var loadingPhotos by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun cancelReview() {
        draft?.close()
        draft = null
    }

    fun leave() {
        screenOpen.set(false)
        cancelReview()
        onClose()
    }

    fun back() {
        if (!sending) {
            if (draft == null) leave() else cancelReview()
        }
    }

    BackHandler(onBack = ::back)
    DisposableEffect(Unit) {
        onDispose {
            screenOpen.set(false)
            draft?.close()
            photos.forEach { it.image.bytes.fill(0) }
        }
    }

    LaunchedEffect(pickedImages, canSendMms) {
        cancelReview()
        photos.forEach { it.image.bytes.fill(0) }
        photos = emptyList()
        if (pickedImages.isEmpty() || !canSendMms || !currentCanUse()) return@LaunchedEffect

        loadingPhotos = true
        problem = null
        val loaded = mutableListOf<ComposerPhoto>()
        var taken = false
        try {
            withContext(Dispatchers.IO) {
                require(pickedImages.size <= MAX_PHOTOS && pickedImages.distinct().size == pickedImages.size)
                var remaining = MAX_PHOTO_BYTES
                for (uri in pickedImages) {
                    val photo = readComposerPhoto(context.contentResolver, uri, remaining)
                    loaded.add(photo)
                    remaining -= photo.image.bytes.size
                }
            }
            if (screenOpen.get() && currentCanUse() && currentCanSendMms) {
                photos = loaded.toList()
                taken = true
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            problem = "Choose up to eight JPEG, PNG or GIF images within the MMS size limit."
        } finally {
            if (!taken) loaded.forEach { it.image.bytes.fill(0) }
            loadingPhotos = false
        }
    }

    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize(), color = colors.surface, contentColor = colors.onSurface) {
        Column(Modifier.fillMaxSize().novaScene().imePadding().verticalScroll(rememberScrollState()).padding(16.dp)
            .testTag("whats-up-native-composer"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val reviewed = draft
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = ::back, enabled = !sending) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back from native composer")
                }
                Text(if (reviewed == null) "New message" else if (reviewed.isMms) "Review MMS" else "Review SMS",
                    style = MaterialTheme.typography.titleLarge)
            }

            if (reviewed == null) {
                OutlinedTextField(recipient, { recipient = it.take(40); problem = null },
                    label = { Text("Recipient number") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth().testTag("native-compose-recipient"))
                val messageLimit = if (photos.isEmpty()) MAX_SMS_CHARACTERS else MAX_MMS_CHARACTERS
                OutlinedTextField(message, {
                    if (it.length <= messageLimit || it.length < message.length) {
                        message = it
                        problem = null
                    }
                }, label = { Text("Message") }, minLines = 3, maxLines = 8,
                    supportingText = { Text("${message.length} / $messageLimit") },
                    isError = message.length > messageLimit,
                    modifier = Modifier.fillMaxWidth().testTag("native-compose-message"))
                Text("Sending SIM", style = MaterialTheme.typography.titleMedium)
                if (sims.isEmpty()) Text("No active SIM is available.", color = colors.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (sim in sims) {
                        FilterChip(selected = simId == sim.subscriptionId, onClick = {
                            if (screenOpen.get() && currentCanUse()) {
                                simId = sim.subscriptionId
                                problem = null
                            }
                        }, label = { Text("SIM ${sim.slotIndex + 1} · ${sim.label}") },
                            modifier = Modifier.testTag("native-compose-sim-${sim.subscriptionId}"))
                    }
                }
                if (canSendMms && onPickImages != null) {
                    OutlinedButton(onClick = {
                        if (screenOpen.get() && currentCanUse()) onPickImages()
                    }, enabled = !loadingPhotos) { Text("Choose photos") }
                }
                if (loadingPhotos) LinearProgressIndicator(Modifier.fillMaxWidth())
                PhotoPreviews(photos) { photo ->
                    photo.image.bytes.fill(0)
                    photos = photos - photo
                    problem = null
                }
                Button(onClick = {
                    if (screenOpen.get() && currentCanUse() &&
                        currentSims.any { it.subscriptionId == simId } &&
                        (photos.isEmpty() || currentCanSendMms)) {
                        draft = WhatsUpNativeDraft.prepare(recipient, message, simId, photos.map { it.image })
                        problem = if (draft == null) "Check the number, message and photos." else null
                        if (draft != null) focus.clearFocus()
                    }
                }, enabled = !loadingPhotos && sims.any { it.subscriptionId == simId } &&
                    WhatsUpNativeDraft.canReview(recipient, message, simId, photos.size)) {
                    Text("Review message")
                }
            } else {
                val selectedSim = sims.firstOrNull { it.subscriptionId == reviewed.subscriptionId }
                val shape = RoundedCornerShape(24.dp)
                Surface(shape = shape, color = colors.surfaceContainer, contentColor = colors.onSurface) {
                    Column(Modifier.fillMaxWidth().novaPanel(base = colors.surfaceContainer, shape = shape).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("To ${reviewed.recipient}", style = MaterialTheme.typography.titleMedium)
                        Text(selectedSim?.let { "SIM ${it.slotIndex + 1} · ${it.label}" } ?: "The selected SIM is unavailable.",
                            color = colors.onSurfaceVariant)
                        if (reviewed.message.isNotBlank()) Text(reviewed.message, modifier = Modifier.testTag("native-compose-reviewed-message"))
                        PhotoPreviews(photos)
                        Text("Your carrier may charge for this ${if (reviewed.isMms) "MMS" else "SMS"}.",
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
                val approved = {
                    screenOpen.get() && reviewed.isOpen() && currentCanUse() &&
                        currentSims.any { it.subscriptionId == reviewed.subscriptionId } &&
                        (!reviewed.isMms || currentCanSendMms)
                }
                Button(enabled = !sending && selectedSim != null && (!reviewed.isMms || canSendMms),
                    onClick = {
                        if (!sending && approved()) {
                            sending = true
                            problem = null
                            scope.launch {
                                try {
                                    if (!approved()) return@launch
                                    val error = onSend(reviewed, approved)
                                    if (error == null) leave() else {
                                        cancelReview()
                                        problem = error
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    cancelReview()
                                    problem = "Check your messages before trying to send again."
                                } finally { sending = false }
                            }
                        }
                    }, modifier = Modifier.testTag("native-compose-send")) {
                    Text(if (reviewed.isMms) "Send MMS" else "Send SMS")
                }
                TextButton(onClick = ::cancelReview, enabled = !sending) { Text("Edit message") }
            }
            problem?.let { Text(it, color = colors.error) }
        }
    }
}

@Composable
private fun PhotoPreviews(photos: List<ComposerPhoto>, remove: ((ComposerPhoto) -> Unit)? = null) {
    if (photos.isEmpty()) return
    Text("Photos", style = MaterialTheme.typography.titleMedium)
    for ((index, photo) in photos.withIndex()) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(photo.preview.asImageBitmap(), "Photo ${index + 1} preview", Modifier.size(58.dp))
            Column(Modifier.weight(1f)) {
                Text("Photo ${index + 1} · ${photo.image.type.name}")
                Text("${(photo.image.bytes.size + 1023) / 1024} KB", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
            if (remove != null) TextButton(onClick = { remove(photo) }) { Text("Remove") }
        }
    }
}

private suspend fun readComposerPhoto(resolver: ContentResolver, uri: Uri, remaining: Int): ComposerPhoto {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT && remaining > 0)
    val type = NativeMmsImageType.entries.firstOrNull { it.mimeType.equals(resolver.getType(uri), ignoreCase = true) }
        ?: error("Unavailable image type")
    val bytes = checkNotNull(resolver.openInputStream(uri)).use { readBoundedPhoto(it, remaining) }
    try {
        require(type.matches(bytes))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth in 1..32_768 && bounds.outHeight in 1..32_768)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 256) sample *= 2
        val preview = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }))
        return ComposerPhoto(NativeMmsImage(type, bytes), preview)
    } catch (failure: Exception) {
        bytes.fill(0)
        throw failure
    }
}

private suspend fun readBoundedPhoto(stream: InputStream, maximum: Int): ByteArray {
    val buffer = ByteArray(maximum + 1)
    try {
        var total = 0
        while (total < buffer.size) {
            currentCoroutineContext().ensureActive()
            val count = stream.read(buffer, total, minOf(8_192, buffer.size - total))
            if (count < 0) break
            check(count > 0)
            total += count
        }
        require(total in 1..maximum)
        return buffer.copyOf(total)
    } finally { buffer.fill(0) }
}
