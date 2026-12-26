package uk.co.traynor.privategallery.intelligence

import java.io.IOException
import java.math.BigDecimal
import java.net.URI
import java.util.UUID
import java.util.concurrent.CancellationException
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException
import org.json.JSONObject
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.BrainResponse
import uk.co.traynor.privategallery.core.brain.CloudFailure
import uk.co.traynor.privategallery.core.brain.CloudTeacherException
import uk.co.traynor.privategallery.core.brain.CloudTeacherStatus
import uk.co.traynor.privategallery.core.brain.NovaBrainConfiguration
import uk.co.traynor.privategallery.core.brain.approvedCloudPayload

internal const val ASSISTANT_QUESTION_LIMIT = 600
internal const val ASSISTANT_CONTEXT_LIMIT = 4096

internal class IntelligenceRouteUnavailable : IOException("The assistant route is unavailable on the configured Nova Brain server.")

/** Manual cloud requests use the selected provider's authenticated status and ledger. */
internal class IntelligenceCloud(
    private val get: (NovaBrainConfiguration) -> BrainResponse = { requestIntelligence(it) },
    private val post: (NovaBrainConfiguration, ByteArray, () -> Unit) -> BrainResponse = ::requestIntelligence,
    private val budgetAllows: (CloudTeacherStatus) -> Boolean = CloudTeacherStatus::canAnalyze,
    private val gatewayHealth: (String) -> BrainResponse = { requestGatewayHealth(it) },
) {
    data class Status(
        val assistantAvailable: Boolean,
        val budget: CloudTeacherStatus,
        private val budgetAllows: (CloudTeacherStatus) -> Boolean = CloudTeacherStatus::canAnalyze,
        val contextLimit: Int = ASSISTANT_QUESTION_LIMIT,
        val manualOnly: Boolean = false,
        val provider: AssistantProvider? = null,
        val monetaryOnly: Boolean = false,
    ) {
        // This capability must come from the authenticated assistant endpoint, not the selected model or UI.
        private fun permitsPaidChat(): Boolean = if (monetaryOnly) {
            budget.hasBudget && budget.canAnalyzeMoneyOnly && !budget.expired &&
                budget.monthlyLimit?.let { it in 1L..100_000_000L } == true && budget.approvedRequestsRemaining == null
        } else budgetAllows(budget)

        val allowanceSummary: String?
            get() = if (monetaryOnly) budget.remaining?.let { amount ->
                "\$" + BigDecimal.valueOf(amount, 6).stripTrailingZeros().toPlainString() + " spending allowance remaining"
            } else budget.approvedRequestsRemaining?.let { "$it approved requests remaining" }

        val unavailableMessage: String?
            get() = when {
                !assistantAvailable -> "The Nova Brain VPS does not advertise cloud chat."
                budget.staging -> "Nova Brain is in staging. Paid cloud chat is disabled."
                !budget.analysisEnabled -> "Paid cloud analysis is disabled on the Nova Brain VPS."
                !permitsPaidChat() && (monetaryOnly || !allowsDevelopmentCycle()) -> "The Nova Brain budget currently blocks paid requests."
                else -> null
            }
        fun unavailableFor(provider: AssistantProvider?): String? {
            if (provider != AssistantProvider.OPENAI_GATEWAY) return unavailableMessage
            return when {
                !manualOnly -> "The gateway did not confirm that automatic uploads are disabled."
                !assistantAvailable -> "The gateway does not advertise cloud chat."
                budget.staging || !budget.analysisEnabled -> "Paid cloud analysis is disabled on the gateway."
                !permitsPaidChat() -> "The gateway budget currently blocks paid requests."
                else -> null
            }
        }

        private fun allowsDevelopmentCycle(): Boolean =
            contextLimit > ASSISTANT_QUESTION_LIMIT &&
                budget.model == "gpt-5.4-nano-2026-03-17" &&
                budget.cycleLimit == 5_000_000L &&
                budget.approvedRequestsRemaining?.let { it in 1L..20L } == true &&
                !budget.automaticAllowed &&
                budget.copy(model = "gpt-5-mini-2025-08-07").canAnalyze
    }

    fun status(
        configuration: NovaBrainConfiguration,
        provider: AssistantProvider? = null,
        assertCurrent: () -> Unit = {},
    ): Status {
        assertCurrent()
        if (provider == AssistantProvider.OPENAI_GATEWAY) {
            val identified = try {
                withResponse(paid = false, { gatewayHealth(configuration.origin) }) {
                    it.opt("status") == "ok" && it.opt("service") == "nova-openai-gateway"
                }
            } catch (_: IntelligenceRouteUnavailable) { false }
            if (!identified) throw CloudTeacherException(CloudFailure.GATEWAY_IDENTITY)
            assertCurrent()
        }
        return withResponse(paid = false, { get(configuration) }) {
            val limit = (it.opt("assistant_context_max_chars") as? Int)
                ?.takeIf { value -> value in ASSISTANT_QUESTION_LIMIT..ASSISTANT_CONTEXT_LIMIT }
                ?: ASSISTANT_QUESTION_LIMIT
            val policy = it.optJSONObject("cloud_teacher")
            val manualOnly = policy?.opt("manual_only") == true && policy.opt("automatic_uploads") == false &&
                policy.opt("automatic_analysis_enabled") == false
            Status(it.opt("assistant_available") == true, CloudTeacherStatus.parse(it), budgetAllows, limit, manualOnly, provider,
                monetaryOnly = it.opt("assistant_budget_only") == true)
        }
    }

    fun ask(
        configuration: NovaBrainConfiguration,
        question: String,
        approved: Boolean,
        requestId: String,
        status: Status,
        maySend: () -> Boolean,
    ): String {
        require(question.length in 1..status.contextLimit)
        if (status.unavailableFor(status.provider) != null || !maySend()) {
            throw CloudTeacherException(CloudFailure.DISABLED)
        }
        val payload = approvedCloudPayload(question, approved, requestId)
        try {
            return withResponse(paid = true, {
                post(configuration, payload) { if (!maySend()) throw CancellationException() }
            }) { response ->
                if (!maySend()) throw CancellationException()
                require(response.getString("source") == "assistant_prediction" &&
                    response.getString("request_id") == UUID.fromString(requestId).toString() &&
                    response.get("provider_billing_verified") == false)
                require(CloudTeacherStatus.parse(response).model == status.budget.model)
                require(!status.monetaryOnly || response.opt("assistant_budget_only") == true)
                response.getString("answer").trim().also { answer ->
                    require(answer.length in 1..4000 && answer.none { it.code < 32 && it !in "\n\t" })
                }
            }
        } finally { payload.fill(0) }
    }

    private fun <T> withResponse(paid: Boolean, fetch: () -> BrainResponse, parse: (JSONObject) -> T): T {
        val response = try { fetch() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: SSLException) {
            throw CloudTeacherException(if (paid) CloudFailure.SECURE_CONNECTION else CloudFailure.SECURE_STATUS)
        } catch (_: IOException) {
            throw CloudTeacherException(if (paid) CloudFailure.UNKNOWN_OUTCOME else CloudFailure.OFFLINE)
        }
        try {
            if (response.code == 404 && !paid) throw IntelligenceRouteUnavailable()
            if (response.code != 200) {
                val reason = runCatching { JSONObject(response.body.decodeToString()).optString("error") }.getOrNull()
                val failure = when (response.code) {
                    401, 403 -> CloudFailure.AUTHENTICATION
                    402 -> when (reason) {
                        "monthly_limit_exhausted" -> CloudFailure.MONTHLY_LIMIT
                        "approved_request_limit_exhausted" -> CloudFailure.APPROVED_LIMIT
                        "expired" -> CloudFailure.EXPIRED
                        else -> CloudFailure.BUDGET
                    }
                    404 -> if (paid) CloudFailure.DISABLED else CloudFailure.INVALID_STATUS
                    409 -> CloudFailure.ALREADY_RESERVED
                    429 -> CloudFailure.RATE_LIMIT
                    else -> when (reason) {
                        "analysis_disabled" -> CloudFailure.DISABLED
                        "halted", "pricing_verification_required", "budget_reconciliation_required" -> CloudFailure.PRICING_REVIEW
                        else -> if (paid) CloudFailure.UNKNOWN_OUTCOME else CloudFailure.OFFLINE
                    }
                }
                throw CloudTeacherException(failure)
            }
            return try {
                require(response.body.size <= 32768)
                parse(JSONObject(response.body.decodeToString()))
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { throw CloudTeacherException(if (paid) CloudFailure.INVALID_RESPONSE else CloudFailure.INVALID_STATUS) }
        } finally { response.body.fill(0) }
    }
}

internal fun requestIntelligence(
    configuration: NovaBrainConfiguration,
    payload: ByteArray? = null,
    assertMaySend: () -> Unit = {},
): BrainResponse = requestTrackedIntelligence(configuration, payload, assertMaySend, {})

internal fun requestTrackedIntelligence(
    configuration: NovaBrainConfiguration,
    payload: ByteArray? = null,
    assertMaySend: () -> Unit = {},
    track: (HttpsURLConnection?) -> Unit,
): BrainResponse = requestAssistantEndpoint(
    URI(configuration.origin).resolve("/assistant/ask"), configuration.token, payload, assertMaySend, track,
)

internal fun requestGatewayHealth(origin: String, track: (HttpsURLConnection?) -> Unit = {}): BrainResponse =
    requestAssistantEndpoint(URI(origin).resolve("/health"), null, null, {}, track)

private fun requestAssistantEndpoint(
    endpoint: URI,
    token: String?,
    payload: ByteArray?,
    assertMaySend: () -> Unit,
    track: (HttpsURLConnection?) -> Unit,
): BrainResponse {
    val connection = endpoint.toURL().openConnection() as HttpsURLConnection
    try {
        track(connection)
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
            assertMaySend()
            connection.outputStream.use {
                assertMaySend()
                it.write(payload)
            }
        }
        val code = connection.responseCode
        if (connection.contentLengthLong > 32768) throw IOException("Oversized assistant response")
        val body = (if (code == 200) connection.inputStream else connection.errorStream)?.use {
            it.readNBytes(32769)
        } ?: byteArrayOf()
        if (body.size > 32768) throw IOException("Oversized assistant response")
        return BrainResponse(code, body)
    } finally { track(null); connection.disconnect() }
}
