package uk.co.traynor.privategallery.intelligence

import java.util.UUID
import java.util.concurrent.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.brain.BrainResponse
import uk.co.traynor.privategallery.core.brain.CloudTeacherException

class OwnerPreviewClientTest {
    private val connection = OwnerPreviewConnection("a".repeat(64), UUID.randomUUID())
    private val paths = mutableListOf<String>()
    private val submitted = mutableListOf<String>()
    private var model = "gpt-5-mini-2025-08-07"
    private var armed = false
    private var includePreviewIdentity = true
    private var limit = 250_000
    private var automatic = false

    private val client = OwnerPreviewClient(
        assistantRequest = { configuration, payload, beforeBody ->
            assertEquals(OWNER_PREVIEW_ORIGIN, configuration.origin)
            assertEquals(connection.token, configuration.token)
            respond("/assistant/ask", payload, beforeBody)
        },
        guardianRequest = { endpoint, token, payload, beforeBody ->
            assertEquals(OWNER_PREVIEW_ORIGIN, "${endpoint.scheme}://${endpoint.authority}")
            assertEquals(connection.token, token)
            respond(endpoint.path, payload, beforeBody)
        },
    )

    private fun respond(path: String, payload: ByteArray?, beforeBody: () -> Unit): BrainResponse {
        paths += path
        val status = JSONObject("""{
            "status":"authenticated","model":"$model",
            "assistant_available":true,"analysis_enabled":$armed,
            "cloud_teacher":{"automatic_analysis_enabled":$automatic},
            "budget":{"funded_allowance_micro_usd":250000,"configured_spending_limit_micro_usd":250000,
            "configured_ceiling_micro_usd":$limit,"remaining_micro_usd":250000,"request_reservation_micro_usd":102000,
            "monthly_spending_limit_micro_usd":250000,"monthly_exposure_micro_usd":0,"monthly_remaining_micro_usd":250000,
            "approved_request_limit":2,"approved_requests_remaining":2,"expired":false,"paid_requests_halted":false}
        }""")
        if (includePreviewIdentity) status.put("fold_owner_preview", JSONObject().put("phone_checked", armed))
        if (payload != null) {
            beforeBody()
            val input = JSONObject(payload.decodeToString())
            assertEquals(setOf("message", "consent", "request_id", "protocol_version"), input.keys().asSequence().toSet())
            assertTrue(input.getBoolean("consent"))
            assertEquals(2, input.getInt("protocol_version"))
            submitted += input.getString("message")
            status.put("request_id", input.getString("request_id")).put("provider_billing_verified", false)
            if (path == "/assistant/ask") {
                status.put("source", "assistant_prediction").put("answer", "A short poem.")
            } else {
                status.put("source", "model_prediction").put("lesson", JSONObject().put("assessment", "UNCERTAIN")
                    .put("patterns", JSONArray()).put("uncertainty", "HIGH").put("summary", "A synthetic advisory."))
            }
        }
        return BrainResponse(200, status.toString().encodeToByteArray())
    }

    @Test fun checkOnlyAuthenticatesBothPreviewRoutesWhenDisarmed() {
        assertEquals(OwnerPreviewStatus(false, 2, false), client.check(connection) { true })
        assertEquals(listOf("/assistant/ask", "/guardian/status"), paths)
        assertThrows(CloudTeacherException::class.java) { client.send(connection, OwnerPreviewTest.ASK_NOVA, true) { true } }
        assertTrue(submitted.isEmpty())
    }

    @Test fun eachExplicitApprovalUsesItsExactSyntheticTextAndNoPrivatePayload() {
        armed = true
        for (test in OwnerPreviewTest.entries) {
            assertThrows(IllegalArgumentException::class.java) { client.send(connection, test, false) { true } }
        }
        assertTrue(paths.isEmpty())
        assertEquals("A short poem.", client.send(connection, OwnerPreviewTest.ASK_NOVA, true) { true }.text)
        assertEquals("UNCERTAIN", client.send(connection, OwnerPreviewTest.GUARDIAN, true) { true }.assessment)
        assertEquals(listOf("What is a haiku?", "Please reply right away or I will be upset."), submitted)
        assertEquals(listOf("/assistant/ask", "/assistant/ask", "/guardian/status", "/guardian/analyze"), paths)
    }

    @Test fun recoveredPreviewAcceptsOnlyTheReviewedReplacementModel() {
        armed = true
        model = "unreviewed-model"
        assertThrows(IllegalStateException::class.java) { client.send(connection, OwnerPreviewTest.ASK_NOVA, true) { true } }
        assertTrue(submitted.isEmpty())
        model = "gpt-5.4-nano-2026-03-17"
        assertEquals("A short poem.", client.send(connection, OwnerPreviewTest.ASK_NOVA, true) { true }.text)
        assertEquals(listOf("What is a haiku?"), submitted)
    }

    @Test fun mismatchedIdentityCapAutomaticModeAndRevocationPreventProviderDispatch() {
        armed = true
        includePreviewIdentity = false
        assertThrows(IllegalStateException::class.java) { client.send(connection, OwnerPreviewTest.ASK_NOVA, true) { true } }
        includePreviewIdentity = true
        limit = 250_001
        assertThrows(IllegalStateException::class.java) { client.send(connection, OwnerPreviewTest.ASK_NOVA, true) { true } }
        limit = 250_000
        automatic = true
        assertThrows(CloudTeacherException::class.java) { client.send(connection, OwnerPreviewTest.GUARDIAN, true) { true } }
        automatic = false
        assertThrows(CancellationException::class.java) { client.send(connection, OwnerPreviewTest.ASK_NOVA, true) { paths.isEmpty() } }
        var checks = 0
        assertThrows(CancellationException::class.java) { client.send(connection, OwnerPreviewTest.ASK_NOVA, true) { ++checks < 4 } }
        assertEquals(4, checks)
        assertTrue(submitted.isEmpty())
    }
}
