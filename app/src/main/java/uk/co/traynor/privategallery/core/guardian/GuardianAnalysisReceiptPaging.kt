package uk.co.traynor.privategallery.core.guardian

import java.security.MessageDigest
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** The encrypted ledger header authenticates the ordered, immutable encrypted receipt pages.
 * A page is an I/O unit, never a request quota. Missing or modified pages fail closed. */
internal object GuardianAnalysisReceiptPaging {
    const val PAGE_RECORDS = 256
    private val hex = Regex("[a-f0-9]{64}")
    private val pageFile = Regex("[a-f0-9-]{36}\\.enc")

    data class Page(val file: String, val records: Int, val plainSha256: String, val cipherSha256: String) {
        init {
            require(file.matches(pageFile) && UUID.fromString(file.removeSuffix(".enc")).toString() + ".enc" == file)
            require(records in 1..PAGE_RECORDS && plainSha256.matches(hex) && cipherSha256.matches(hex))
        }
        fun json() = JSONObject().put("file", file).put("records", records)
            .put("plainSha256", plainSha256).put("cipherSha256", cipherSha256)
    }

    fun digest(bytes: ByteArray): String =
        java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))

    fun digest(rows: List<JSONObject>): String {
        val bytes = JSONArray(rows).toString().toByteArray(Charsets.UTF_8)
        return try { digest(bytes) } finally { bytes.fill(0) }
    }

    fun pages(header: JSONObject): List<Page> {
        require(header.getInt("version") == 2)
        val entries = header.getJSONArray("receiptPagesV2")
        val result = List(entries.length()) {
            val value = entries.getJSONObject(it)
            require(value.keys().asSequence().toSet() == setOf("file", "records", "plainSha256", "cipherSha256"))
            Page(value.getString("file"), value.getInt("records"),
                value.getString("plainSha256"), value.getString("cipherSha256"))
        }
        require(result.map { it.file }.distinct().size == result.size)
        require(result.dropLast(1).all { it.records == PAGE_RECORDS })
        return result
    }

    /** Reuse exact prior pages; append or completion rewrites only the changed page(s).
     * Storage and authenticated header publication belong to the caller. */
    fun plan(rows: List<JSONObject>, previous: List<Page>, write: (List<JSONObject>, String) -> Page): List<Page> =
        rows.chunked(PAGE_RECORDS).mapIndexed { index, chunk ->
            val sha = digest(chunk)
            previous.getOrNull(index)?.takeIf { it.records == chunk.size && it.plainSha256 == sha }
                ?: write(chunk, sha).also { require(it.records == chunk.size && it.plainSha256 == sha) }
        }

    fun verifiedRows(page: Page, cipher: ByteArray, decrypt: (ByteArray) -> List<JSONObject>): List<JSONObject> {
        require(digest(cipher) == page.cipherSha256) { "Nova receipt page ciphertext differs" }
        return decrypt(cipher).also { rows ->
            require(rows.size == page.records && digest(rows) == page.plainSha256) { "Nova receipt page contents differ" }
        }
    }
}
