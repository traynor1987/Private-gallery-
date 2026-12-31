package uk.co.traynor.privategallery.core.guardian

import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Disposable metadata only. Neither the routing identity nor this projection
 * authorizes opening a conversation. No message bodies or AI evidence. */
internal data class GuardianWhatsUpIndexRow(
    val newestId: String, val title: String, val account: String,
    val messageAt: Long, val unreadCount: Int, val count: Int,
    val stableId: String, val arrivedAt: Long,
) {
    override fun toString() = "GuardianWhatsUpIndexRow(redacted)"
}

/**
 * Copy-on-write encrypted index. Stable conversation identities map to bounded
 * buckets; only buckets whose canonical summaries change are encrypted/written.
 * An authenticated manifest binds every page to the exact authoritative source
 * stamp. Commit the manifest last, so an interrupted refresh cannot mix revisions.
 * Old manifests can serve solely as internal reuse hints, never as UI authority.
 */
internal class GuardianWhatsUpIndex(private val file: File) {
    private val atomic = AtomicFile(file)
    private val directory = File(file.parentFile, "whats-up-index-pages-v2")
    private val maxBytes = 6 * 1024 * 1024
    private val pageName = Regex("[0-9a-f]{32}\\.enc")
    private val digestPattern = Regex("[0-9a-f]{64}")
    private data class Page(val bucket: Int, val name: String, val content: String, val cipher: String)
    private data class Manifest(val stamp: String, val pages: List<Page>)

    private fun hash(bytes: ByteArray) = java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
    private fun aad(name: String) = "NovaOS WhatsUp index v2:$name".encodeToByteArray()
    private fun bucket(stableId: String) = (stableId.hashCode() and Int.MAX_VALUE) % 32

    private fun decrypt(blob: ByteArray, key: SecretKey, name: String): ByteArray {
        require(blob.size in 29..maxBytes && blob[0] == 2.toByte())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, blob, 1, 12))
        cipher.updateAAD(aad(name))
        return cipher.doFinal(blob, 13, blob.size - 13)
    }

    private fun encrypt(plain: ByteArray, key: SecretKey, name: String): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        require(cipher.iv.size == 12)
        cipher.updateAAD(aad(name))
        return (byteArrayOf(2) + cipher.iv + cipher.doFinal(plain)).also { require(it.size <= maxBytes) }
    }

    private fun blob(target: AtomicFile): ByteArray =
        target.openRead().use { it.readNBytes(maxBytes + 1) }.also { require(it.size in 29..maxBytes) }

    private fun manifest(key: SecretKey): Manifest? = runCatching {
        val plain = decrypt(blob(atomic), key, "manifest")
        try {
            val json = JSONObject(plain.decodeToString())
            val stamp = json.getString("stamp")
            require(digestPattern.matches(stamp))
            val array = json.getJSONArray("pages")
            require(array.length() <= 32)
            val pages = List(array.length()) { i ->
                val p = array.getJSONObject(i)
                Page(p.getInt("bucket"), p.getString("name"), p.getString("content"), p.getString("cipher")).also {
                    require(it.bucket in 0..31 && pageName.matches(it.name) &&
                        digestPattern.matches(it.content) && digestPattern.matches(it.cipher))
                }
            }
            require(pages.distinctBy { it.bucket }.size == pages.size && pages.distinctBy { it.name }.size == pages.size)
            Manifest(stamp, pages)
        } finally { plain.fill(0) }
    }.getOrNull()

    private fun encodeRows(rows: List<GuardianWhatsUpIndexRow>) = JSONArray(rows.sortedBy { it.stableId }.map { row ->
        JSONObject().put("id", row.newestId).put("title", row.title.take(256))
            .put("account", row.account).put("at", row.messageAt).put("arrived", row.arrivedAt)
            .put("unread", row.unreadCount).put("count", row.count).put("stable", row.stableId)
    }).toString().encodeToByteArray()

    private fun decodeRows(plain: ByteArray, expectedBucket: Int): List<GuardianWhatsUpIndexRow> {
        val array = JSONArray(plain.decodeToString())
        require(array.length() <= 16_384)
        return List(array.length()) { i ->
            val row = array.getJSONObject(i)
            GuardianWhatsUpIndexRow(row.getString("id"), row.getString("title"), row.getString("account"),
                row.getLong("at"), row.getInt("unread"), row.getInt("count"), row.getString("stable"),
                row.getLong("arrived")).also {
                require(digestPattern.matches(it.newestId) && it.title.length in 1..256 &&
                    it.account.length in 1..64 && it.messageAt >= 0L && it.arrivedAt >= 0L &&
                    it.count in 1..16_384 && it.unreadCount in 0..it.count &&
                    it.stableId.matches(Regex("(conversation|capture):[a-f0-9]{64}")) && bucket(it.stableId) == expectedBucket)
            }
        }
    }

    fun read(key: SecretKey, stamp: String, allowed: () -> Boolean): List<GuardianWhatsUpIndexRow>? = runCatching {
        if (!allowed()) return@runCatching null
        val manifest = manifest(key)?.takeIf { it.stamp == stamp } ?: return@runCatching null
        val rows = ArrayList<GuardianWhatsUpIndexRow>()
        for (page in manifest.pages) {
            if (!allowed()) return@runCatching null
            val encrypted = blob(AtomicFile(File(directory, page.name)))
            require(hash(encrypted) == page.cipher)
            val plain = decrypt(encrypted, key, page.name)
            try {
                require(hash(plain) == page.content)
                rows += decodeRows(plain, page.bucket)
                require(rows.size <= 16_384)
            } finally { plain.fill(0) }
        }
        require(rows.distinctBy { it.newestId }.size == rows.size && rows.distinctBy { it.stableId }.size == rows.size)
        rows.sortedWith(compareByDescending<GuardianWhatsUpIndexRow> { it.messageAt }
            .thenByDescending { it.arrivedAt }.thenBy { it.newestId }).takeIf { allowed() }
    }.getOrNull()

    fun write(key: SecretKey, stamp: String, rows: List<GuardianWhatsUpIndexRow>, allowed: () -> Boolean): Boolean =
        runCatching {
            if (!allowed() || rows.size > 16_384 || !digestPattern.matches(stamp)) return@runCatching false
            require(rows.distinctBy { it.newestId }.size == rows.size && rows.distinctBy { it.stableId }.size == rows.size)
            require(directory.isDirectory || directory.mkdirs())
            val previous = manifest(key)?.pages.orEmpty().associateBy { it.bucket }
            val next = ArrayList<Page>()
            for ((bucket, members) in rows.groupBy { bucket(it.stableId) }.toSortedMap()) {
                if (!allowed()) return@runCatching false
                val plain = encodeRows(members)
                try {
                    val digest = hash(plain)
                    val old = previous[bucket]?.takeIf { page ->
                        page.content == digest && runCatching {
                            hash(blob(AtomicFile(File(directory, page.name)))) == page.cipher
                        }.getOrDefault(false)
                    }
                    if (old != null) { next += old; continue }
                    val name = UUID.randomUUID().toString().replace("-", "") + ".enc"
                    val encrypted = encrypt(plain, key, name)
                    if (!guardianGuardedAtomicWrite(AtomicFile(File(directory, name)), encrypted, allowed)) return@runCatching false
                    next += Page(bucket, name, digest, hash(encrypted))
                } finally { plain.fill(0) }
            }
            val plainManifest = JSONObject().put("stamp", stamp).put("pages", JSONArray(next.map {
                JSONObject().put("bucket", it.bucket).put("name", it.name).put("content", it.content).put("cipher", it.cipher)
            })).toString().encodeToByteArray()
            val encryptedManifest = try { encrypt(plainManifest, key, "manifest") } finally { plainManifest.fill(0) }
            if (!guardianGuardedAtomicWrite(atomic, encryptedManifest, allowed)) return@runCatching false
            // The old generation is now unreachable, including abandoned partial writes.
            val keep = next.mapTo(hashSetOf()) { it.name }
            directory.listFiles().orEmpty().filterNot { it.name in keep }.forEach { it.delete() }
            true
        }.getOrDefault(false)

    fun delete() {
        atomic.delete()
        check(!file.exists())
        check(!directory.exists() || directory.deleteRecursively())
    }
}
