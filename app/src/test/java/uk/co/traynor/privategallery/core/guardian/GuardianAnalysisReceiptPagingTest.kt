package uk.co.traynor.privategallery.core.guardian

import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GuardianAnalysisReceiptPagingTest {
    private fun rows(n: Int) = (1..n).map { i -> JSONObject().put("id", i).put("completed", false) }

    private fun page(chunk: List<JSONObject>, digest: String) =
        GuardianAnalysisReceiptPaging.Page(UUID.randomUUID().toString() + ".enc",
            chunk.size, digest, "a".repeat(64))

    @Test fun historyBeyondOldCeilingUsesStablePagesAndCompletesOnePageOnly() {
        val original = rows(8192)
        val pages = GuardianAnalysisReceiptPaging.plan(original, emptyList(), ::page)
        assertEquals(8192, pages.sumOf { it.records })
        val extended = original + JSONObject().put("id", 8193).put("completed", false)
        val newer = GuardianAnalysisReceiptPaging.plan(extended, pages, ::page)
        assertEquals(pages, newer.dropLast(1))
        assertEquals(8193, newer.sumOf { it.records })
        val amended = extended.toMutableList()
        amended[3] = JSONObject().put("id", 4).put("completed", true)
        val completed = GuardianAnalysisReceiptPaging.plan(amended, newer, ::page)
        assertNotEquals(newer[0], completed[0])
        assertEquals(newer.drop(1), completed.drop(1))
        val header = JSONObject().put("version", 2).put("receiptPagesV2", JSONArray(completed.map { it.json() }))
        assertEquals(completed, GuardianAnalysisReceiptPaging.pages(header))
    }

    @Test fun malformedDuplicateOrChangedPageDoesNotBecomeEmptyHistory() {
        val entries = rows(2)
        val cipher = byteArrayOf(1,2,3)
        val ref = GuardianAnalysisReceiptPaging.Page(UUID.randomUUID().toString() + ".enc", 2,
            GuardianAnalysisReceiptPaging.digest(entries), GuardianAnalysisReceiptPaging.digest(cipher))
        assertEquals(entries, GuardianAnalysisReceiptPaging.verifiedRows(ref, cipher) { entries })
        assertThrows(IllegalArgumentException::class.java) {
            GuardianAnalysisReceiptPaging.verifiedRows(ref, byteArrayOf(1,2,4)) { error("No decrypt after tamper") }
        }
        assertThrows(IllegalArgumentException::class.java) {
            GuardianAnalysisReceiptPaging.verifiedRows(ref, cipher) { emptyList() }
        }
        val duplicate = JSONObject().put("version", 2).put("receiptPagesV2", JSONArray(listOf(ref.json(), ref.json())))
        assertThrows(IllegalArgumentException::class.java) { GuardianAnalysisReceiptPaging.pages(duplicate) }
        assertThrows(IllegalArgumentException::class.java) {
            GuardianAnalysisReceiptPaging.Page("../other.enc", 1, "a".repeat(64), "a".repeat(64))
        }
    }
}
