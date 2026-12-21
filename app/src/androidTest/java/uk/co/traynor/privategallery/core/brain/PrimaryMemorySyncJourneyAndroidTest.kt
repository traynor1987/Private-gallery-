package uk.co.traynor.privategallery.core.brain

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.home2.SpaceContext

class PrimaryMemorySyncJourneyAndroidTest {
    @Test fun individuallyReviewedMemoryQueuesSendsReadsAndRevokesAcrossFreshSpaces() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "memory-journey-synthetic-${UUID.randomUUID()}")
        val context = object : ContextWrapper(base) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "hidden").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
        val key = ByteArray(32) { 41 }
        val identity = Any()
        val access = EvidenceAccess.primary(context, identity, { identity }, { true }, { key.copyOf() }, Any())
        val space = SpaceContext(context, access)
        val prefix = AndroidPrimaryMemoryOutboxWitness.PREFIX + MessageDigest.getInstance("SHA-256")
            .digest(space.storageScope().encodeToByteArray()).joinToString("") { "%02x".format(it) } + "_"
        val keys = object : PrimaryMemorySyncJourney.Keys {
            private val values = mutableMapOf<UUID, SecretKey>()
            override fun create(stream: UUID): SecretKey = SecretKeySpec(ByteArray(32) { 36 }, "AES").also { values[stream] = it }
            override fun read(stream: UUID) = values[stream]
            override fun retire(stream: UUID): Boolean { values.remove(stream); return true }
        }
        val marker = "SYNTHETIC individual reviewed task"
        val config = NovaBrainConfiguration("https://synthetic.invalid", "x".repeat(40))
        val connection = PrimaryMemorySyncJourney.Connection(config, null)
        val wrongToken = PrimaryMemorySyncJourney.Connection(NovaBrainConfiguration(config.origin, "y".repeat(40)), null)
        val wrongOrigin = PrimaryMemorySyncJourney.Connection(NovaBrainConfiguration("https://different.invalid", config.token), null)
        var configured: PrimaryMemorySyncJourney.Connection? = connection
        var stored: JSONObject? = null
        var calls = 0
        var posts = 0
        val transport = PrimaryMemorySyncTransport { configuration, path, body, _ ->
            calls++
            assertEquals(config, configuration)
            val response = if (path == "/memory/status") {
                assertNull(body)
                JSONObject().put("status", "authenticated").put("service", "nova-memory-sync").put("protocol", 1)
                    .put("enabled", true).put("sealed_only", true).put("paid_ai", false)
            } else {
                posts++
                val raw = checkNotNull(body).decodeToString()
                assertFalse(raw.contains(marker)); assertFalse(raw.contains(config.token))
                val request = JSONObject(raw)
                when (request.getString("op")) {
                    "put" -> {
                        assertEquals(setOf("op", "stream", "generation", "revision", "sealed"), request.keys().asSequence().toSet())
                        val digest = MessageDigest.getInstance("SHA-256").digest(Base64.getDecoder().decode(request.getString("sealed")))
                            .joinToString("") { "%02x".format(it) }
                        stored = JSONObject().put("stream", request.getString("stream")).put("generation", request.getLong("generation"))
                            .put("revision", request.getLong("revision")).put("state", "active").put("digest", digest)
                            .put("sealed", request.getString("sealed"))
                        JSONObject(checkNotNull(stored).toString()).apply { remove("sealed") }
                    }
                    "read" -> JSONObject(checkNotNull(stored).toString())
                    "revoke" -> {
                        assertEquals(setOf("op", "stream"), request.keys().asSequence().toSet())
                        stored = null
                        JSONObject().put("stream", request.getString("stream")).put("generation", 1).put("revision", 1)
                            .put("state", "revoked").put("digest", JSONObject.NULL)
                    }
                    else -> error("Unknown synthetic operation")
                }
            }
            BrainResponse(200, response.toString().encodeToByteArray())
        }
        try {
            val journey = PrimaryMemorySyncJourney.syntheticFixture(space, { configured }, transport, keys)
            assertNull(PrimaryMemorySyncJourney.production(space))
            assertFalse(journey.queueFirst(PrimaryMemoryPolicy.Kind.OWNER_TASK, marker, false) { true })
            assertFalse(journey.queueFirst(PrimaryMemoryPolicy.Kind.CREDENTIAL, marker, true) { true })
            configured = null
            assertFalse(journey.queueFirst(PrimaryMemoryPolicy.Kind.OWNER_TASK, marker, true) { true })
            configured = connection
            assertTrue(journey.queueFirst(PrimaryMemoryPolicy.Kind.OWNER_TASK, marker, true) { true })
            assertEquals(0, posts)
            assertEquals(PrimaryMemorySyncJourney.Phase.PENDING, journey.phase { true })
            assertNull(journey.reviewText(false) { true })
            assertEquals(marker, journey.reviewText(true) { true })
            SpaceContext(context, access).use { next ->
                val reopened = PrimaryMemorySyncJourney.syntheticFixture(next, { configured }, transport, keys)
                assertFalse(reopened.send(false) { true }); assertEquals(0, posts)
                configured = wrongOrigin
                assertFalse(reopened.send(true) { true })
                configured = wrongToken
                assertFalse(reopened.send(true) { true })
                assertEquals(0, calls)
                configured = connection
                assertTrue(reopened.send(true) { true }); assertEquals(1, posts)
                assertEquals(PrimaryMemorySyncJourney.Phase.ACKNOWLEDGED, reopened.phase { true })
                val beforeReview = calls
                configured = wrongToken
                assertNull(reopened.reviewText(true) { true })
                assertEquals(beforeReview, calls)
                configured = connection
                assertEquals(marker, reopened.reviewText(true) { true })
                configured = null // local consent can always be retired offline
                assertTrue(reopened.revokeLocal(true) { true }); assertEquals(2, posts)
                assertEquals(PrimaryMemorySyncJourney.Phase.REVOKED, reopened.phase { true })
                assertNull(reopened.reviewText(true) { true })
                assertFalse(reopened.send(true) { true })
                val beforeRevoke = calls
                configured = wrongOrigin
                assertFalse(reopened.revokeRemote(true) { true })
                configured = wrongToken
                assertFalse(reopened.revokeRemote(true) { true })
                assertEquals(beforeRevoke, calls)
                configured = connection
                assertTrue(reopened.revokeRemote(true) { true }); assertEquals(3, posts)
                assertNull(stored)
                assertFalse(reopened.revokeRemote(true) { false }); assertEquals(3, posts)
            }
        } finally {
            space.close(); access.close(); key.fill(0)
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            store.aliases().toList().filter { it.startsWith(prefix) }.forEach(store::deleteEntry)
            root.deleteRecursively()
        }
    }
}
