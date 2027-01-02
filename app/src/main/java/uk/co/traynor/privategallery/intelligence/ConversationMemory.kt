package uk.co.traynor.privategallery.intelligence

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.AssistantProviderSelection
import uk.co.traynor.privategallery.core.companion.CompanionLocalIntent
import uk.co.traynor.privategallery.core.companion.CompanionLocalRefreshCodec

/** Stored provider binding is a contextual fingerprint, never a grant or credential.
 * Only the live exact selection can make a saved cloud turn eligible for review. */
internal object ConversationMemoryCodec {
    private fun fingerprint(choice: AssistantProviderChoice): String {
        val values = JSONArray(listOf(choice.provider.name, choice.selectionRevision,
            choice.connectionRevision, choice.manualAccess.decision()?.name, choice.manualAccess.revision()))
        return MessageDigest.getInstance("SHA-256").digest(values.toString().toByteArray())
            .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    }

    fun encode(exchange: IntelligenceExchange): JSONObject = JSONObject()
        .put("question", exchange.question).put("answer", exchange.answer).put("cloud", exchange.cloud)
        .apply { if (exchange.cloud) exchange.providerChoice?.let { put("binding", fingerprint(it)) } }

    fun decode(row: JSONObject, current: AssistantProviderChoice?): IntelligenceExchange {
        val question = row.get("question") as String
        val answer = row.get("answer") as String
        val cloud = row.get("cloud") as Boolean
        val matching = current?.takeIf {
            cloud && it.manualAccess.allowsReview() && row.opt("binding") == fingerprint(it)
        }
        return IntelligenceExchange(question, answer, cloud, matching)
    }

    const val LEGACY_LIMIT = 8
    const val LIMIT = 32
    const val CONTEXT_LIMIT = 8
    data class Transcript(val id: String, val exchanges: List<IntelligenceExchange>)
    fun fresh(exchanges: List<IntelligenceExchange> = emptyList()) =
        Transcript(UUID.randomUUID().toString(), exchanges.takeLast(LIMIT))
    fun encode(transcript: Transcript): ByteArray = JSONObject()
        .put("version", if (transcript.exchanges.size > LEGACY_LIMIT) 2 else 1)
        .put("owner", "launcher").put("id", transcript.id)
        .put("exchanges", JSONArray(transcript.exchanges.takeLast(LIMIT).map { row ->
            require(row.question.length in 1..ASSISTANT_QUESTION_LIMIT && row.answer.length in 1..4000)
            encode(row)
        })).toString().toByteArray()
    fun decode(bytes: ByteArray, current: AssistantProviderChoice?): Transcript {
        val json = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
        val version = json.get("version")
        require((version == 1 || version == 2) && json.get("owner") == "launcher")
        require(json.keys().asSequence().toSet() == setOf("version", "owner", "id", "exchanges"))
        val id = json.getString("id")
        require(UUID.fromString(id).toString() == id)
        val rows = json.getJSONArray("exchanges")
        require(rows.length() <= if (version == 1) LEGACY_LIMIT else LIMIT)
        require(version == 1 || rows.length() > LEGACY_LIMIT)
        val exchanges = List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            require(row.keys().asSequence().all { it in setOf("question", "answer", "cloud", "binding") })
            if (row.has("binding")) require((row.get("binding") as? String)?.matches(Regex("[0-9a-f]{64}")) == true)
            decode(row, current).also {
                require(it.question.length in 1..ASSISTANT_QUESTION_LIMIT && it.answer.length in 1..4000)
            }
        }
        return Transcript(id, exchanges)
    }
}

internal class StaleConversationThreadException : IllegalStateException("Conversation was deleted or replaced.")

/** Owner-entered launcher/Companion dialogue only, never Primary or Hidden records.
 * Separate device-local Keystore key, AEAD and noBackupFilesDir. No platform backup,
 * cloud sync, silent consent, session grant or credentials are contained here. */
internal class LauncherConversationMemory(context: Context, private val allowed: () -> Boolean) {
    private val app = context.applicationContext
    private val file = AtomicFile(File(app.noBackupFilesDir, "nova-launcher-conversation-v1.enc"))
    private val aad = "nova-launcher-conversation-v1:launcher".toByteArray()
    // Local refresh state is deliberately outside the dialogue/portable backup.
    // It stores only one recognised intent enum, never any local answer or source.
    private val refreshFile = AtomicFile(File(app.noBackupFilesDir, "nova-launcher-local-refresh-v1.enc"))
    private val refreshAad = "nova-launcher-local-refresh-v1:launcher".toByteArray()
    private fun verify() = check(allowed() && intelligencePrivateAllowed(app))

    fun load(): ConversationMemoryCodec.Transcript? = synchronized(lock) { read() }

    fun loadLocalRefresh(expected: String): CompanionLocalIntent? = synchronized(lock) {
        verify()
        if (read()?.id != expected) return@synchronized null
        val intent = runCatching {
            val encrypted = refreshFile.openRead().use { input ->
                require(refreshFile.baseFile.length() in 29L..128L)
                input.readBytes().also { require(it.size in 29..128) }
            }
            val plain = try {
                Cipher.getInstance("AES/GCM/NoPadding").run {
                    init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, encrypted.copyOfRange(0, 12)))
                    updateAAD(refreshAad)
                    doFinal(encrypted, 12, encrypted.size - 12)
                }
            } finally { encrypted.fill(0) }
            try { CompanionLocalRefreshCodec.decode(plain, expected) }
            finally { plain.fill(0) }
        }.getOrNull()
        verify()
        intent
    }

    /** Same live authority, exact thread and serialization lock as opted-in
     * launcher memory. No sidecar write is admitted without that actual thread. */
    fun saveLocalRefresh(expected: String, intent: CompanionLocalIntent?) = synchronized(lock) {
        verify()
        check(read()?.id == expected)
        if (intent == null) {
            clearLocalRefresh()
            return@synchronized
        }
        val plain = CompanionLocalRefreshCodec.encode(expected, intent)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val encrypted = try {
            cipher.init(Cipher.ENCRYPT_MODE, key(create = false))
            cipher.updateAAD(refreshAad)
            cipher.doFinal(plain)
        } finally { plain.fill(0) }
        try {
            verify()
            val stream = refreshFile.startWrite()
            try {
                stream.write(cipher.iv)
                stream.write(encrypted)
                verify()
                refreshFile.finishWrite(stream)
            } catch (error: Throwable) {
                refreshFile.failWrite(stream)
                throw error
            }
        } finally { encrypted.fill(0) }
        // AtomicFile may log a sync/rename failure without throwing. Do not claim a
        // remembered intent unless the authenticated exact value is readable again.
        check(loadLocalRefresh(expected) == intent)
    }

    private fun clearLocalRefresh() {
        verify()
        refreshFile.delete()
        val base = refreshFile.baseFile
        check(listOf(base, File(base.path + ".bak"), File(base.path + ".new")).none { it.exists() })
    }

    /** The authenticated Primary backup coordinator supplies an independent live
     * admission callback. A portable copy contains dialogue only, never a provider
     * binding, device key, credentials, or reusable authorization. */
    fun exportPortable(): ByteArray? = synchronized(lock) {
        val prior = read()?.takeIf { it.exchanges.isNotEmpty() } ?: return@synchronized null
        verify()
        ConversationMemoryCodec.encode(prior.copy(exchanges = prior.exchanges.map { it.copy(providerChoice = null) }))
    }

    /** Explicit Primary restore may create a fresh thread but cannot overwrite
     * an existing nonempty transcript. Imported exchanges are display-only context. */
    fun restorePortable(bytes: ByteArray): Int = synchronized(lock) {
        verify()
        require(bytes.size in 1..PORTABLE_MAX_BYTES)
        val imported = ConversationMemoryCodec.decode(bytes, null)
        require(imported.exchanges.isNotEmpty())
        require(read()?.exchanges.isNullOrEmpty()) { "Existing launcher chat must be deleted before importing." }
        write(ConversationMemoryCodec.fresh(imported.exchanges))
        imported.exchanges.size
    }

    /** Only an explicit owner tap may enable or delete persistent dialogue. */
    fun enable(): ConversationMemoryCodec.Transcript = synchronized(lock) {
        read() ?: ConversationMemoryCodec.fresh().also(::write)
    }
    fun disable() = synchronized(lock) {
        verify()
        file.delete()
        check(!file.baseFile.exists())
        clearLocalRefresh()
    }
    fun newChat(expected: String): ConversationMemoryCodec.Transcript? = synchronized(lock) {
        val prior = read() ?: return@synchronized null
        if (prior.id != expected) return@synchronized prior
        ConversationMemoryCodec.fresh().also(::write).also { clearLocalRefresh() }
    }
    fun append(expected: String, exchange: IntelligenceExchange): ConversationMemoryCodec.Transcript = synchronized(lock) {
        val prior = read() ?: throw StaleConversationThreadException()
        if (prior.id != expected) throw StaleConversationThreadException()
        val next = prior.copy(exchanges = (prior.exchanges + exchange).takeLast(ConversationMemoryCodec.LIMIT))
        // A completed ordinary owner turn supersedes the local follow-up target.
        clearLocalRefresh()
        write(next)
        // AtomicFile may log a sync/rename failure without throwing. Return only
        // authenticated read-back; provider binding can be removed by live revocation.
        val committed = read() ?: throw StaleConversationThreadException()
        if (committed.id != next.id) throw StaleConversationThreadException()
        check(committed.exchanges.map { it.copy(providerChoice = null) } ==
            next.exchanges.map { it.copy(providerChoice = null) })
        committed
    }
    private fun read(): ConversationMemoryCodec.Transcript? {
        verify()
        val encrypted = try { file.openRead().use { input ->
            require(file.baseFile.length() in 29..MAX_BYTES.toLong())
            input.readBytes().also { require(it.size in 29..MAX_BYTES) }
        } } catch (missing: java.io.FileNotFoundException) {
            if (file.baseFile.exists()) throw missing else return null
        }
        val plain = try {
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, encrypted.copyOfRange(0, 12)))
                updateAAD(aad)
                doFinal(encrypted, 12, encrypted.size - 12)
            }
        } finally { encrypted.fill(0) }
        return try {
            val choice = runCatching { AssistantProviderSelection(app).choice() }.getOrNull()
            ConversationMemoryCodec.decode(plain, choice).also { verify() }
        } finally { plain.fill(0) }
    }
    private fun write(transcript: ConversationMemoryCodec.Transcript) {
        verify()
        val plain = ConversationMemoryCodec.encode(transcript)
        require(plain.size <= MAX_BYTES - 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val encrypted = try {
            cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
            cipher.updateAAD(aad)
            cipher.doFinal(plain)
        } finally { plain.fill(0) }
        try {
            verify()
            val stream = file.startWrite()
            try {
                stream.write(cipher.iv)
                stream.write(encrypted)
                verify()
                file.finishWrite(stream)
            } catch (error: Throwable) {
                file.failWrite(stream)
                throw error
            }
        } finally { encrypted.fill(0) }
    }
    private fun key(create: Boolean): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keys.containsAlias(ALIAS)) return keys.getKey(ALIAS, null) as? SecretKey
            ?: error("Conversation key unavailable")
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
        }.generateKey()
    }
    companion object {
        private val lock = Any()
        private const val ALIAS = "private-gallery-launcher-conversation-v1"
        const val PORTABLE_MAX_BYTES = 1024 * 1024 - 28
        private const val MAX_BYTES = PORTABLE_MAX_BYTES + 28
    }
}

