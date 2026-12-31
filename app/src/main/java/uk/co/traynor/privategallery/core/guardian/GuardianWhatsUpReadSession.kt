package uk.co.traynor.privategallery.core.guardian

import org.json.JSONArray
import org.json.JSONObject
import uk.co.traynor.privategallery.launcher.WhatsUpConversationEntry
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Authenticated-reader-only acceleration for the underlying capture archive.
 * No disk sidecar with extra message bodies and no retained plaintext JSON.
 * A source stamp is supplied by GuardianCaptureStore after authenticated recovery
 * and verified against current ciphertext and deletion inputs before every use.
 * This is disposable; callers must fall back to the authoritative archive.
 */
internal class GuardianWhatsUpReadSession {
    private data class Page(val digest: String, val ciphertext: ByteArray)
    private var key: SecretKey? = null
    private var pages = emptyMap<Int, Page>()
    private var stamp: String? = null
    private var entries = emptyList<WhatsUpConversationEntry>()
    private var closed = false
    private var selectionStats: Pair<Int, Int>? = null

    private fun bucket(id: String) = id.take(2).toInt(16) % 64
    private fun hash(bytes: ByteArray) = java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
    private fun aad(bucket: Int, digest: String) = "NovaOS capture reader v1:$bucket:$digest".encodeToByteArray()

    @Synchronized
    fun replace(source: String, rows: List<JSONObject>, metadata: List<WhatsUpConversationEntry>,
        allowed: () -> Boolean): Boolean = runCatching {
        if (closed || !allowed()) return@runCatching false
        require(rows.size <= 16_384)
        val secret = key ?: KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also { key = it }
        val next = linkedMapOf<Int, Page>()
        for ((bucket, members) in rows.groupBy { bucket(it.getString("id")) }) {
            if (!allowed()) return@runCatching false
            val plain = JSONArray(members).toString().encodeToByteArray()
            try {
                val digest = hash(plain)
                val old = pages[bucket]?.takeIf { it.digest == digest }
                if (old != null) next[bucket] = old
                else {
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.ENCRYPT_MODE, secret)
                    require(cipher.iv.size == 12)
                    cipher.updateAAD(aad(bucket, digest))
                    next[bucket] = Page(digest, cipher.iv + cipher.doFinal(plain))
                }
            } finally { plain.fill(0) }
        }
        if (closed || !allowed()) return@runCatching false
        pages.forEach { (bucket, old) -> if (next[bucket] !== old) old.ciphertext.fill(0) }
        pages = next
        // Entries contain existing admitted metadata only; no list preview strings.
        entries = metadata
        stamp = source
        selectionStats = null
        true
    }.getOrDefault(false)

    internal data class Selection(val entries: List<WhatsUpConversationEntry>, val rows: List<JSONObject>,
        val decryptedPages: Int, val decodedRows: Int)

    @Synchronized
    fun select(source: String, ids: Set<String>, allowed: () -> Boolean): Selection? = runCatching {
        selectionStats = null
        if (closed || !allowed() || stamp != source) return@runCatching null
        val secret = key ?: return@runCatching null
        require(ids.size <= 16_384 && ids.all { it.matches(Regex("[a-f0-9]{64}")) })
        val rows = ArrayList<JSONObject>()
        var decryptedPages = 0
        var decodedRows = 0
        for (bucket in ids.mapTo(hashSetOf(), ::bucket)) {
            if (!allowed()) return@runCatching null
            val page = pages[bucket] ?: continue
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, page.ciphertext, 0, 12))
            cipher.updateAAD(aad(bucket, page.digest))
            val plain = cipher.doFinal(page.ciphertext, 12, page.ciphertext.size - 12)
            try {
                require(hash(plain) == page.digest)
                val array = JSONArray(plain.decodeToString())
                require(array.length() <= 16_384)
                decryptedPages++
                decodedRows += array.length()
                for (i in 0 until array.length()) {
                    val row = array.getJSONObject(i)
                    if (row.getString("id") in ids) rows += row
                }
            } finally { plain.fill(0) }
        }
        Selection(entries, rows, decryptedPages, decodedRows).takeIf { allowed() && !closed }?.also {
            selectionStats = decryptedPages to decodedRows
        }
    }.getOrNull()

    @Synchronized
    fun lastSelectionStats(): Pair<Int, Int>? = selectionStats

    @Synchronized
    fun close() {
        closed = true
        stamp = null
        selectionStats = null
        entries = emptyList()
        pages.values.forEach { it.ciphertext.fill(0) }
        pages = emptyMap()
        key = null
    }
}
