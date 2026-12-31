package uk.co.traynor.privategallery.core.guardian

import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Disposable, minimal list projection. No message body, evidence, contact alias or
 * authorization token is persisted. The newest capture ID is resolved against the
 * authoritative archive after selection, never used directly to authorize a thread. */
internal data class GuardianWhatsUpIndexRow(
    val newestId: String, val title: String, val account: String,
    val messageAt: Long, val unreadCount: Int, val count: Int,
) {
    override fun toString() = "GuardianWhatsUpIndexRow(redacted)"
}

/** Uses the existing Guardian archive key with distinct AAD. A restored/replaced
 * key or changed encrypted source invalidates the projection. Not a backup source. */
internal class GuardianWhatsUpIndex(private val file: File) {
    private val atomic = AtomicFile(file)
    private val maxBytes = 6 * 1024 * 1024
    private fun aad(stamp: String) = "NovaOS WhatsUp index v1:$stamp".encodeToByteArray()

    fun read(key: SecretKey, stamp: String, allowed: () -> Boolean): List<GuardianWhatsUpIndexRow>? = runCatching {
        if (!allowed()) return@runCatching null
        val blob = try { atomic.openRead().use { it.readNBytes(maxBytes + 1) } }
            catch (_: FileNotFoundException) { return@runCatching null }
        require(blob.size in 29..maxBytes && blob[0] == 1.toByte())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, blob, 1, 12))
        cipher.updateAAD(aad(stamp))
        val plain = cipher.doFinal(blob, 13, blob.size - 13)
        try {
            if (!allowed()) return@runCatching null
            val array = JSONArray(plain.decodeToString())
            require(array.length() <= 16_384)
            List(array.length()) { i ->
                val row = array.getJSONObject(i)
                GuardianWhatsUpIndexRow(row.getString("id"), row.getString("title"), row.getString("account"),
                    row.getLong("at"), row.getInt("unread"), row.getInt("count")).also {
                    require(it.newestId.matches(Regex("[a-f0-9]{64}")) && it.title.length in 1..256 &&
                        it.account.length in 1..64 && it.messageAt >= 0L && it.unreadCount in 0..it.count &&
                        it.count in 1..16_384)
                }
            }.takeIf { rows -> allowed() && rows.distinctBy { it.newestId }.size == rows.size }
        } finally { plain.fill(0) }
    }.getOrNull()

    fun write(key: SecretKey, stamp: String, rows: List<GuardianWhatsUpIndexRow>, allowed: () -> Boolean): Boolean =
        runCatching {
            if (!allowed() || rows.size > 16_384) return@runCatching false
            val plain = JSONArray(rows.map { row ->
                JSONObject().put("id", row.newestId).put("title", row.title.take(256))
                    .put("account", row.account).put("at", row.messageAt)
                    .put("unread", row.unreadCount).put("count", row.count)
            }).toString().encodeToByteArray()
            val encrypted = try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                require(cipher.iv.size == 12)
                cipher.updateAAD(aad(stamp))
                byteArrayOf(1) + cipher.iv + cipher.doFinal(plain)
            } finally { plain.fill(0) }
            if (!allowed() || encrypted.size > maxBytes) return@runCatching false
            guardianGuardedAtomicWrite(atomic, encrypted, allowed)
        }.getOrDefault(false)
}
