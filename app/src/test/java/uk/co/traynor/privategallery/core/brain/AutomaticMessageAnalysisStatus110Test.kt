package uk.co.traynor.privategallery.core.brain

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AutomaticMessageAnalysisStatus110Test {
    private val config = NovaBrainConfiguration("https://gateway.example", "synthetic-owner-token-".repeat(3))
    private val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "selected", "connected")
    private fun response(value: JSONObject) = BrainResponse(200, value.toString().toByteArray())
    private fun health() = response(JSONObject("""{"status":"ok","service":"nova-openai-gateway"}"""))
    private fun status() = response(JSONObject("""{"status":"authenticated","model":"gpt-5-mini",
      "analysis_enabled":true,"message_analysis_enabled":true,"message_analysis_protocol":1,
      "message_analysis_budget_only":true,"budget":{"funded_allowance_micro_usd":99000000,
      "configured_spending_limit_micro_usd":99000000,"configured_ceiling_micro_usd":99000000,
      "remaining_micro_usd":98000000,"request_reservation_micro_usd":102000,
      "monthly_spending_limit_micro_usd":99000000,"monthly_exposure_micro_usd":1000000,
      "monthly_remaining_micro_usd":98000000,"expired":false}}"""))

    @Test fun statusReadsOnlyAuthenticatedBudgetAndPreservesActualAmounts() {
        val paths = mutableListOf<String>()
        val client = AutomaticMessageAnalysisClient(AutomaticMessageAnalysisTransport { endpoint, token, payload, _ ->
            paths += endpoint.path
            assertNull(payload)
            when (endpoint.path) {
                "/health" -> { assertNull(token); health() }
                "/messages/status" -> { assertEquals(config.token, token); status() }
                else -> error("Status must never submit a paid analysis")
            }
        })
        val (budget, moneyOnly) = client.readStatus(config, choice) { true }
        assertEquals(listOf("/health", "/messages/status"), paths)
        assertEquals(99_000_000L, budget.monthlyLimit)
        assertEquals(98_000_000L, budget.monthlyRemaining)
        assertEquals(1_000_000L, budget.monthlyExposure)
        assertTrue(moneyOnly && budget.canAnalyzeMoneyOnly)
    }

    @Test fun authorityMustSurviveHealthAndStatusReads() {
        var permission = false
        var calls = 0
        val client = AutomaticMessageAnalysisClient(AutomaticMessageAnalysisTransport { endpoint, _, payload, _ ->
            assertNull(payload)
            calls++
            permission = false
            if (endpoint.path == "/health") health() else status()
        })
        assertThrows(CloudTeacherException::class.java) { client.readStatus(config, choice) { permission } }
        assertEquals(0, calls)
        permission = true
        assertThrows(CloudTeacherException::class.java) { client.readStatus(config, choice) { permission } }
        assertEquals(1, calls)
        permission = true
        assertThrows(CloudTeacherException::class.java) {
            client.readStatus(config, choice.copy(provider = AssistantProvider.NOVA_BRAIN)) { permission }
        }
        assertEquals(2, calls)
    }
}
