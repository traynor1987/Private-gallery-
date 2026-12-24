package uk.co.traynor.privategallery.core.brain

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import uk.co.traynor.privategallery.core.home2.SpaceContext

/**
 * Synthetic-only adapter. The ciphertext/receipt record belongs to the encrypted
 * originating Primary Space; independent AndroidKeyStore HMAC marker aliases
 * reject app-file replay when keyring state itself is intact. No hardware or
 * whole-device rollback resistance is asserted. Do not activate real sync yet.
 */
internal class AndroidPrimaryMemoryOutboxWitness(private val space: SpaceContext, private val reviewed: () -> Boolean = { true }) {
    init { require(space.spaceId == "primary" && space.current()) }
    private val namespacePrefix = PREFIX + MessageDigest.getInstance("SHA-256")
        .digest(space.storageScope().encodeToByteArray()).joinToString("") { "%02x".format(it) } + "_"
    private val prefs = space.getSharedPreferences(NAMESPACE, Context.MODE_PRIVATE)

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun alias(marker: UUID) = namespacePrefix + marker.toString()
    private fun parseMarker(value: String): UUID = UUID.fromString(value).also {
        require(it.toString() == value)
    }

    private val keys = object : PrimaryMemoryDurableWitness.Keys {
        override fun markers(): Set<UUID> {
            check(space.current())
            return keyStore().aliases().toList().filter { it.startsWith(namespacePrefix) }
                .map { parseMarker(it.removePrefix(namespacePrefix)) }.toSet()
        }
        override fun create(marker: UUID) {
            check(space.current())
            val name = alias(marker)
            space.commitAuthorizedWrite {
                check(!keyStore().containsAlias(name))
                KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore").apply {
                    init(KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                        .setDigests(KeyProperties.DIGEST_SHA256).setKeySize(256).build())
                }.generateKey()
            }
        }
        override fun sign(marker: UUID, message: ByteArray): ByteArray {
            check(space.current())
            val key = keyStore().getKey(alias(marker), null) as? SecretKey ?: error("Missing memory witness")
            return Mac.getInstance("HmacSHA256").apply { init(key) }.doFinal(message)
        }
        override fun delete(marker: UUID) {
            check(space.current())
            space.commitAuthorizedWrite { keyStore().deleteEntry(alias(marker)) }
        }
    }
    private fun decodeCanonical(text: String, limit: Int): ByteArray {
        require(text.length <= 4 * ((limit + 2) / 3))
        val value = Base64.getDecoder().decode(text)
        try {
            require(value.size <= limit && Base64.getEncoder().encodeToString(value) == text)
            return value
        } catch (failure: Exception) { value.fill(0); throw failure }
    }
    private val disk = object : PrimaryMemoryDurableWitness.Disk {
        override fun read(): PrimaryMemoryDurableWitness.Record? {
            check(space.current())
            val values = prefs.all
            if (values.isEmpty()) return null
            require(values.keys == setOf("marker", "revision", "retired", "opaque", "proof"))
            val marker = parseMarker(values["marker"] as String)
            val revision = values["revision"] as Long
            val retired = values["retired"] as Boolean
            val payload = decodeCanonical(values["opaque"] as String, PrimaryMemoryDurableWitness.MAX_PAYLOAD)
            try {
                val proof = decodeCanonical(values["proof"] as String, 32)
                try { return PrimaryMemoryDurableWitness.Record(marker, revision, retired, payload, proof) }
                finally { proof.fill(0) }
            } finally { payload.fill(0) }
        }
        override fun write(record: PrimaryMemoryDurableWitness.Record): Boolean {
            check(space.current())
            val payload = record.payload()
            val proof = record.proof()
            try {
                // The independent key is staged before this encrypted commit.
                // Avoid lock inversion: SpaceContext's own editor captures/commits its lease.
                return prefs.edit().putString("marker", record.marker().toString())
                    .putLong("revision", record.revision()).putBoolean("retired", record.retired())
                    .putString("opaque", Base64.getEncoder().encodeToString(payload))
                    .putString("proof", Base64.getEncoder().encodeToString(proof)).commit() && space.current()
            } finally { payload.fill(0); proof.fill(0) }
        }
    }

    private val witness = PrimaryMemoryDurableWitness(keys, disk) { space.current() && reviewed() }
    // No network or automatic restore call sites. Only typed synthetic outbox operations.
    fun outbox(): PrimaryMemoryDurableOutbox = PrimaryMemoryDurableOutbox(witness)

    companion object {
        internal const val NAMESPACE = "nova-primary-memory-outbox-synthetic-v1"
        internal const val PREFIX = "nova_c02_witness_v1_"
    }
}

