package uk.co.traynor.privategallery.core.backup

import org.json.JSONArray
import org.json.JSONObject
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisLedger
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisPolicy
import uk.co.traynor.privategallery.core.brain.AutomaticMessageReceipt
import uk.co.traynor.privategallery.core.brain.CloudLesson

/** Advisory metadata only; deliberately no source bodies, credentials, provider revisions,
 * current scope, consent, pending queue, or remote request authority. */
internal data class PortableNovaAdvisory(
    val captureId: String, val receipt: AutomaticMessageReceipt, val provider: AssistantProvider,
    val lesson: CloudLesson, val intents: Set<String>,
) {
    init {
        require(receipt.completed && captureId in receipt.sourceKeys && provider != AssistantProvider.LOCAL_ONLY)
        require(intents.all { it in AutomaticMessageAnalysisPolicy.intents })
    }
    override fun toString() = "PortableNovaAdvisory(redacted)"
}

/** Strict, bounded authenticated archive section. Imported receipts are dedup history, not consent. */
internal data class PortableNovaMessageMemory(
    val receipts: List<AutomaticMessageReceipt>, val advisories: List<PortableNovaAdvisory>,
) {
    init {
        AutomaticMessageAnalysisLedger(receipts = receipts)
        val byRequest = receipts.associateBy { it.requestId }
        require(advisories.size <= receipts.size &&
            advisories.map { it.captureId }.distinct().size == advisories.size &&
            advisories.map { it.receipt.requestId }.distinct().size == advisories.size &&
            advisories.all { byRequest[it.receipt.requestId] == it.receipt })
    }
    override fun toString() = "PortableNovaMessageMemory(redacted)"

    fun encode(): ByteArray = JSONObject().put("version", 1)
        .put("receipts", JSONArray(receipts.map(::receiptJson)))
        .put("advisories", JSONArray(advisories.map(::advisoryJson)))
        .toString().encodeToByteArray().also {
            if (it.size > MAX_BYTES) { it.fill(0); error("Nova memory archive exceeds limit") }
        }

    /** Preserve destination history exactly. Unknown outcomes are never promoted by import.
     * Ambiguous overlaps fail closed, and no completed or uncertain receipt is evicted. */
    fun mergedReceipts(existing: List<AutomaticMessageReceipt>): List<AutomaticMessageReceipt> {
        AutomaticMessageAnalysisLedger(receipts = existing)
        val byRequest = existing.associateBy { it.requestId }.toMutableMap()
        val keys = existing.flatMap { it.sourceKeys }.toHashSet()
        val merged = existing.toMutableList()
        for (receipt in receipts) {
            val previous = byRequest[receipt.requestId]
            if (previous != null) {
                require(previous.copy(completed = false) == receipt.copy(completed = false)) { "Conflicting receipt identity" }
                continue
            }
            require(receipt.sourceKeys.none { it in keys }) { "Conflicting source receipt" }
            keys.addAll(receipt.sourceKeys)
            byRequest[receipt.requestId] = receipt
            merged.add(receipt)
        }
        return AutomaticMessageAnalysisLedger(receipts = merged).receipts
    }

    companion object {
        const val MAX_BYTES = 12 * 1024 * 1024
        fun decode(bytes: ByteArray): PortableNovaMessageMemory {
            require(bytes.size in 1..MAX_BYTES)
            val root = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
            exact(root, "version", "receipts", "advisories")
            require(root.get("version") == 1)
            val receiptArray = root.getJSONArray("receipts")
            require(receiptArray.length() <= AutomaticMessageAnalysisLedger.MAX_RECEIPTS)
            val receipts = List(receiptArray.length()) { receipt(receiptArray.getJSONObject(it)) }
            AutomaticMessageAnalysisLedger(receipts = receipts)
            val byRequest = receipts.associateBy { it.requestId }
            val advisoryArray = root.getJSONArray("advisories")
            require(advisoryArray.length() <= receipts.size)
            val advisories = List(advisoryArray.length()) {
                val json = advisoryArray.getJSONObject(it)
                val receipt = checkNotNull(byRequest[string(json, "requestId")])
                advisory(json, receipt)
            }
            return PortableNovaMessageMemory(receipts, advisories)
        }

        fun advisoryJson(value: PortableNovaAdvisory): JSONObject = JSONObject()
            .put("captureId", value.captureId).put("requestId", value.receipt.requestId)
            .put("provider", value.provider.name).put("lesson", value.lesson.json().put("usage_cost_micro_usd", JSONObject.NULL))
            .put("intents", JSONArray(value.intents.sorted()))

        fun advisory(json: JSONObject, receipt: AutomaticMessageReceipt): PortableNovaAdvisory {
            exact(json, "captureId", "requestId", "provider", "lesson", "intents")
            require(string(json, "requestId") == receipt.requestId)
            val lesson = json.getJSONObject("lesson")
            exact(lesson, "assessment", "patterns", "uncertainty", "summary", "usage_cost_micro_usd")
            require(lesson.isNull("usage_cost_micro_usd"))
            val intents = strings(json.getJSONArray("intents"), AutomaticMessageAnalysisPolicy.intents.size)
            return PortableNovaAdvisory(string(json, "captureId"), receipt,
                AssistantProvider.valueOf(string(json, "provider")), CloudLesson.fromStored(lesson), intents)
        }

        private fun receiptJson(value: AutomaticMessageReceipt): JSONObject = JSONObject()
            .put("scopeId", value.scopeId).put("requestId", value.requestId)
            .put("sourceKeys", JSONArray(value.sourceKeys.sorted())).put("reservedMicroUsd", value.reservedMicroUsd)
            .put("completed", value.completed)

        private fun receipt(value: JSONObject): AutomaticMessageReceipt {
            exact(value, "scopeId", "requestId", "sourceKeys", "reservedMicroUsd", "completed")
            val amount = value.get("reservedMicroUsd")
            require(amount is Int || amount is Long)
            val completed = value.get("completed")
            require(completed is Boolean)
            return AutomaticMessageReceipt(string(value, "scopeId"), strings(value.getJSONArray("sourceKeys"), 2),
                string(value, "requestId"), (amount as Number).toLong(), completed)
        }

        private fun exact(value: JSONObject, vararg keys: String) {
            require(value.keys().asSequence().toSet() == keys.toSet())
        }
        private fun string(value: JSONObject, key: String): String = value.get(key) as String
        private fun strings(array: JSONArray, max: Int): Set<String> {
            require(array.length() <= max)
            return List(array.length()) { array.get(it) as String }.toSet().also { require(it.size == array.length()) }
        }
    }
}

/** Counts only; never reports source IDs, summaries or sender identities in backup history. */
internal data class NovaMemoryRestoreResult(val addedReceipts: Int, val attachedAdvisories: Int, val skippedAdvisories: Int)
