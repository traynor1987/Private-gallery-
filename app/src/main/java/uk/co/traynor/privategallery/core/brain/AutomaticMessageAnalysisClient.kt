package uk.co.traynor.privategallery.core.brain

import java.io.IOException
import java.net.URI
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException
import org.json.JSONObject

/** Owner-approved scope; this is independent of manual assistant review permission.
 * The caller is responsible for persisting the scope and revalidating current consent,
 * source eligibility and exact provider settings at the point of dispatch. */
internal data class AutomaticMessageAnalysisScope(
    val id: String,
    val provider: AssistantProvider,
    val selectionRevision: String,
    val connectionRevision: String,
    val expiresAtMillis: Long,
    val conversationIds: Set<String>,
    val maxRequests: Int,
    val maxReservationMicroUsd: Long,
    val allConversations: Boolean = false,
    // Explicit Build 111 consent: unflagged low-context captures whose previews stay hidden.
    // Old grants decode false; this never widens protected, held or sensitive sources.
    val includeUnflaggedLowContext: Boolean = false,
) {
    init {
        require(UUID.fromString(id).toString() == id)
        require(provider != AssistantProvider.LOCAL_ONLY)
        require(selectionRevision.isNotBlank() && connectionRevision.isNotBlank())
        require(expiresAtMillis > 0 && (conversationIds.isNotEmpty() || allConversations) &&
            conversationIds.all { it.isNotBlank() && it.length <= 256 })
        require(!allConversations || persistentBudgetOnly)
        require(!includeUnflaggedLowContext || persistentBudgetOnly)
        require(persistentBudgetOnly || (maxRequests in 1..100_000 && maxReservationMicroUsd in 1L..100_000_000L && expiresAtMillis != Long.MAX_VALUE))
    }
    /** Existing finite grants stay finite; only explicit new consent creates this policy. */
    val persistentBudgetOnly: Boolean get() = expiresAtMillis == Long.MAX_VALUE &&
        maxRequests == Int.MAX_VALUE && maxReservationMicroUsd == Long.MAX_VALUE

    fun allowsProvider(choice: AssistantProviderChoice, now: Long): Boolean =
        now >= 1L && now < expiresAtMillis && choice.provider == provider &&
            choice.selectionRevision == selectionRevision && choice.connectionRevision == connectionRevision &&
            choice.manualAccess.allowsReview()

    fun allows(choice: AssistantProviderChoice, conversation: String, now: Long): Boolean =
        allowsProvider(choice, now) && conversation.isNotBlank() && conversation.length <= 256 &&
            (allConversations || conversation in conversationIds)
    override fun toString() = "AutomaticMessageAnalysisScope(redacted)"

    companion object {
        fun persistent(id: String, provider: AssistantProvider, selectionRevision: String,
            connectionRevision: String, conversationIds: Set<String>, allConversations: Boolean = false,
            includeUnflaggedLowContext: Boolean = false) = AutomaticMessageAnalysisScope(
            id, provider, selectionRevision, connectionRevision, Long.MAX_VALUE, conversationIds.toSet(),
            Int.MAX_VALUE, Long.MAX_VALUE, allConversations, includeUnflaggedLowContext)
    }
}

internal data class AutomaticMessageAnalysisReply(
    val lesson: CloudLesson,
    val intents: Set<String>,
    val status: CloudTeacherStatus,
) {
    override fun toString() = "AutomaticMessageAnalysisReply(redacted)"
}

/** A per-call transport seam for synthetic tests. The callback must run before any body bytes. */
internal fun interface AutomaticMessageAnalysisTransport {
    fun execute(endpoint: URI, token: String?, payload: ByteArray?, beforeBody: () -> Unit): BrainResponse
}

internal object AutomaticMessageAnalysisPolicy {
    val intents = setOf("SHOPPING","REMINDER","PLANNING","SHARED_LINK","QUESTION","GREETING","EMPATHETIC")
    private val credentials = Regex(
        "\\b(password|passcode|pin|otp|verification code|security code|account number|bank details|passport|secret)\\b",
        RegexOption.IGNORE_CASE)
    private val contactData = Regex(
        "(?:[0-9][\\s+().-]*){4,}|https?://|www\\.|\\S+@\\S+|[\\p{L}\\p{N}_]+\\.[\\p{L}\\p{N}_]+",
        RegexOption.IGNORE_CASE)
    fun eligible(message: String): Boolean {
        if (message.length !in 1..1024 || message.isBlank() || credentials.containsMatchIn(message) ||
            contactData.containsMatchIn(message)) return false
        return message.codePoints().allMatch { cp ->
            Character.getType(cp) !in setOf(Character.CONTROL.toInt(), Character.FORMAT.toInt(),
                Character.UNASSIGNED.toInt(), Character.PRIVATE_USE.toInt(), Character.SURROGATE.toInt())
        }
    }
    fun payload(scope: AutomaticMessageAnalysisScope, message: String, requestId: String,
        context: List<String> = emptyList(), supportsEmpathy: Boolean = false): ByteArray {
        require(eligible(message) && UUID.fromString(requestId).toString() == requestId)
        require(context.size <= 3 && context.all(::eligible))
        val payload = JSONObject().put("message", message).put("consent", true).put("request_id", requestId)
            .put("scope_id", scope.id).put("protocol_version", 1)
        if (context.isNotEmpty() || supportsEmpathy) payload.put("context", org.json.JSONArray(context))
        return payload.toString().toByteArray(Charsets.UTF_8)
    }
    fun response(json: JSONObject, scope: AutomaticMessageAnalysisScope, requestId: String): AutomaticMessageAnalysisReply {
        require(json.get("message_analysis_protocol") == 1 && json.getString("source") == "message_prediction" &&
            json.getString("scope_id") == scope.id && json.getString("request_id") == requestId &&
            json.get("provider_billing_verified") == false)
        val analysis = json.getJSONObject("analysis")
        require(analysis.keys().asSequence().toSet() == setOf("assessment","patterns","uncertainty","summary","intents"))
        val tags = analysis.getJSONArray("intents")
        require(tags.length() <= intents.size)
        val tagsList = List(tags.length()) { tags.getString(it).also { tag -> require(tag in intents) } }
        require(tagsList.distinct().size == tagsList.size)
        val value = json.opt("usage_cost_micro_usd")
        require(value == null || value == JSONObject.NULL || value is Int || value is Long)
        val cost = (value as? Number)?.toLong()?.also { require(it >= 0) }
        val lesson = CloudLesson.parseLesson(JSONObject(analysis.toString()).apply { remove("intents") }, cost)
        return AutomaticMessageAnalysisReply(lesson, tagsList.toSet(), CloudTeacherStatus.parse(json))
    }
}

/** The reserve callback must atomically record a durable local dispatch claim with its exact
 * request UUID and charge upper bound before any bytes are written. A false or failed claim
 * sends nothing. Once claimed, a lost/uncertain result is never automatically paid again.
 * Network exceptions after claim are intentionally conservative. No retries are performed. */
internal class AutomaticMessageAnalysisClient(
    private val transport: AutomaticMessageAnalysisTransport = AutomaticMessageAnalysisTransport(::messageAnalysisRequest),
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Authenticated, read-only message budget. No text or paid request is constructed. */
    fun readStatus(
        configuration: NovaBrainConfiguration,
        choice: AssistantProviderChoice,
        permission: () -> Boolean,
    ): Pair<CloudTeacherStatus, Boolean> {
        fun requireAllowed() {
            if (choice.provider == AssistantProvider.LOCAL_ONLY || !permission())
                throw CloudTeacherException(CloudFailure.DISABLED)
        }
        requireAllowed()
        if (choice.provider == AssistantProvider.OPENAI_GATEWAY) {
            val health = execute(configuration, "/health", null, null, false)
            if (health.opt("status") != "ok" || health.opt("service") != "nova-openai-gateway")
                throw CloudTeacherException(CloudFailure.GATEWAY_IDENTITY)
        }
        requireAllowed()
        val status = execute(configuration, "/messages/status", configuration.token, null, false)
        requireAllowed()
        if (status.opt("message_analysis_protocol") != 1) throw CloudTeacherException(CloudFailure.INVALID_STATUS)
        val parsed = try { CloudTeacherStatus.parse(status) }
            catch (_: Exception) { throw CloudTeacherException(CloudFailure.INVALID_STATUS) }
        requireAllowed()
        return parsed to (status.opt("message_analysis_enabled") == true && status.opt("message_analysis_budget_only") == true)
    }

    fun analyze(
        configuration: NovaBrainConfiguration,
        choice: AssistantProviderChoice,
        scope: AutomaticMessageAnalysisScope,
        conversationId: String,
        message: String,
        requestId: String,
        permission: () -> Boolean,
        reserve: (Long) -> Boolean,
        context: List<String> = emptyList(),
    ): AutomaticMessageAnalysisReply {
        fun permitted() = scope.allows(choice, conversationId, now()) && permission()
        if (!permitted() || !AutomaticMessageAnalysisPolicy.eligible(message))
            throw CloudTeacherException(CloudFailure.DISABLED)
        var payload = AutomaticMessageAnalysisPolicy.payload(scope, message, requestId, context)
        val claimed = AtomicBoolean()
        try {
            if (choice.provider == AssistantProvider.OPENAI_GATEWAY) {
                val health = execute(configuration, "/health", null, null, false)
                if (health.opt("status") != "ok" || health.opt("service") != "nova-openai-gateway")
                    throw CloudTeacherException(CloudFailure.GATEWAY_IDENTITY)
            }
            if (!permitted()) throw CloudTeacherException(CloudFailure.DISABLED)
            val status = execute(configuration, "/messages/status", configuration.token, null, false)
            val current = try { CloudTeacherStatus.parse(status) }
                catch (_: Exception) { throw CloudTeacherException(CloudFailure.INVALID_STATUS) }
            if (status.opt("message_analysis_protocol") != 1 || status.opt("message_analysis_enabled") != true)
                throw CloudTeacherException(CloudFailure.DISABLED)
            if (context.isNotEmpty() && status.opt("message_analysis_context_max") != 3)
                throw CloudTeacherException(CloudFailure.CONTEXT_UNAVAILABLE)
            if (status.opt("message_analysis_context_max") == 3) {
                payload.fill(0)
                payload = AutomaticMessageAnalysisPolicy.payload(scope, message, requestId, context, supportsEmpathy = true)
            }
            if (current.halted) throw CloudTeacherException(CloudFailure.PRICING_REVIEW)
            if (!(if (scope.persistentBudgetOnly) status.opt("message_analysis_budget_only") == true &&
                    current.canAnalyzeMoneyOnly else current.canAnalyze)) throw CloudTeacherException(CloudFailure.BUDGET)
            val bound = current.reservation ?: throw CloudTeacherException(CloudFailure.INVALID_STATUS)
            if (!scope.persistentBudgetOnly && bound > scope.maxReservationMicroUsd) throw CloudTeacherException(CloudFailure.BUDGET)
            if (!permitted()) throw CloudTeacherException(CloudFailure.DISABLED)
            val response = execute(configuration, "/messages/analyze", configuration.token, payload, true) {
                if (!permitted() || !claimed.compareAndSet(false, true) || !reserve(bound) || !permitted())
                    throw CancellationException("Automatic message analysis authority changed")
            }
            if (!claimed.get() || !permitted()) throw CancellationException()
            if (scope.persistentBudgetOnly && response.opt("message_analysis_budget_only") != true)
                throw CloudTeacherException(CloudFailure.INVALID_RESPONSE)
            return try { AutomaticMessageAnalysisPolicy.response(response, scope, requestId) }
                catch (_: Exception) { throw CloudTeacherException(CloudFailure.INVALID_RESPONSE) }
        } finally { payload.fill(0) }
    }

    private fun execute(config: NovaBrainConfiguration, path: String, token: String?, payload: ByteArray?,
        paid: Boolean, beforeBody: () -> Unit = {}): JSONObject {
        val reply = try { transport.execute(URI(config.origin).resolve(path), token, payload, beforeBody) }
            catch (_: SSLException) { throw CloudTeacherException(if (paid) CloudFailure.SECURE_CONNECTION else CloudFailure.SECURE_STATUS) }
            catch (e: CancellationException) { throw e }
            catch (_: IOException) { throw CloudTeacherException(if (paid) CloudFailure.UNKNOWN_OUTCOME else CloudFailure.OFFLINE) }
            catch (_: Exception) { throw CloudTeacherException(if (paid) CloudFailure.INVALID_RESPONSE else CloudFailure.INVALID_STATUS) }
        try {
            if (reply.body.size > 32768) throw CloudTeacherException(if (paid) CloudFailure.INVALID_RESPONSE else CloudFailure.INVALID_STATUS)
            val json = try { JSONObject(reply.body.decodeToString()) }
                catch (_: Exception) { throw CloudTeacherException(if (paid) CloudFailure.INVALID_RESPONSE else CloudFailure.INVALID_STATUS) }
            if (reply.code != 200) throw CloudTeacherException(when {
                json.optString("error") == "pricing_verification_required" -> CloudFailure.PRICING_REVIEW
                reply.code in setOf(401,403) -> CloudFailure.AUTHENTICATION
                reply.code == 409 -> CloudFailure.ALREADY_RESERVED
                reply.code == 402 -> CloudFailure.BUDGET
                reply.code == 429 -> CloudFailure.RATE_LIMIT
                json.optString("error") in setOf("analysis_disabled", "message_analysis_disabled") -> CloudFailure.DISABLED
                paid -> CloudFailure.UNKNOWN_OUTCOME
                else -> CloudFailure.OFFLINE
            })
            return json
        } finally { reply.body.fill(0) }
    }
}

private fun messageAnalysisRequest(endpoint: URI, token: String?, payload: ByteArray?,
    beforeBody: () -> Unit): BrainResponse {
    require(endpoint.scheme == "https" && endpoint.host != null && endpoint.rawUserInfo == null &&
        endpoint.rawQuery == null && endpoint.rawFragment == null)
    require(if (payload != null) endpoint.rawPath == "/messages/analyze" && token != null && payload.size in 1..32768
        else if (endpoint.rawPath == "/health") token == null else endpoint.rawPath == "/messages/status" && token != null)
    val connection = endpoint.toURL().openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 8000
        connection.readTimeout = 20000
        connection.useCaches = false
        if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Cache-Control", "no-store")
        if (payload != null) {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setFixedLengthStreamingMode(payload.size)
            connection.outputStream.use {
                beforeBody()
                it.write(payload)
            }
        }
        val code = connection.responseCode
        require(connection.contentLengthLong <= 32768)
        val bytes = (if (code == 200) connection.inputStream else connection.errorStream)?.use { it.readNBytes(32769) }
            ?: byteArrayOf()
        require(bytes.size <= 32768)
        return BrainResponse(code, bytes)
    } finally { connection.disconnect() }
}
