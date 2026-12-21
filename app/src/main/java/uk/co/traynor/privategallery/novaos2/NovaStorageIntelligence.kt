package uk.co.traynor.privategallery.novaos2

import androidx.compose.material.icons.filled.Storage
import android.app.DownloadManager
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import java.security.MessageDigest
import java.util.HexFormat
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.home2.NovaFile
import uk.co.traynor.privategallery.home2.NovaFilesAccess
import uk.co.traynor.privategallery.home2.NovaFilesSelection
import uk.co.traynor.privategallery.ui.novaPanel

private const val MIB = 1_048_576L
private const val SCAN_ENTRIES = 2_000
private const val MAX_DEPTH = 12
private const val MAX_COMPARE_BYTES = 128 * MIB
private const val OLD_ARCHIVE_MS = 30 * 24 * 60 * 60 * 1_000L
private const val LOCAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
private val excludedFolders = setOf("android", "termux", ".termux", "hidden vault", "hiddenvault", "novaos", "privategallery")

private data class LocalStorageReport(
    val tree: Uri,
    val selectionRevision: Long?,
    val folder: String,
    val count: Int,
    val categories: Map<String, Long>,
    val recommendations: List<StorageRecommendation>,
    val listingLimited: Boolean,
    val duplicateLimited: Boolean,
)

private data class StorageRecommendation(
    val file: NovaFile, val directory: String, val reasons: List<StorageFinding>, val counterpart: StorageEntry?,
)
private data class StorageEntry(val file: NovaFile, val directory: String)
private data class StorageDirectory(val file: NovaFile, val path: String, val depth: Int)
private data class StorageCapacity(val total: Long, val used: Long, val available: Long)

private fun NovaFile.category(): String = when {
    mimeType.startsWith("image/") -> "Images"
    mimeType.startsWith("video/") -> "Videos"
    mimeType.startsWith("audio/") -> "Audio"
    name.endsWith(".apk", true) || name.endsWith(".zip", true) -> "APK and ZIP archives"
    else -> "Documents and other files"
}

private fun NovaFile.scanAllowed(): Boolean =
    name.lowercase() !in excludedFolders && !name.startsWith('.') &&
        !(bytes != null && (bytes < 0 || bytes > Long.MAX_VALUE / SCAN_ENTRIES)) &&
        !supports(Document.FLAG_VIRTUAL_DOCUMENT)

private fun localTree(uri: Uri): Boolean {
    if (uri.authority != LOCAL_STORAGE_AUTHORITY || !DocumentsContract.isTreeUri(uri)) return false
    val path = DocumentsContract.getTreeDocumentId(uri).substringAfter(':', "")
    return path.isNotBlank() && path.split('/').none { it.lowercase() in excludedFolders || it.startsWith('.') }
}

private fun digestDocument(
    resolver: ContentResolver,
    uri: Uri,
    expectedBytes: Long,
    allowed: () -> Boolean,
): String? {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(32 * 1024)
    try {
        val input = resolver.openInputStream(uri) ?: return null
        var readBytes = 0L
        input.use {
            while (true) {
                check(allowed())
                val count = it.read(buffer, 0, minOf(buffer.size.toLong(), expectedBytes - readBytes + 1).toInt())
                check(allowed())
                if (count < 0) break
                if (count == 0 || readBytes + count > expectedBytes) return null
                readBytes += count
                digest.update(buffer, 0, count)
            }
        }
        return if (readBytes == expectedBytes) HexFormat.of().formatHex(digest.digest()) else null
    } finally {
        buffer.fill(0)
    }
}

private fun scanLocalStorage(
    resolver: ContentResolver,
    tree: Uri,
    selectionRevision: Long?,
    allowed: () -> Boolean,
    now: Long,
): LocalStorageReport {
    require(localTree(tree))
    val access = NovaFilesAccess(resolver, tree, allowed)
    val root = access.root()
    val queue = ArrayDeque<StorageDirectory>()
    queue.add(StorageDirectory(root, root.name, 0))
    val visited = mutableSetOf(root.id)
    val files = mutableListOf<StorageEntry>()
    var remaining = SCAN_ENTRIES
    var listingLimited = false
    while (queue.isNotEmpty() && remaining > 0) {
        check(allowed())
        val folder = queue.removeFirst()
        val children = access.children(folder.file, remaining + 1)
        if (children.size > remaining) listingLimited = true
        children.take(remaining).forEach { file ->
            if (!visited.add(file.id) || !file.scanAllowed()) return@forEach
            if (!file.directory) files += StorageEntry(file, folder.path)
            else if (folder.depth == MAX_DEPTH) listingLimited = true
            else queue.add(StorageDirectory(file, "${folder.path}/${file.name}", folder.depth + 1))
        }
        remaining -= children.size
    }
    listingLimited = listingLimited || queue.isNotEmpty()

    val duplicates = mutableMapOf<String, StorageEntry>()
    var hashBudget = MAX_COMPARE_BYTES
    var duplicateLimited = false
    files.filter { (it.file.bytes ?: 0) > 0 }
        .groupBy { it.file.bytes }.filterValues { it.size > 1 }.forEach { (size, group) ->
            val length = checkNotNull(size)
            val hashes = mutableMapOf<String, StorageEntry>()
            group.sortedWith(compareBy({ it.directory }, { it.file.name }, { it.file.id })).forEach compare@{ entry ->
                check(allowed())
                if (length > hashBudget) {
                    duplicateLimited = true
                    return@compare
                }
                hashBudget -= length
                val hash = try {
                    digestDocument(resolver, access.authorizedFileUri(entry.file), length, allowed)?.also {
                        access.authorizedFileUri(entry.file) // Reject metadata changes across the digest read.
                    }
                } catch (_: java.io.IOException) {
                    null
                }
                if (hash == null) {
                    duplicateLimited = true
                    return@compare
                }
                val keeper = hashes[hash]
                if (keeper == null) {
                    hashes[hash] = entry
                    return@compare
                }
                // A hash is only a shortlist. Budget the second read of both documents.
                if (length > hashBudget / 2) {
                    duplicateLimited = true
                    return@compare
                }
                hashBudget -= length * 2
                val equal = try {
                    val first = access.authorizedFileUri(keeper.file)
                    val second = access.authorizedFileUri(entry.file)
                    resolver.openInputStream(first)?.use { left ->
                        resolver.openInputStream(second)?.use { right ->
                            StorageByteCheck.equal(left, right, length) { allowed() }
                        }
                    } == true && run {
                        access.authorizedFileUri(keeper.file)
                        access.authorizedFileUri(entry.file)
                        true
                    }
                } catch (_: java.io.IOException) {
                    false
                }
                if (equal) duplicates[entry.file.id] = keeper
                else duplicateLimited = true
            }
        }
    check(allowed())
    val recommendations = files.mapNotNull { (file, directory) ->
        val reasons = buildList {
            if (file.id in duplicates) add(StorageFinding.DUPLICATE)
            if ((file.bytes ?: 0L) >= 100 * MIB) add(StorageFinding.LARGE)
            if ((file.name.endsWith(".apk", true) || file.name.endsWith(".zip", true)) &&
                (file.modified ?: Long.MAX_VALUE) in 1 until now - OLD_ARCHIVE_MS
            ) add(StorageFinding.ARCHIVE)
            if (file.category() in setOf("Images", "Videos", "Audio") &&
                directory.split('/').any { it.equals("Download", ignoreCase = true) || it.equals("Downloads", ignoreCase = true) }
            ) add(StorageFinding.MEDIA)
        }
        if (reasons.isEmpty()) null else StorageRecommendation(file, directory, reasons, duplicates[file.id])
    }.sortedByDescending { it.file.bytes ?: 0L }
    val categories = files.groupBy { it.file.category() }.mapValues { (_, entries) -> entries.sumOf { it.file.bytes ?: 0L } }
    return LocalStorageReport(tree, selectionRevision, root.name, files.size, categories, recommendations, listingLimited, duplicateLimited)
}

@Composable
internal fun NovaStorageIntelligence(
    space: SpaceContext, onBack: () -> Unit, canUse: () -> Boolean, onReviewApps: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ownerLifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycle by ownerLifecycle.currentStateAsState()
    val currentUse by rememberUpdatedState(canUse)
    val active = lifecycle.isAtLeast(Lifecycle.State.RESUMED) && space.spaceId == "primary" && currentUse() && space.current()
    val epoch = remember(space) { AtomicLong() }
    var reviewJob by remember(space) { mutableStateOf<Job?>(null) }
    var capacity by remember { mutableStateOf<StorageCapacity?>(null) }
    var report by remember { mutableStateOf<LocalStorageReport?>(null) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var storageQuestion by remember { mutableStateOf("") }
    var storageAnswer by remember { mutableStateOf<String?>(null) }
    var cloudAdvice by remember { mutableStateOf<String?>(null) }
    fun format(bytes: Long) = Formatter.formatFileSize(context, bytes)
    fun foreground(): Boolean = ownerLifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
        space.spaceId == "primary" && currentUse() && space.current()
    fun hasGrant(tree: Uri): Boolean = context.contentResolver.persistedUriPermissions.any {
        it.uri == tree && it.isReadPermission
    }
    fun retireReview() {
        epoch.incrementAndGet()
        reviewJob?.cancel()
        reviewJob = null
        busy = false
        report = null
        selected = emptySet()
        storageQuestion = ""
        storageAnswer = null
        cloudAdvice = null
        message = null
    }
    DisposableEffect(ownerLifecycle, space) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) retireReview()
        }
        ownerLifecycle.addObserver(observer)
        onDispose {
            ownerLifecycle.removeObserver(observer)
            retireReview()
        }
    }
    // A revoke while a report is showing retires all its derived state; never auto-rescan.
    LaunchedEffect(active, report) {
        val observed = report ?: return@LaunchedEffect
        while (active) {
            val current = withContext(Dispatchers.IO) {
                runCatching {
                    if (!foreground() || !hasGrant(observed.tree)) false else {
                        val choice = NovaFilesSelection(space).read()
                        choice.tree == observed.tree && choice.revision == observed.selectionRevision
                    }
                }.getOrDefault(false)
            }
            if (!current) { retireReview(); break }
            delay(1_000)
        }
    }
    LaunchedEffect(active) {
        if (active) capacity = withContext(Dispatchers.IO) {
            runCatching {
                val stats = StatFs(Environment.getDataDirectory().path)
                StorageCapacity(stats.totalBytes, stats.totalBytes - stats.freeBytes, stats.availableBytes)
            }.getOrNull()
        } else {
            capacity = null
            retireReview()
        }
    }
    NovaUtilityWorkspaceSurface("Nova Storage Intelligence", active, onBack) {
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item {
                NovaSystemOverview("Storage at a glance", "Review device capacity and permitted local files.",
                    androidx.compose.material.icons.Icons.Default.Storage)
                NovaSystemSection("Device storage") {
                    capacity?.takeIf { active }?.let {
                        NovaSystemMetricBar("Storage used", "${format(it.used)} of ${format(it.total)}",
                            it.used, it.total)
                        Text("${format(it.available)} available to apps", style = MaterialTheme.typography.bodyMedium)
                    } ?: Text("Storage totals unavailable.")
                    OutlinedButton(enabled = active, onClick = {
                        if (!foreground()) return@OutlinedButton
                        message = if (runCatching {
                            context.startActivity(Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
                        }.isSuccess) null else "Android storage settings could not be opened."
                    }) { Text("Open Android storage settings") }
                    OutlinedButton(enabled = active && !busy, onClick = { if (foreground()) onReviewApps() },
                        modifier = Modifier.testTag("storage-review-apps")) { Text("Review app usage") }
                }
            }
            if (active) item {
                NovaSystemSection("Ask Nova about storage") {
                    Text("Answers use this device’s totals and your current folder review. Questions stay on this device.")
                    OutlinedTextField(
                        value = storageQuestion,
                        onValueChange = { storageQuestion = it.take(240); storageAnswer = null; cloudAdvice = null },
                        modifier = Modifier.fillMaxWidth().testTag("storage-question"),
                        label = { Text("Storage question") },
                        singleLine = true,
                    )
                    OutlinedButton(enabled = storageQuestion.isNotBlank() && !busy, onClick = {
                        if (!foreground()) return@OutlinedButton
                        if (report?.let { !hasGrant(it.tree) } == true) { retireReview(); return@OutlinedButton }
                        val topic = storageAdviceTopic(storageQuestion)
                        val recommendations = report?.recommendations.orEmpty()
                        val selectedBytes = recommendations.filter { it.file.id in selected }.sumOf { it.file.bytes ?: 0L }
                        val snapshot = StorageAdviceSnapshot(
                            total = capacity?.total,
                            used = capacity?.used,
                            available = capacity?.available,
                            reviewed = report?.count,
                            findings = recommendations.flatMap { it.reasons }.groupingBy { it }.eachCount(),
                            selected = selected.size,
                            selectedBytes = selectedBytes,
                            scanLimited = report?.let { it.listingLimited || it.duplicateLimited } == true,
                        )
                        storageAnswer = topic?.let { storageLocalAdvice(it, snapshot, ::format) }
                            ?: "Ask about free space, duplicates, old APK or ZIP files, downloads, cache, unused apps or cleanup."
                        cloudAdvice = topic?.let { storageCloudPrompt(it, snapshot) }
                    }) { Text("Ask locally") }
                    storageAnswer?.let { Text(it) }
                    cloudAdvice?.let { StorageCloudAdvice(it) { foreground() && (report?.let { hasGrant(it.tree) } != false) } }
                }
            }
            item {
                NovaSystemSection("Local file review") {
                    Text("Scan a local folder already granted in Nova Files. Private app folders, cloud providers and protected NovaOS data are outside this review.")
                    Button(enabled = active && !busy, onClick = {
                        if (!foreground()) return@Button
                        busy = true
                        selected = emptySet()
                        report = null
                        message = null
                        storageAnswer = null
                        cloudAdvice = null
                        val ticket = epoch.incrementAndGet()
                        reviewJob = scope.launch {
                            fun permitted(): Boolean = epoch.get() == ticket && foreground()
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    check(permitted())
                                    val selection = NovaFilesSelection(space).read()
                                    selection.tree?.takeIf(::localTree)?.let { tree ->
                                        val result = scanLocalStorage(context.contentResolver, tree, selection.revision,
                                            { permitted() && hasGrant(tree) }, System.currentTimeMillis())
                                        check(permitted() && hasGrant(tree))
                                        val latest = NovaFilesSelection(space).read()
                                        check(latest.tree == tree && latest.revision == selection.revision)
                                        result
                                    }
                                }
                                if (permitted() && (result == null || hasGrant(result.tree))) {
                                    report = result
                                    if (result == null) message = "Choose a local folder in Nova Files first."
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                if (permitted()) message = "This folder could not be reviewed. Check its access in Nova Files."
                            } finally {
                                if (epoch.get() == ticket) { busy = false; reviewJob = null }
                            }
                        }
                    }) { Text(if (busy) "Reviewing folder…" else "Review Nova Files folder") }
                    if (active && (busy || report != null)) OutlinedButton(onClick = { retireReview() },
                        modifier = Modifier.testTag("storage-retire-review")) { Text(if (busy) "Cancel review" else "Clear folder review") }
                    if (active) message?.let { Text(it) }
                    report?.takeIf { active }?.let { result ->
                        Text("${result.folder} · ${result.count} files reviewed")
                        result.categories.forEach { (category, bytes) -> Text("$category · ${format(bytes)}") }
                        if (result.listingLimited) Text("The folder review reached its size or depth limit.")
                        if (result.duplicateLimited) Text("Some files with matching sizes could not be compared in this scan.")
                        if (result.recommendations.isEmpty()) Text("No matching cleanup suggestions in this scan.")
                        val selectedBytes = result.recommendations.filter { it.file.id in selected }.sumOf { it.file.bytes ?: 0L }
                        if (selected.isNotEmpty()) Text("${selected.size} selected · up to ${format(selectedBytes)} recoverable")
                        Text("Byte matches reflect this scan, not future file changes. Keep one usable copy of each match and recheck before removing anything. Selections never remove files.")
                        OutlinedButton(enabled = active, onClick = {
                            if (!foreground()) return@OutlinedButton
                            runCatching { context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }
                                .onFailure { message = "Android Downloads could not be opened." }
                        }) { Text("Open Android Downloads") }
                    }
                }
            }
            if (active) items(report?.recommendations.orEmpty(), key = { it.file.id }) { entry ->
                val shape = RoundedCornerShape(18.dp)
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = shape) {
                    Row(Modifier.fillMaxWidth().novaPanel(shape = shape).padding(vertical = 6.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = entry.file.id in selected,
                            onCheckedChange = { checked ->
                                if (!foreground() || report?.let { hasGrant(it.tree) } != true) {
                                    retireReview()
                                    return@Checkbox
                                }
                                selected = if (checked) selected + entry.file.id else selected - entry.file.id
                                storageAnswer = null
                                cloudAdvice = null
                            },
                        )
                        Column {
                            Text(entry.file.name, style = MaterialTheme.typography.titleMedium)
                            Text(entry.directory + (entry.file.bytes?.let { " · ${format(it)}" } ?: ""))
                            Text(entry.reasons.joinToString(" · ") { it.label }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            entry.counterpart?.let { keeper ->
                                Text("Matching copy to keep: ${keeper.directory}/${keeper.file.name}",
                                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("storage-duplicate-counterpart"))
                            }
                        }
                    }
                }
            }
        }
    }
}
