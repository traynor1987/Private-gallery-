package uk.co.traynor.privategallery.core.backup

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisLedger
import uk.co.traynor.privategallery.core.brain.AutomaticMessageReceipt
import uk.co.traynor.privategallery.core.brain.CloudLesson
import java.util.UUID

class PortableNovaMessageMemoryTest {
    private fun receipt(key: String, completed: Boolean = true) = AutomaticMessageReceipt(
        UUID.randomUUID().toString(), setOf(key.repeat(64)), UUID.randomUUID().toString(), 12L, completed)
    private fun memory(receipt: AutomaticMessageReceipt) = PortableNovaMessageMemory(listOf(receipt),
        listOf(PortableNovaAdvisory(receipt.sourceKeys.single(), receipt, AssistantProvider.OPENAI_GATEWAY,
            CloudLesson("LOW_RISK", emptyList(), "LOW", "A fictional shopping request", null), setOf("SHOPPING"))))

    @Test fun roundTripHasNoConsentCredentialsOrCurrentProviderRevision() {
        val original = memory(receipt("a"))
        val encoded = original.encode()
        try {
            val root = JSONObject(encoded.decodeToString())
            assertEquals(setOf("version", "receipts", "advisories"), root.keys().asSequence().toSet())
            assertEquals(original, PortableNovaMessageMemory.decode(encoded))
            assertFalse(encoded.decodeToString().contains("connectionRevision"))
            assertFalse(encoded.decodeToString().contains("deferredIncomingV1"))
            assertFalse(encoded.decodeToString().contains("conversationIds"))
        } finally { encoded.fill(0) }
    }

    @Test fun importedReceiptsDoNotPromoteDestinationUncertainOrReplaceExisting() {
        val completed = receipt("a")
        val uncertain = completed.copy(completed = false)
        val existing = receipt("b", false)
        val restored = memory(completed).mergedReceipts(listOf(uncertain, existing))
        assertEquals(listOf(uncertain, existing), restored)
        assertNull(AutomaticMessageAnalysisLedger(receipts = restored).scope)
    }

    @Test fun rejectAmbiguousSourceOrReceiptCollision() {
        val source = receipt("a")
        val original = memory(source)
        assertThrows(IllegalArgumentException::class.java) { original.mergedReceipts(listOf(receipt("a"))) }
        assertThrows(IllegalArgumentException::class.java) { original.mergedReceipts(listOf(source.copy(reservedMicroUsd = 20L))) }
        assertEquals(listOf(source), original.mergedReceipts(listOf(source)))
    }

    @Test fun unknownCannotCarryAnAdvisoryAndInjectedAuthorityFailsDecode() {
        val unknown = receipt("a", false)
        assertThrows(IllegalArgumentException::class.java) { memory(unknown) }
        val original = memory(receipt("a"))
        val bytes = original.encode()
        try {
            val injected = JSONObject(bytes.decodeToString()).put("scope", JSONObject()).toString().encodeToByteArray()
            try { assertThrows(IllegalArgumentException::class.java) { PortableNovaMessageMemory.decode(injected) } }
            finally { injected.fill(0) }
        } finally { bytes.fill(0) }
    }

    @Test fun memorySectionOnlyPrimaryAndReaderSix() {
        val entries = setOf(BackupPolicy.NOVA_MEMORY_ENTRY)
        assertEquals(6, BackupPolicy.readerFor(entries,"primary"))
        assertEquals("2.6.5",BackupPolicy.minimumVersion(6))
        assertThrows(IllegalArgumentException::class.java) { BackupPolicy.readerFor(entries,"hidden") }
    }
}