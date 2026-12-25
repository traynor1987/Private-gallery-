package uk.co.traynor.privategallery.launcher

import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice

class RemoteMessageConsentTest {
    private val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "selection", "connection")

    @Test fun changedProviderOrInboxCannotBroadenGrant() {
        val reviewed = RemoteGrantSelection(choice, setOf("conversation-a"))
        assertTrue(reviewed.matches(choice, setOf("conversation-a")))
        assertFalse(reviewed.matches(choice.copy(connectionRevision = "new"), setOf("conversation-a")))
        assertFalse(reviewed.matches(choice.copy(selectionRevision = "new"), setOf("conversation-a")))
        assertFalse(reviewed.matches(choice, setOf("conversation-a", "newly-captured")))
        assertFalse(reviewed.matches(choice, emptySet()))
        assertFalse(reviewed.matches(null, setOf("conversation-a")))
    }

    @Test fun historicalRunAndResumeCannotSilentlyExpandReviewedIds() {
        val reviewed = RemoteHistorySelection("scope-a", listOf("capture-a", "capture-b"))
        assertTrue(reviewed.matches("scope-a", listOf("capture-a", "capture-b"), emptyList()))
        assertFalse(reviewed.matches("scope-a", listOf("capture-a", "capture-b", "new"), emptyList()))
        assertTrue(reviewed.matches("scope-a", listOf("capture-a", "capture-b", "new"), listOf("capture-b")))
        assertFalse(reviewed.matches("scope-a", listOf("capture-a", "capture-b", "new"), listOf("new")))
        assertFalse(reviewed.matches("scope-b", listOf("capture-a", "capture-b"), listOf("capture-b")))
        assertFalse(reviewed.matches(null, listOf("capture-a", "capture-b"), listOf("capture-b")))
    }

    @Test fun emptySelectionCannotAuthorizeAReview() {
        assertFalse(RemoteGrantSelection(choice, emptySet()).matches(choice, emptySet()))
        assertFalse(RemoteHistorySelection("scope", emptyList()).matches("scope", emptyList(), emptyList()))
    }
}
