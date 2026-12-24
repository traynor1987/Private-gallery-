package uk.co.traynor.privategallery.launcher

import android.text.Html
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** The message body is retained only by this authenticated composition; never logged or persisted. */
internal data class WhatsUpLinkSelection(val id: String, val source: String, val url: String) {
    override fun toString() = "WhatsUpLinkSelection(redacted)"
}

private const val LINK_RESPONSE_LIMIT = 256 * 1024
private const val LINK_TEXT_LIMIT = 20_000

/** Not a general-purpose browser: one explicitly approved public HTTPS document, rendered as plain text.
 * No Javascript, images, embeds, cookies, redirects, credentials, local addresses, or app handoffs.
 */
private val whatsUpLinkClient by lazy {
    OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .dns(object : Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> =
                Dns.SYSTEM.lookup(hostname).also { addresses ->
                    if (addresses.isEmpty() || addresses.any { !WhatsUpLinkPolicy.publicAddress(it) })
                        throw UnknownHostException("Restricted destination")
                }
        })
        .followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()
}

internal sealed interface WhatsUpLinkResult {
    data class Page(val text: String) : WhatsUpLinkResult {
        override fun toString() = "WhatsUpLinkResult.Page(redacted)"
    }
    data object Unavailable : WhatsUpLinkResult
}

/** Both URL parsers must agree on the actual network origin before OkHttp sees a request. */
internal fun whatsUpNetworkUrl(raw: String): HttpUrl? {
    val parsed = WhatsUpLinkPolicy.parse(raw) ?: return null
    val network = raw.toHttpUrlOrNull() ?: return null
    return network.takeIf {
        it.isHttps && it.host.equals(parsed.host, ignoreCase = true) &&
            it.port == 443 && it.encodedUsername.isEmpty() && it.encodedPassword.isEmpty()
    }
}

/** Independent guard before transport admission and after response. On revocation drop the page,
 * while composition disposal cancels its in-flight coroutine/OkHttp call. */
internal suspend fun authorizedWhatsUpLinkRead(
    selection: WhatsUpLinkSelection,
    revalidate: suspend () -> Boolean,
    transport: suspend (String) -> WhatsUpLinkResult,
): WhatsUpLinkResult? {
    if (whatsUpNetworkUrl(selection.url) == null || !revalidate()) return null
    currentCoroutineContext().ensureActive()
    val result = transport(selection.url)
    currentCoroutineContext().ensureActive()
    return if (revalidate()) result else null
}

private suspend fun readWhatsUpLink(url: String): WhatsUpLinkResult = suspendCancellableCoroutine { cont ->
    val networkUrl = whatsUpNetworkUrl(url)
    if (networkUrl == null) {
        cont.resume(WhatsUpLinkResult.Unavailable)
        return@suspendCancellableCoroutine
    }
    val call = runCatching {
        whatsUpLinkClient.newCall(Request.Builder().url(networkUrl).get()
            .header("Accept", "text/html, text/plain")
            .header("Cache-Control", "no-store").build())
    }.getOrNull()
    if (call == null) {
        cont.resume(WhatsUpLinkResult.Unavailable)
        return@suspendCancellableCoroutine
    }
    cont.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resume(WhatsUpLinkResult.Unavailable)
        }
        override fun onResponse(call: Call, response: Response) {
            val result = response.use { reply ->
                runCatching {
                    val body = reply.body ?: return@runCatching WhatsUpLinkResult.Unavailable
                    val type = body.contentType()
                    if (!reply.isSuccessful || type == null || type.type != "text" ||
                        type.subtype !in setOf("html", "plain") ||
                        body.contentLength() > LINK_RESPONSE_LIMIT)
                        return@runCatching WhatsUpLinkResult.Unavailable
                    val bytes = body.byteStream().readNBytes(LINK_RESPONSE_LIMIT + 1)
                    try {
                        if (bytes.size > LINK_RESPONSE_LIMIT) return@runCatching WhatsUpLinkResult.Unavailable
                        val raw = String(bytes, type.charset(Charsets.UTF_8) ?: Charsets.UTF_8)
                        val plain = if (type.subtype == "html") {
                            // Convert to plain, non-interactive text; no image getter or URL span is retained.
                            Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString()
                        } else raw
                        val text = plain.take(LINK_TEXT_LIMIT).filterNot {
                            it.isISOControl() && it != '\n' && it != '\t' ||
                                Character.getType(it) == Character.FORMAT.toInt()
                        }.trim().trimEnd(Char::isHighSurrogate)
                        if (text.isBlank()) WhatsUpLinkResult.Unavailable else WhatsUpLinkResult.Page(text)
                    } finally { bytes.fill(0) }
                }.getOrDefault(WhatsUpLinkResult.Unavailable)
            }
            if (cont.isActive) cont.resume(result)
        }
    })
}

/** Explicit consent, current source revalidation and an in-place reader preserve the existing
 * What's Up focus/authentication lifecycle. No dialog window or ACTION_VIEW is used. */
@Composable
internal fun WhatsUpLinkReader(
    selection: WhatsUpLinkSelection,
    prepareSources: suspend (Set<String>) -> Map<String, String>,
    canUseSources: () -> Boolean,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val freshPrepare by rememberUpdatedState(prepareSources)
    val freshCanUse by rememberUpdatedState(canUseSources)
    val freshClose by rememberUpdatedState(onClose)
    var loading by remember(selection) { mutableStateOf(false) }
    var page by remember(selection) { mutableStateOf<WhatsUpLinkResult?>(null) }
    var authorized by remember(selection) { mutableStateOf(false) }

    suspend fun revalidate(): Boolean {
        if (!freshCanUse()) return false
        return try {
            val current = freshPrepare(setOf(selection.id))[selection.id]
            freshCanUse() && WhatsUpLinkPolicy.sameAuthorizedSource(selection.source, current, selection.url)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { false }
    }

    LaunchedEffect(selection) {
        while (true) {
            authorized = revalidate()
            if (!authorized) { freshClose(); return@LaunchedEffect }
            delay(1_000L)
        }
    }
    BackHandler { onClose() }
    Column(Modifier.fillMaxSize().padding(16.dp).testTag("whats-up-link-reader"),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onClose) { Text("Back to conversation") }
        Text("Open website", style = MaterialTheme.typography.titleLarge)
        if (!authorized || !freshCanUse()) {
            Text("Checking current message access…")
            return@Column
        }
        Text(WhatsUpLinkPolicy.parse(selection.url)?.host.orEmpty(), style = MaterialTheme.typography.titleMedium)
        Text(selection.url, style = MaterialTheme.typography.bodySmall)
        when (val current = page) {
            is WhatsUpLinkResult.Page -> {
                Text("Text-only website view. Do not enter credentials.", style = MaterialTheme.typography.labelMedium)
                Text(current.text, modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodyMedium)
            }
            WhatsUpLinkResult.Unavailable -> Text("This website could not be displayed safely. Redirects, interactive sites and attachments are not supported.")
            null -> {
                Text("Opening the link sends its address and your IP address to the website. Nova will not open WhatsApp, send a message or load other site resources.")
                Button(enabled = !loading, onClick = {
                    if (loading) return@Button
                    loading = true
                    scope.launch {
                        try {
                            val result = authorizedWhatsUpLinkRead(selection, ::revalidate, ::readWhatsUpLink)
                            if (result != null) page = result else freshClose()
                        } finally { loading = false }
                    }
                }, modifier = Modifier.testTag("whats-up-link-confirm")) {
                    Text(if (loading) "Loading…" else "Open text-only page")
                }
            }
        }
    }
}
