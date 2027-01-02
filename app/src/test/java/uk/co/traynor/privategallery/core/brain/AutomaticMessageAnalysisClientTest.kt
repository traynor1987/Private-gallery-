package uk.co.traynor.privategallery.core.brain

import java.io.IOException
import java.util.UUID
import java.util.concurrent.CancellationException
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.launcher.conversationEvidence

class AutomaticMessageAnalysisClientTest {
    private val config = NovaBrainConfiguration("https://gateway.example", "synthetic-owner-token-".repeat(3))
    private val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "selected", "connected")
    private val scope = AutomaticMessageAnalysisScope(UUID.randomUUID().toString(), choice.provider,
        "selected", "connected", 1000L, setOf("synthetic-conversation"), 2, 250000L)
    private val requestId = UUID.randomUUID().toString()
    private fun ready() = JSONObject("""{"status":"authenticated","model":"gpt-5-mini","analysis_enabled":true,
      "message_analysis_enabled":true,"message_analysis_protocol":1,
      "budget":{"funded_allowance_micro_usd":1000000,"configured_spending_limit_micro_usd":250000,
      "configured_ceiling_micro_usd":250000,"remaining_micro_usd":250000,"request_reservation_micro_usd":102000,
      "monthly_spending_limit_micro_usd":100000000,"monthly_exposure_micro_usd":0,
      "monthly_remaining_micro_usd":100000000,"usage_reported_cost_micro_usd":0,
      "approved_requests_remaining":1,"expired":false,"paid_requests_halted":false}}""")
    private fun body(value: JSONObject) = BrainResponse(200, value.toString().toByteArray())
    private fun health() = body(JSONObject("""{"status":"ok","service":"nova-openai-gateway"}"""))
    private fun response() = ready().put("source","message_prediction").put("request_id",requestId)
        .put("scope_id",scope.id).put("provider_billing_verified",false).put("usage_cost_micro_usd",338)
        .put("analysis",JSONObject("""{"assessment":"UNCERTAIN","patterns":[],"uncertainty":"HIGH",
          "summary":"Synthetic request.","intents":["SHOPPING","REMINDER"]}"""))

    @Test fun scopedTransportClaimsExactBudgetBeforeAnyBodyAndWipesIt() {
        var claim = false
        var originalPayload: ByteArray? = null
        val paths = mutableListOf<String>()
        val client = AutomaticMessageAnalysisClient(AutomaticMessageAnalysisTransport { endpoint, token, payload, beforeBody ->
            paths += endpoint.path
            when (endpoint.path) {
                "/health" -> { assertNull(token); assertNull(payload); health() }
                "/messages/status" -> { assertEquals(config.token, token); assertNull(payload); body(ready()) }
                else -> {
                    assertEquals("/messages/analyze", endpoint.path)
                    assertFalse(claim)
                    beforeBody()
                    assertTrue(claim)
                    originalPayload = payload
                    val exact = JSONObject(requireNotNull(payload).decodeToString())
                    assertEquals(requestId, exact.getString("request_id"))
                    assertEquals(scope.id, exact.getString("scope_id"))
                    assertEquals("Could you buy bread?", exact.getString("message"))
                    assertEquals(1, exact.getInt("protocol_version"))
                    body(response())
                }
            }
        }, now = { 99L })
        val result = client.analyze(config, choice, scope, "synthetic-conversation", "Could you buy bread?",
            requestId, { true }, { amount -> assertEquals(102000L, amount); claim = true; true })
        assertEquals(listOf("/health", "/messages/status", "/messages/analyze"), paths)
        assertEquals(setOf("SHOPPING", "REMINDER"), result.intents)
        assertEquals(338L, result.lesson.usageCost)
        assertTrue(requireNotNull(originalPayload).all { it == 0.toByte() })
    }

    @Test fun liveReadinessUsesOnlyHealthAndAuthenticatedMessageStatusWithoutBodyOrReservation() {
        val paths = mutableListOf<String>()
        val client = AutomaticMessageAnalysisClient(AutomaticMessageAnalysisTransport { endpoint, token, payload, _ ->
            assertNull(payload)
            paths += endpoint.path
            when (endpoint.path) {
                "/health" -> { assertNull(token); health() }
                "/messages/status" -> {
                    assertEquals(config.token, token)
                    body(ready().put("message_analysis_budget_only", true)
                        .put("message_analysis_context_max", 3))
                }
                else -> error("Readiness must never call a paid analysis route")
            }
        })
        val (status, enabled) = client.readStatus(config, choice) { true }
        assertTrue(enabled)
        assertTrue(status.canAnalyzeMoneyOnly)
        assertEquals(listOf("/health", "/messages/status"), paths)
    }

    @Test fun verifiedHarmfulResultFromAutomaticGatewayProducesRedactedSafeReviewPresentation() {
        // Fictional source, provider response, and message: no real user data and no network.
        val message = "You are pathetic and useless"
        var claimed = 0
        val client = AutomaticMessageAnalysisClient(AutomaticMessageAnalysisTransport { endpoint, _, payload, authorize ->
            when (endpoint.path) {
                "/health" -> health()
                "/messages/status" -> body(ready())
                "/messages/analyze" -> {
                    authorize()
                    assertEquals(1, claimed)
                    val exact = JSONObject(requireNotNull(payload).decodeToString())
                    assertEquals(message, exact.getString("message"))
                    assertEquals(requestId, exact.getString("request_id"))
                    body(response().put("analysis", JSONObject("""{"assessment":"UPSETTING","patterns":["INSULT"],"uncertainty":"LOW","summary":"Synthetic insulting wording.","intents":[]}""")))
                }
                else -> error("Unexpected route")
            }
        }, now = { 99L })
        val result = client.analyze(config, choice, scope, "synthetic-conversation", message,
            requestId, { true }, { claimed++; true })
        val advisory = uk.co.traynor.privategallery.core.guardian.ScopedMessageAdvisory(result.lesson, result.intents)
        assertEquals(uk.co.traynor.privategallery.launcher.ConversationEvidenceKind.HARMFUL,
            advisory.conversationEvidence().kind)
        val popup = uk.co.traynor.privategallery.core.companion.CompanionIncomingAnalysis.HARMFUL
        assertEquals("Review safely", popup.popupAction(false))
        assertFalse(popup.popupBody(true, false, message).contains(message))
        assertEquals(1, claimed)
    }

    @Test fun excludedMessageOrStaleConsentNeverStartsTransport() {
        val client = AutomaticMessageAnalysisClient(AutomaticMessageAnalysisTransport { _,_,_,_ ->
            error("Unapproved transport must never run")
        }, now = { 99L })
        fun attempt(selected: AssistantProviderChoice = choice, approved: AutomaticMessageAnalysisScope = scope,
            source: String = "synthetic-conversation", message: String = "Hello", permission: Boolean = true) {
            assertThrows(CloudTeacherException::class.java) {
                client.analyze(config, selected, approved, source, message, requestId, { permission }, { error("reserve") })
            }
        }
        attempt(selected = choice.copy(connectionRevision = "changed"))
        attempt(approved = scope.copy(expiresAtMillis = 98L))
        attempt(source = "other-conversation")
        attempt(message = "OTP 1234")
        attempt(message = "Visit https://example.test")
        attempt(permission = false)
        assertTrue(AutomaticMessageAnalysisPolicy.eligible("What's the plan tomorrow?"))
        assertFalse(AutomaticMessageAnalysisPolicy.eligible("my password is private"))
    }

    @Test fun disabledBackendOrRevokedDispatchCannotReserveOrWrite() {
        for (disable in listOf(true, false)) {
            var allow = true
            var writes = 0
            val client = AutomaticMessageAnalysisClient(AutomaticMessageAnalysisTransport { endpoint,_,_,beforeBody ->
                when (endpoint.path) {
                    "/health" -> health()
                    "/messages/status" -> body(ready().put("message_analysis_enabled", !disable))
                    else -> { allow = false; beforeBody(); writes++; body(response()) }
                }
            }, now = { 99L })
            val attempt = {
                client.analyze(config, choice, scope, "synthetic-conversation", "Hello",
                    requestId, { allow }, { error("No durable claim permitted") })
            }
            if (disable) assertThrows(CloudTeacherException::class.java) { attempt() }
            else assertThrows(CancellationException::class.java) { attempt() }
            assertEquals(0, writes)
        }
    }

    @Test fun uncertainPaidRequestIsNotAutomaticallyRetried() {
        var attempts = 0
        var claims = 0
        val client = AutomaticMessageAnalysisClient(AutomaticMessageAnalysisTransport { endpoint,_,_,beforeBody ->
            when (endpoint.path) {
                "/health" -> health()
                "/messages/status" -> body(ready())
                else -> { beforeBody(); attempts++; throw IOException("private diagnostics") }
            }
        }, now = { 99L })
        val error = assertThrows(CloudTeacherException::class.java) {
            client.analyze(config, choice, scope, "synthetic-conversation", "Hello", requestId,
                { true }, { claims++; true })
        }
        assertEquals(CloudFailure.UNKNOWN_OUTCOME, error.failure)
        assertEquals(1, attempts)
        assertEquals(1, claims)
        assertFalse(error.message.orEmpty().contains("private diagnostics"))
    }
    @Test fun persistentScopeRequiresExplicitBudgetOnlyGatewayAndExistingMoneyRoom() {
        val permanent = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(),
            choice.provider, "selected", "connected", setOf("synthetic-conversation"))
        assertTrue(permanent.persistentBudgetOnly)
        assertTrue(permanent.allows(choice, "synthetic-conversation", 100_000_000L))
        for (mode in listOf("verified", "old", "empty-budget")) {
            var claims = 0
            val client = AutomaticMessageAnalysisClient(AutomaticMessageAnalysisTransport { endpoint, _, _, beforeBody ->
                val status = ready().apply {
                    getJSONObject("budget").put("approved_requests_remaining", JSONObject.NULL)
                    if (mode != "old") put("message_analysis_budget_only", true)
                    if (mode == "empty-budget") getJSONObject("budget").put("remaining_micro_usd", 0)
                }
                when (endpoint.path) {
                    "/health" -> health()
                    "/messages/status" -> body(status)
                    else -> {
                        beforeBody()
                        body(response().put("scope_id", permanent.id).put("message_analysis_budget_only", true))
                    }
                }
            }, now = { 100_000_000L })
            val invoke = {
                client.analyze(config, choice, permanent, "synthetic-conversation", "Could you buy bread?",
                    requestId, { true }, { amount -> assertEquals(102_000L, amount); claims++; true })
            }
            if (mode == "verified") {
                assertEquals(setOf("SHOPPING", "REMINDER"), invoke().intents)
                assertEquals(1, claims)
            } else {
                assertThrows(CloudTeacherException::class.java) { invoke() }
                assertEquals(0, claims)
            }
        }
    }

    @Test fun explicitAllConversationGrantDoesNotWidenOldGrantsOrIgnoreProvider() {
        val old = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(),
            choice.provider, "selected", "connected", setOf("synthetic-conversation"))
        assertFalse(old.allows(choice, "new-conversation", 99L))
        val fresh = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(),
            choice.provider, "selected", "connected", setOf("synthetic-conversation"), allConversations = true)
        assertTrue(fresh.allows(choice, "new-conversation", 99L))
        assertFalse(fresh.allows(choice.copy(connectionRevision = "new"), "new-conversation", 99L))
        assertFalse(fresh.allows(choice, "", 99L))
        val emptyHistory = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(),
            choice.provider, "selected", "connected", emptySet(), allConversations = true)
        assertTrue(emptyHistory.allowsProvider(choice, 99L))
        assertTrue(emptyHistory.allows(choice, "first-conversation", 99L))
        assertThrows(IllegalArgumentException::class.java) {
            AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(),
                choice.provider, "selected", "connected", emptySet())
        }
    }

    @Test fun contextNegotiatesBeforeClaimAndRejectsSensitiveContext() {
        for (supported in listOf(true, false)) {
            var posts = 0
            val client = AutomaticMessageAnalysisClient(AutomaticMessageAnalysisTransport { endpoint, _, payload, beforeBody ->
                when (endpoint.path) {
                    "/health" -> health()
                    "/messages/status" -> body(ready().apply { if (supported) put("message_analysis_context_max", 3) })
                    else -> {
                        beforeBody()
                        posts++
                        val json = JSONObject(requireNotNull(payload).decodeToString())
                        assertEquals("Hello", json.getString("message"))
                        assertEquals("Earlier fictional text", json.getJSONArray("context").getString(0))
                        body(response())
                    }
                }
            }, now = { 99L })
            val use = { client.analyze(config, choice, scope, "synthetic-conversation", "Hello", requestId,
                { true }, { true }, context = listOf("Earlier fictional text")) }
            if (supported) use() else assertThrows(CloudTeacherException::class.java) { use() }
            assertEquals(if (supported) 1 else 0, posts)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AutomaticMessageAnalysisPolicy.payload(scope, "Hello", requestId, listOf("OTP 1234"))
        }
    }
}
