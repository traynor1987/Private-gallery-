package uk.co.traynor.privategallery.core.brain

import java.io.IOException
import java.net.URI
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject
import java.util.concurrent.CancellationException

/**
 * Independent no-paid VPS route. No provider prompt or memory key is sent.
 * Only exact opaque sealed snapshot, stream metadata or terminal revoke.
 * HTTPS default trust, immutable reviewed request, no redirects or retries.
 */
internal class PrimaryMemorySyncTransport(
    private val request: (NovaBrainConfiguration, String, ByteArray?, () -> Boolean) -> BrainResponse =
        ::memoryHttpsRequest,
) {
    fun available(configuration: NovaBrainConfiguration, current: () -> Boolean): Boolean =
        response(configuration, "/memory/status", null, current) {
            it.fields() == setOf("status", "service", "protocol", "enabled", "sealed_only", "paid_ai") &&
                it.opt("status") == "authenticated" && it.opt("service") == "nova-memory-sync" &&
                it.opt("protocol") == 1 && it.opt("enabled") == true && it.opt("sealed_only") == true &&
                it.opt("paid_ai") == false
        } ?: false

    fun upload(configuration: NovaBrainConfiguration, sealed: PrimaryMemorySyncPolicy.Sealed,
        current: () -> Boolean): PrimaryMemorySyncPolicy.Receipt? {
        if (!available(configuration, current) || !current()) return null
        val cursor = sealed.cursor()
        val payload = JSONObject().put("op", "put").put("stream", cursor.stream().toString())
            .put("generation", cursor.generation()).put("revision", cursor.revision())
            .put("sealed", sealed.envelope())
        return response(configuration, "/memory/sync", payload, current) { json ->
            receipt(json, false)?.takeIf { it.cursor() == cursor && it.digest() == sealed.digest() && it.state() == "active" }
        }
    }

    fun read(configuration: NovaBrainConfiguration, context: PrimaryMemoryDurableOutbox.ReviewContext,
        current: () -> Boolean): Pair<PrimaryMemorySyncPolicy.Sealed, PrimaryMemorySyncPolicy.Receipt>? {
        if (context.phase() != PrimaryMemoryDurableOutbox.Phase.ACKNOWLEDGED || !available(configuration, current) || !current()) return null
        val cursor = context.cursor()
        val payload = JSONObject().put("op", "read").put("stream", cursor.stream().toString())
            .put("generation", cursor.generation())
        return response(configuration, "/memory/sync", payload, current) { json ->
            val receipt = receipt(json, true)?.takeIf {
                it.cursor() == cursor && it.digest() == context.digest() && it.state() == "active"
            } ?: return@response null
            val sealed = json.opt("sealed") as? String ?: return@response null
            if (sealed.length > 4 * ((PrimaryMemorySyncPolicy.MAX_ENVELOPE + 2) / 3)) return@response null
            PrimaryMemorySyncPolicy.Sealed(cursor, sealed, receipt.digest()) to receipt
        }
    }

    fun revoke(configuration: NovaBrainConfiguration, stream: UUID, current: () -> Boolean): Boolean {
        if (!available(configuration, current) || !current()) return false
        val payload = JSONObject().put("op", "revoke").put("stream", stream.toString())
        return response(configuration, "/memory/sync", payload, current) { json ->
            val receipt = receipt(json, false)
            receipt != null && receipt.cursor().stream() == stream && receipt.state() == "revoked" && receipt.digest() == null
        } ?: false
    }

    private fun JSONObject.fields() = keys().asSequence().toSet()
    private fun receipt(json: JSONObject, containsSealed: Boolean): PrimaryMemorySyncPolicy.Receipt? {
        val fields = setOf("stream", "generation", "revision", "state", "digest") +
            if (containsSealed) setOf("sealed") else emptySet()
        if (json.fields() != fields) return null
        val stream = (json.opt("stream") as? String)?.let { raw ->
            runCatching { UUID.fromString(raw).takeIf { it.toString() == raw && it != UUID(0, 0) } }.getOrNull()
        } ?: return null
        fun counter(name: String): Long? = when (val number = json.opt(name)) {
            is Int -> number.toLong()
            is Long -> number
            else -> null
        }
        val generation = counter("generation") ?: return null
        val revision = counter("revision") ?: return null
        val state = json.opt("state") as? String ?: return null
        val digest = json.opt("digest")
        if (generation !in 0L..PrimaryMemoryPolicy.MAX_REVISION || revision !in 0L..PrimaryMemoryPolicy.MAX_REVISION)
            return null
        val encodedDigest = if (state == "active" && generation > 0 && revision > 0)
            (digest as? String)?.takeIf { it.matches(Regex("[0-9a-f]{64}")) } ?: return null
        else if (state == "revoked" && digest == JSONObject.NULL && !containsSealed) null
        else return null
        return PrimaryMemorySyncPolicy.Receipt(PrimaryMemorySyncPolicy.Cursor(stream, generation, revision), encodedDigest, state)
    }

    private fun <T> response(configuration: NovaBrainConfiguration, path: String, payload: JSONObject?,
        current: () -> Boolean, parse: (JSONObject) -> T?): T? {
        if (!current()) return null
        val body = payload?.toString()?.encodeToByteArray()
        try {
            val response = request(configuration, path, body, current)
            try {
                if (!current() || response.code != 200 || response.body.size > MAX_BODY) return null
                return parse(JSONObject(response.body.decodeToString())).takeIf { current() }
            } finally { response.body.fill(0) }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { return null }
        finally { body?.fill(0) }
    }

    companion object { internal const val MAX_BODY = 300 * 1024 }
}

private fun memoryHttpsRequest(configuration: NovaBrainConfiguration, path: String, body: ByteArray?,
    current: () -> Boolean): BrainResponse {
    require(path == "/memory/status" && body == null || path == "/memory/sync" && body != null &&
        body.size <= PrimaryMemorySyncTransport.MAX_BODY)
    if (!current()) throw IOException("Memory access retired")
    val endpoint = URI(configuration.origin).resolve(path)
    require(endpoint.scheme == "https" && endpoint.rawUserInfo == null && endpoint.rawQuery == null && endpoint.rawFragment == null)
    val connection = endpoint.toURL().openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 8_000
        connection.readTimeout = 15_000
        connection.useCaches = false
        connection.setRequestProperty("Authorization", "Bearer ${configuration.token}")
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Cache-Control", "no-store")
        if (body != null) {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setFixedLengthStreamingMode(body.size)
            if (!current()) throw IOException("Memory access retired")
            connection.outputStream.use {
                if (!current()) throw IOException("Memory access retired")
                it.write(body)
            }
        }
        if (!current()) throw IOException("Memory access retired")
        val code = connection.responseCode
        if (code != 200) return BrainResponse(code, byteArrayOf())
        if (connection.contentLengthLong > PrimaryMemorySyncTransport.MAX_BODY) throw IOException("Oversized memory receipt")
        val result = connection.inputStream.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            try {
                while (true) {
                    if (!current()) throw IOException("Memory access retired")
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > PrimaryMemorySyncTransport.MAX_BODY)
                        throw IOException("Oversized memory receipt")
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            } finally { buffer.fill(0) }
        }
        if (result.size > PrimaryMemorySyncTransport.MAX_BODY) { result.fill(0); throw IOException("Oversized memory receipt") }
        return BrainResponse(code, result)
    } finally { connection.disconnect() }
}
