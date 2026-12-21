package uk.co.traynor.privategallery.core.brain

import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PrimaryMemorySyncTransportTest {
    private val config = NovaBrainConfiguration("https://synthetic.invalid", "s".repeat(40) + "fixture")
    private val stream = UUID.fromString("11111111-2222-3333-4444-555555555555")
    private val cursor = PrimaryMemorySyncPolicy.Cursor(stream, 1, 1)
    private val digest = "a".repeat(64)
    private val envelope = PrimaryMemorySyncPolicy.Sealed(cursor, "AQID", digest)
    private fun jsonResponse(value: JSONObject) = BrainResponse(200, value.toString().encodeToByteArray())
    private fun status() = JSONObject().put("status", "authenticated").put("service", "nova-memory-sync")
        .put("protocol", 1).put("enabled", true).put("sealed_only", true).put("paid_ai", false)
    private fun receipt() = JSONObject().put("stream", stream.toString()).put("generation", 1)
        .put("revision", 1).put("state", "active").put("digest", digest)

    @Test fun approvedUploadHasOnlyExactSealedPayloadAndReceipt() {
        val transport = PrimaryMemorySyncTransport { actual, path, bytes, live ->
            assertEquals(config, actual); assertTrue(live())
            if (path == "/memory/status") {
                assertNull(bytes); jsonResponse(status())
            } else {
                assertEquals("/memory/sync", path)
                val data = JSONObject(checkNotNull(bytes).decodeToString())
                assertEquals(setOf("op", "stream", "generation", "revision", "sealed"), data.keys().asSequence().toSet())
                assertEquals("AQID", data.getString("sealed"))
                assertEquals("put", data.getString("op"))
                jsonResponse(receipt())
            }
        }
        assertEquals(PrimaryMemorySyncPolicy.Receipt(cursor, digest, "active"), transport.upload(config, envelope) { true })
    }

    @Test fun wrongCapabilityAndRetirementCannotDispatch() {
        var calls = 0
        val paid = PrimaryMemorySyncTransport { _, path, _, _ ->
            calls++; assertEquals("/memory/status", path); jsonResponse(status().put("paid_ai", true))
        }
        assertNull(paid.upload(config, envelope) { true }); assertEquals(1, calls)
        assertNull(paid.upload(config, envelope) { false }); assertEquals(1, calls)
        var live = true
        val retired = PrimaryMemorySyncTransport { _, path, _, _ ->
            assertEquals("/memory/status", path); live = false; jsonResponse(status())
        }
        assertNull(retired.upload(config, envelope) { live })
    }

    @Test fun staleOrWrongReceiptNotAdmittedAndRevokeOnlySendsStream() {
        var revoke = false
        val transport = PrimaryMemorySyncTransport { _, path, bytes, _ ->
            if (path == "/memory/status") jsonResponse(status()) else {
                val data = JSONObject(checkNotNull(bytes).decodeToString())
                if (data.getString("op") == "revoke") {
                    revoke = true
                    assertEquals(setOf("op", "stream"), data.keys().asSequence().toSet())
                    jsonResponse(receipt().put("state", "revoked").put("digest", JSONObject.NULL))
                } else jsonResponse(receipt().put("digest", "b".repeat(64)))
            }
        }
        assertNull(transport.upload(config, envelope) { true })
        assertTrue(transport.revoke(config, stream) { true }); assertTrue(revoke)
    }

    @Test fun exactAcknowledgedReadOnly() {
        val owner = UUID.randomUUID(); val consent = UUID.randomUUID()
        var calls = 0
        val transport = PrimaryMemorySyncTransport { _, path, bytes, _ ->
            calls++
            if (path == "/memory/status") jsonResponse(status()) else {
                val data = JSONObject(checkNotNull(bytes).decodeToString())
                assertEquals(setOf("op", "stream", "generation"), data.keys().asSequence().toSet())
                jsonResponse(receipt().put("sealed", "AQID"))
            }
        }
        val pending = PrimaryMemoryDurableOutbox.ReviewContext(owner, consent, cursor, 1,
            PrimaryMemoryDurableOutbox.Phase.PENDING, digest)
        assertNull(transport.read(config, pending) { true }); assertEquals(0, calls)
        val ack = PrimaryMemoryDurableOutbox.ReviewContext(owner, consent, cursor, 1,
            PrimaryMemoryDurableOutbox.Phase.ACKNOWLEDGED, digest)
        assertEquals(envelope, transport.read(config, ack) { true }?.first)
        assertEquals(2, calls)
    }
}
