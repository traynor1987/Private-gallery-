package uk.co.traynor.privategallery.intelligence

import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.ManualAssistantAccessPolicy

class ConversationMemoryCodecTest {
    private val choice = AssistantProviderChoice(AssistantProvider.NOVA_BRAIN,
        UUID.randomUUID().toString(), UUID.randomUUID().toString())

    @Test fun rememberedReplyOnlyRebindsToIdenticalLiveProviderChoice() {
        val row = IntelligenceExchange("My fictional cat is Plinko.", "Hello, Plinko!", true, choice)
        val original = ConversationMemoryCodec.fresh(listOf(row))
        val bytes = ConversationMemoryCodec.encode(original)
        assertEquals(original, ConversationMemoryCodec.decode(bytes, choice))
        assertNull(ConversationMemoryCodec.decode(bytes, null).exchanges.single().providerChoice)
        for (changed in listOf(
            choice.copy(provider = AssistantProvider.OPENAI_GATEWAY),
            choice.copy(selectionRevision = UUID.randomUUID().toString()),
            choice.copy(connectionRevision = UUID.randomUUID().toString()),
            choice.copy(manualAccess = ManualAssistantAccessPolicy.fresh(ManualAssistantAccessPolicy.Decision.DENY)),
            choice.copy(manualAccess = ManualAssistantAccessPolicy.fresh(ManualAssistantAccessPolicy.Decision.ASK_EVERY_TIME)),
        )) assertNull(ConversationMemoryCodec.decode(bytes, changed).exchanges.single().providerChoice)
    }

    @Test fun portableOrLegacyRowsRemainDisplayOnlyEvenWhenProviderMatches() {
        val row = IntelligenceExchange("Synthetic owner", "Synthetic response", true, choice)
        val stripped = row.copy(providerChoice = null)
        val bytes = ConversationMemoryCodec.encode(ConversationMemoryCodec.fresh(listOf(stripped)))
        assertFalse(bytes.decodeToString().contains("binding"))
        assertEquals(stripped, ConversationMemoryCodec.decode(bytes, choice).exchanges.single())
        val legacy = JSONObject().put("question", row.question).put("answer", row.answer).put("cloud", true)
        assertEquals(stripped, ConversationMemoryCodec.decode(legacy, choice))
    }

    @Test fun expandedConversationHasDistinctVersionAndPreservesLegacyRows() {
        val rows = (0..31).map { IntelligenceExchange("Synthetic question $it", "Synthetic answer") }
        val old = ConversationMemoryCodec.encode(ConversationMemoryCodec.fresh(rows.take(8)))
        assertEquals(1, JSONObject(old.decodeToString()).getInt("version"))
        assertEquals(rows.take(8), ConversationMemoryCodec.decode(old,null).exchanges)
        val expanded = ConversationMemoryCodec.encode(ConversationMemoryCodec.fresh(rows))
        assertEquals(2, JSONObject(expanded.decodeToString()).getInt("version"))
        assertEquals(rows, ConversationMemoryCodec.decode(expanded,null).exchanges)
        val downgrade = JSONObject(expanded.decodeToString()).put("version",1).toString().toByteArray()
        assertTrue(runCatching { ConversationMemoryCodec.decode(downgrade,null) }.isFailure)
        assertEquals(8,ConversationMemoryCodec.CONTEXT_LIMIT)
    }

    @Test fun boundAndOwnerAreValidated() {
        val rows = (0..39).map { IntelligenceExchange("Synthetic question $it", "Synthetic answer") }
        val transcript = ConversationMemoryCodec.fresh(rows)
        val bytes = ConversationMemoryCodec.encode(transcript)
        assertEquals(rows.takeLast(ConversationMemoryCodec.LIMIT), ConversationMemoryCodec.decode(bytes, choice).exchanges)
        val wrongOwner = JSONObject(bytes.decodeToString()).put("owner", "hidden").toString().toByteArray()
        assertTrue(runCatching { ConversationMemoryCodec.decode(wrongOwner, choice) }.isFailure)
        assertTrue(runCatching {
            ConversationMemoryCodec.encode(ConversationMemoryCodec.fresh(listOf(
                IntelligenceExchange("x".repeat(601), "synthetic response"))))
        }.isFailure)
    }
}
