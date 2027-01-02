package uk.co.traynor.privategallery.home2

import uk.co.traynor.privategallery.core.home2.NovaCoreApp

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.security.MessageDigest
import java.util.HexFormat

private const val MAX_APK_BYTES = 256L * 1024 * 1024

private data class FirstPartyApp(val id: String, val name: String, val description: String)

private val firstPartyApps = listOf(
    FirstPartyApp("novaos", "NovaOS", "Private workspace, Guardian and Sanctuary."),
    FirstPartyApp("shift-tracker", "Shift Tracker", "Shift, delivery and fuel records."),
    FirstPartyApp("gig-tracker", "Gig Tracker", "Track your gig work in one place."),
)

private fun releases(context: Context): Map<String, NovaStoreRelease> {
    val catalogue = context.assets.open("nova-first-party-releases.json").bufferedReader().use { JSONObject(it.readText()) }
    return firstPartyApps.mapNotNull { app ->
        val row = catalogue.optJSONObject(app.id) ?: return@mapNotNull null
        val entry = NovaStoreRelease(
            packageName = row.getString("package"),
            versionCode = row.getLong("versionCode"),
            versionName = row.get("versionName") as String,
            certificate = row.getString("certificateSha256"),
            sha256 = row.getString("apkSha256"),
            url = row.getString("url"),
        )
        if (app.id == "novaos") require(entry.packageName == NOVA_PACKAGE && entry.certificate == NOVA_CERTIFICATE)
        app.id to entry
    }.toMap()
}

private fun PackageManager.installed(packageName: String): PackageInfo? = try {
    getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
} catch (_: PackageManager.NameNotFoundException) {
    null
}

internal fun PackageInfo.signers(): List<String> = signingInfo?.apkContentsSigners.orEmpty().map {
    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray()))
}

/** Same identity and lock for transfer and restart inspection. */
internal fun openNovaUpdatePartial(context: Context, release: NovaStoreRelease, expectedSize: Long):
    uk.co.traynor.privategallery.core.update.UpdatePartialFile? {
    if (release.packageName != NOVA_PACKAGE || expectedSize !in 1..MAX_APK_BYTES) return null
    val directory = File(context.cacheDir, "updates")
    val staging = File(directory, "pending")
    check(!Files.isSymbolicLink(directory.toPath()) && !Files.isSymbolicLink(staging.toPath()))
    val identity = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
        listOf(release.packageName, release.versionName, release.versionCode.toString(), release.certificate,
            release.sha256, release.url, expectedSize.toString()).joinToString("\u0000").toByteArray(Charsets.UTF_8)))
    return uk.co.traynor.privategallery.core.update.UpdatePartialFile.open(File(staging, "resumable"), identity, expectedSize)
}

internal fun discardNovaUpdatePartial(context: Context) {
    val directory = File(context.cacheDir, "updates")
    val staging = File(directory, "pending")
    check(!Files.isSymbolicLink(directory.toPath()) && !Files.isSymbolicLink(staging.toPath()))
    uk.co.traynor.privategallery.core.update.UpdatePartialFile.discardSlot(File(staging, "resumable"))
}

/** Shared package policy for a newly downloaded archive and a fully rehashed
 * restart candidate. Digest validation is mandatory before either caller. */
private fun verifyNovaArchive(context: Context, release: NovaStoreRelease, output: File) {
    val manager = context.packageManager
    val candidate = checkNotNull(manager.getPackageArchiveInfo(output.path,
        PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())))
    val app = checkNotNull(candidate.applicationInfo)
    check(uk.co.traynor.privategallery.core.update.UpdateInstallPolicy.acceptsAndroid17(app.minSdkVersion,app.targetSdkVersion))
    check(app.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0)
    val installed = manager.installed(release.packageName)
    check(installed == null || installed.signers() == listOf(release.certificate))
    check(release.accepts(
        candidate.packageName, candidate.longVersionCode, candidate.versionName,
        candidate.signers(), installed?.longVersionCode,
    ))
}

internal fun restoreVerifiedNovaApk(context: Context, release: NovaStoreRelease, candidateName: String,
    expectedSize: Long?, cancelled: () -> Boolean): File {
    check(context.packageName == NOVA_PACKAGE && release.packageName == NOVA_PACKAGE &&
        release.certificate == NOVA_CERTIFICATE)
    val file = uk.co.traynor.privategallery.core.update.UpdateReadyCandidate.rehash(
        File(context.cacheDir, "updates"), candidateName, expectedSize ?: -1, release.sha256, cancelled)
    if (cancelled()) throw java.io.InterruptedIOException("Verification interrupted")
    verifyNovaArchive(context, release, file)
    if (cancelled()) throw java.io.InterruptedIOException("Verification interrupted")
    return file
}

internal fun discardNovaReadyCandidate(context: Context, candidateName: String) {
    check(context.packageName == NOVA_PACKAGE)
    uk.co.traynor.privategallery.core.update.UpdateReadyCandidate.discard(File(context.cacheDir, "updates"), candidateName)
}

internal fun downloadVerifiedNovaApk(context: Context, release: NovaStoreRelease,
    onProgress: (Long, Long) -> Unit = { _, _ -> },
    cancelled: () -> Boolean = { false },
    onVerifying: () -> Unit = {},
    expectedSize: Long? = null,
    downloadNetwork: android.net.Network? = null,
    resumePartial: Boolean = false,
    discardPartial: () -> Boolean = { false },
    onTransferStart: (Long) -> Unit = {},
    onRetainedPrefix: (Long) -> Unit = {},
    onWillPromote: (File) -> Unit = {},
    onConnectionChanged: (HttpURLConnection?) -> Unit = {},
): File {
    val directory = File(context.cacheDir, "updates").apply { mkdirs() }
    val staging = File(directory, "pending").apply { mkdirs() }
    val partial = if (resumePartial && expectedSize != null)
        openNovaUpdatePartial(context, release, expectedSize) else null
    val output = partial?.file() ?: File.createTempFile("nova-store-", ".apk", staging)
    try {
        var target = URI(release.url)
        val digest = MessageDigest.getInstance("SHA-256")
        var finished = false
        repeat(4) {
            if (finished) return@repeat
            if (cancelled()) throw java.io.InterruptedIOException("Download cancelled")
            check(trustedNovaReleaseUrl(target.toString(), initial = false))
            val connection = (downloadNetwork?.openConnection(target.toURL()) ?: target.toURL().openConnection()) as HttpURLConnection
            try {
                onConnectionChanged(connection)
                if (cancelled()) throw java.io.InterruptedIOException("Download cancelled")
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 15_000
                connection.readTimeout = 30_000
                val offset = partial?.offset() ?: 0L
                val validator = partial?.validator()
                if (partial != null) connection.setRequestProperty("Accept-Encoding", "identity")
                if (offset > 0) {
                    connection.setRequestProperty("Range", "bytes=$offset-")
                    connection.setRequestProperty("If-Range", checkNotNull(validator))
                }
                val status = connection.responseCode
                when (status) {
                    301, 302, 303, 307, 308 -> target = target.resolve(checkNotNull(connection.getHeaderField("Location")))
                    200, 206 -> {
                        val declaredBytes = connection.contentLengthLong
                        val expectedBytes = expectedSize ?: declaredBytes
                        val prefix = if (status == 206) {
                            check(partial != null && uk.co.traynor.privategallery.core.update.UpdatePartialFile.acceptsRange(
                                offset, expectedBytes, validator, connection.getHeaderField("ETag"),
                                connection.getHeaderField("Content-Range"), declaredBytes)) { "Invalid update range" }
                            offset
                        } else {
                            check(expectedSize == null || declaredBytes <= 0 || expectedSize == declaredBytes) { "Update size mismatch" }
                            partial?.beginFull(connection.getHeaderField("ETag"))
                            0L
                        }
                        if (partial != null) check(connection.contentEncoding == null ||
                            connection.contentEncoding.equals("identity", ignoreCase = true)) { "Unsupported update encoding" }
                        uk.co.traynor.privategallery.core.update.UpdateStoragePolicy.requireSpace(
                            if (expectedBytes > 0) expectedBytes - prefix else expectedBytes, directory.usableSpace, MAX_APK_BYTES)
                        if (prefix > 0) {
                            // Rehash every byte of retained prefix, not a saved digest or READY flag.
                            check(output.length() == prefix)
                            output.inputStream().use { input ->
                                val buffer = ByteArray(64 * 1024)
                                var remaining = prefix
                                try {
                                    while (remaining > 0) {
                                        if (cancelled()) throw java.io.InterruptedIOException("Download cancelled")
                                        val n = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                                        check(n > 0) { "Incomplete retained prefix" }
                                        digest.update(buffer, 0, n)
                                        remaining -= n.toLong()
                                    }
                                } finally { buffer.fill(0) }
                            }
                        }
                        onTransferStart(prefix)
                        connection.inputStream.use { input ->
                            java.io.FileOutputStream(output, prefix > 0).use { destination ->
                                try {
                                    uk.co.traynor.privategallery.core.update.VerifiedUpdateTransfer.copy(
                                        input, destination, expectedBytes, MAX_APK_BYTES, digest, cancelled, onProgress,
                                        initialBytes = prefix, resumeEligible = partial != null)
                                } finally { destination.fd.sync() }
                            }
                        }
                        finished = true
                    }
                    else -> error("Release download failed")
                }
            } finally {
                onConnectionChanged(null)
                connection.disconnect()
            }
        }
        if (cancelled()) throw java.io.InterruptedIOException("Download cancelled")
        onVerifying()
        check(finished && HexFormat.of().formatHex(digest.digest()) == release.sha256)
        verifyNovaArchive(context, release, output)
        if (cancelled()) throw java.io.InterruptedIOException("Download cancelled")
        val updaterCandidate = resumePartial && release.packageName == NOVA_PACKAGE && context.packageName == NOVA_PACKAGE
        val verified = if (updaterCandidate)
            uk.co.traynor.privategallery.core.update.UpdateReadyCandidate.create(directory)
        else if (partial == null) File(directory, output.name)
            else File.createTempFile("nova-store-", ".apk", directory)
        try {
            // Commit only a recovery basename before the atomic final promotion.
            // A restart between these operations must still rehash and verify.
            if (updaterCandidate) onWillPromote(verified)
            if (cancelled()) throw java.io.InterruptedIOException("Download cancelled")
            if (partial == null && !updaterCandidate) Files.move(output.toPath(), verified.toPath())
            else {
                Files.move(output.toPath(), verified.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE)
                partial?.discard()
            }
            return verified
        } catch (failure: Exception) {
            verified.delete()
            throw failure
        }
    } catch (error: Exception) {
        if (partial == null) output.delete()
        else if (error is java.io.IOException && !discardPartial()) {
            val retained = if (partial.retainIncomplete()) partial.offset() else 0L
            onRetainedPrefix(retained)
        }
        else partial.discard()
        throw error
    } finally {
        partial?.close()
    }
}

@Composable
internal fun NovaFirstPartyStore(onBack: () -> Unit, onOpenWorkspace: (() -> Unit)?, onOpenCoreApp: ((String) -> Unit)? = null) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    var catalogue by remember { mutableStateOf<Map<String, NovaStoreRelease>?>(null) }
    var installed by remember { mutableStateOf<Map<String, PackageInfo>>(emptyMap()) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<FirstPartyApp?>(null) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var refresh by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(appContext, refresh) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val available = releases(appContext)
                val packages = available.values.map { it.packageName } + listOf(NOVA_PACKAGE, appContext.packageName)
                available to packages.distinct().mapNotNull { name ->
                    appContext.packageManager.installed(name)?.let { name to it }
                }.toMap()
            }
        }
        result.onSuccess { (available, packages) -> catalogue = available; installed = packages }
            .onFailure { catalogue = emptyMap(); installed = emptyMap(); status = "The release catalogue could not be verified." }
    }
    fun storeAllowed() = runCatching {
        SanctuaryStore.get(appContext).refresh()?.allowsNovaApp("store") != false
    }.getOrDefault(false)
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("nova-first-party-store")) {
            PreviewHeader("Nova Store", "First-party Android apps", onBack)
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (catalogue == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                status?.let { message -> item { Text(message) } }
                if (onOpenCoreApp != null) {
                    item { Text("Built into NovaOS", style = MaterialTheme.typography.titleMedium) }
                    items(NovaCoreApp.entries, key = { "workspace:" + it.storageId }) { app ->
                        ElevatedCard(onClick = { onOpenCoreApp(app.route) }, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                AppIcon(LaunchApp(app.route, app.label, app.symbol), 48.dp)
                                Column {
                                    Text(app.label, style = MaterialTheme.typography.titleMedium)
                                    Text("Open in Nova Space", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
                items(firstPartyApps, key = { it.id }) { app ->
                    val release = catalogue?.get(app.id)
                    val local = if (app.id == "novaos") installed[NOVA_PACKAGE] ?: installed[appContext.packageName]
                        else release?.let { installed[it.packageName] }
                    ElevatedCard(onClick = { selected = app }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Default.Shield, null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text(app.name, style = MaterialTheme.typography.titleMedium)
                                Text(app.description, style = MaterialTheme.typography.bodyMedium)
                                Text(when {
                                    local != null -> "Installed · ${local.versionName ?: local.longVersionCode}"
                                    release != null -> "Approved release · ${release.versionName}"
                                    else -> "Awaiting an approved release"
                                }, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
    selected?.let { app ->
        val release = catalogue?.get(app.id)
        val local = release?.let { installed[it.packageName] }
        val installedIdentityValid = local == null || local.signers() == listOf(release?.certificate)
        val canUpdate = release != null && installedIdentityValid &&
            (local == null || release.versionCode > local.longVersionCode)
        AlertDialog(onDismissRequest = { if (!busy) selected = null }, title = { Text(app.name) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(app.description)
                if (release == null) Text("An approved APK, package ID, and signing certificate are needed for installation.")
                else Text("Approved version ${release.versionName} · Build ${release.versionCode}\n${release.packageName}")
                if (!installedIdentityValid) Text("The installed signing certificate does not match the approved release.")
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (app.id == "novaos" && onOpenWorkspace != null) TextButton(onClick = onOpenWorkspace) { Text("Open NovaOS") }
                if (app.id != "novaos" && local != null && installedIdentityValid && release != null) TextButton(onClick = {
                    val launch = context.packageManager.getLaunchIntentForPackage(release.packageName)
                    val component = launch?.component
                    val allowed = component != null && component.packageName == release.packageName && storeAllowed() &&
                        SanctuaryLauncherPolicy.appDecision(context, uk.co.traynor.privategallery.launcher.LauncherApp(
                            component.flattenToString(), release.packageName, app.name,
                        )).canLaunch
                    if (allowed && launch != null) runCatching { context.startActivity(launch) }
                        .onFailure { status = "Android could not open the installed app." }
                    else status = "This app is unavailable or restricted by Sanctuary."
                    selected = null
                }) { Text("Open installed app") }
            }
        }, confirmButton = {
            if (canUpdate && release != null) TextButton(enabled = !busy, onClick = {
                if (!storeAllowed() || SanctuaryStore.get(appContext).refresh() != null) {
                    status = "Install updates after Sanctuary ends."
                    selected = null
                    return@TextButton
                }
                if (!context.packageManager.canRequestPackageInstalls()) {
                    val settings = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}"))
                    runCatching { context.startActivity(settings) }
                        .onFailure { status = "Android install permission settings are unavailable."; selected = null }
                    return@TextButton
                }
                busy = true
                scope.launch {
                    try {
                        val apk = withContext(Dispatchers.IO) { downloadVerifiedNovaApk(appContext, release) }
                        try {
                            check(storeAllowed() && SanctuaryStore.get(appContext).refresh() == null)
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
                            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                            status = "Android is ready to review the verified APK."
                        } catch (error: Exception) {
                            apk.delete()
                            throw error
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        status = "The APK could not be verified or opened by Android."
                    } finally {
                        busy = false
                        selected = null
                    }
                }
            }) { Text(if (local == null) "Verify and install" else "Verify update") }
        }, dismissButton = { TextButton(enabled = !busy, onClick = { selected = null }) { Text("Close") } })
    }
}

