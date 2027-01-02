package uk.co.traynor.privategallery.core.companion

import org.junit.Assert.*
import org.junit.Test

class CompanionLocalQueryTest {
    @Test fun localQuestionsAndRefreshNeverNeedCloudRouting() {
        assertEquals(CompanionLocalIntent.MESSAGES, CompanionLocalQuery.intent("How many unread messages?", null))
        assertEquals(CompanionLocalIntent.MISSED, CompanionLocalQuery.intent("What have I missed?", null))
        assertEquals(CompanionLocalIntent.MISSED_TODAY, CompanionLocalQuery.intent("What have I missed today?", null))
        assertEquals(CompanionLocalIntent.MESSAGES_TODAY, CompanionLocalQuery.intent("Any unread messages today?", null))
        assertEquals(CompanionLocalIntent.MISSED_TODAY, CompanionLocalQuery.intent("Now?", CompanionLocalIntent.MISSED_TODAY))
        assertEquals(CompanionLocalIntent.TODAY, CompanionLocalQuery.intent("What's happening today?", null))
        assertEquals(CompanionLocalIntent.REMINDERS, CompanionLocalQuery.intent("What reminders do I have?", null))
        assertEquals(CompanionLocalIntent.MESSAGES, CompanionLocalQuery.intent("Now?", CompanionLocalIntent.MESSAGES))
        assertNull(CompanionLocalQuery.intent("Now?", null))
        assertNull(CompanionLocalQuery.intent("Tell me a story", null))
        assertEquals(CompanionLocalIntent.HISTORY, CompanionLocalQuery.intent("How many captured messages?", null))
        assertEquals(CompanionLocalIntent.HISTORY_TODAY, CompanionLocalQuery.intent("How many messages today?", null))
        assertEquals(CompanionLocalIntent.GUARDIAN, CompanionLocalQuery.intent("Any concerning messages?", null))
        assertEquals(CompanionLocalIntent.GUARDIAN, CompanionLocalQuery.intent("Now?", CompanionLocalIntent.GUARDIAN))
    }
    @Test fun naturalDomainAnalysisRoutesToPrimaryWithoutTurningLocalReadIntoAi() {
        val requests = mapOf(
            "Can you summarise my reminders for tomorrow please?" to CompanionLocalIntent.REMINDERS,
            "What should I prioritise in my tasks today?" to CompanionLocalIntent.TASKS,
            "Help me plan my calendar tomorrow" to CompanionLocalIntent.CALENDAR,
            "Give me an overview of my notes" to CompanionLocalIntent.NOTES,
            "Could you explain my Guardian warnings?" to CompanionLocalIntent.GUARDIAN)
        requests.forEach { (question, domain) ->
            assertEquals(question, domain, CompanionLocalQuery.primaryDomainAiIntent(question))
            assertEquals(question, domain, CompanionLocalQuery.intent(question, null))
        }
        assertEquals(1L, CompanionLocalQuery.explicitDomainDayOffset(requests.keys.first()))
        assertEquals(0L, CompanionLocalQuery.explicitDomainDayOffset("Review my tasks today offline"))
        assertNull(CompanionLocalQuery.primaryDomainAiIntent("Summarise my notes without cloud"))
        assertEquals(CompanionLocalIntent.NOTES, CompanionLocalQuery.intent("Summarise my notes without cloud", null))
        assertEquals(CompanionLocalIntent.REMINDERS, CompanionLocalQuery.intent("What reminders do I have tomorrow?", null))
        assertNull(CompanionLocalQuery.primaryDomainAiIntent("What reminders do I have tomorrow?"))
        listOf("What is a calendar?", "Read protected notes", "Review hidden space",
            "Summarise my notes and calendar", "Remind me to call Mum", "Review my full conversation").forEach {
            assertNull(it, CompanionLocalQuery.primaryDomainAiIntent(it))
        }
    }

    @Test fun latestMessageQuestionsStayLocalAndDoNotGrantAccess() {
        listOf("What does my latest message say?", "Read my last message", "Tell me what my latest message says",
            "What does my latest authorised message say?").forEach {
            assertEquals(it, CompanionLocalIntent.LATEST_MESSAGE, CompanionLocalQuery.intent(it, null))
        }
        // Bare WhatsApp is not a global latest-read alias: Main and Friends are separately scoped.
        val ambiguous = "What did my latest WhatsApp message say?"
        assertNull(CompanionLocalQuery.intent(ambiguous, null))
        assertFalse(CompanionMessageTarget.parse(ambiguous)!!.isValid())
        assertEquals(CompanionLocalIntent.LATEST_MESSAGE,
            CompanionLocalQuery.intent("refresh", CompanionLocalIntent.LATEST_MESSAGE))
        assertNull(CompanionLocalQuery.intent("Send my latest message to AI", null))
    }
    @Test fun exactLatestMessageInterpretationAndLocalReadAreSeparate() {
        listOf("What does my latest message mean?", "Analyse my latest message", "Explain my newest permitted text",
            "What does my latest authorised message say?").forEach {
            assertEquals(it, CompanionLocalIntent.LATEST_MESSAGE, CompanionLocalQuery.intent(it, null))
            assertTrue(it, CompanionLocalQuery.latestMessageAiIntent(it))
        }
        listOf("Read my last message", "Show my latest message locally", "Refresh").forEach {
            assertEquals(it, CompanionLocalIntent.LATEST_MESSAGE, CompanionLocalQuery.intent(it, CompanionLocalIntent.LATEST_MESSAGE))
            assertFalse(it, CompanionLocalQuery.latestMessageAiIntent(it))
        }
        listOf("Forward my latest message", "Read all my messages", "Explain my latest message to someone else",
            "Send my latest message to AI").forEach {
            assertFalse(it, CompanionLocalQuery.latestMessageAiIntent(it))
        }
    }

    @Test fun explicitOfflineSuffixAndConversationFollowUpsCannotFallThroughToCloud() {
        for (question in listOf("Analyse my latest message offline", "Explain my latest message locally",
            "Summarize my latest message without AI", "Tell me what my latest message says locally",
            "Review my full conversation without cloud")) {
            assertTrue(question, CompanionLocalQuery.explicitLocalOnly(question))
            assertFalse(question, CompanionLocalQuery.latestMessageAiIntent(question))
            assertEquals(question, CompanionLocalIntent.LATEST_MESSAGE, CompanionLocalQuery.intent(question, null))
        }
        assertTrue(CompanionLocalQuery.latestMessageAiIntent("Analyse my full conversation"))
        assertTrue(CompanionLocalQuery.latestMessageAiIntent("Could you tell me what my latest message means?"))
        assertFalse(CompanionLocalQuery.latestMessageAiIntent("Could you tell me what my latest message means offline?"))
        assertTrue(CompanionLocalQuery.capturedFollowUp("Can you please explain that message?"))
        assertNull(CompanionLocalQuery.intent("Can you tell me what Leo asked me to buy on Friends WhatsApp?", null))
        assertTrue(CompanionMessageTarget.parse("Can you tell me what Leo asked me to buy on Friends WhatsApp?")!!.matchesSource("DUAL_MESSENGER"))
        assertTrue(CompanionLocalQuery.includeConversation("What does my latest message mean?"))
        assertFalse(CompanionLocalQuery.includeConversation("What does my latest message say?"))
        assertTrue(CompanionLocalQuery.capturedFollowUp("What should I reply?"))
        assertTrue(CompanionLocalQuery.capturedFollowUp("What did they ask me to buy?"))
        assertTrue(CompanionLocalQuery.capturedFollowUp("What did he say earlier?"))
        assertFalse(CompanionLocalQuery.capturedFollowUp("What did they ask me to buy offline?"))
        assertFalse(CompanionLocalQuery.capturedFollowUp("What did Leo ask me to buy?"))
        assertTrue(CompanionMessageTarget.parse("What did Leo ask me to buy?")!!.isValid())
        assertFalse(CompanionLocalQuery.capturedFollowUp("What should I reply offline?"))
        assertFalse(CompanionLocalQuery.capturedFollowUp("Tell me a story"))
    }

    @Test fun offlineHelpIsHonestAndGivesUsefulLocalCommands() {
        val greeting = CompanionLocalQuery.offlineHelp("Hi Nova", true)
        assertTrue(greeting.contains("offline"))
        assertTrue(greeting.contains("permitted messages"))
        val unknown = CompanionLocalQuery.offlineHelp("Explain quantum mechanics", false)
        assertTrue(unknown.contains("local-only"))
        assertTrue(unknown.contains("No cloud question was sent"))
        assertTrue(unknown.contains("can't answer arbitrary AI questions"))
    }
    @Test fun historyAndGuardianResultsNeverTreatMissingResultsAsSafety() {
        assertTrue(CompanionLocalQuery.history(null, false).contains("unavailable"))
        assertTrue(CompanionLocalQuery.history(4, false).contains("including already-read"))
        assertTrue(CompanionLocalQuery.history(1, true).contains("today"))
        assertTrue(CompanionLocalQuery.guardian(null).contains("unavailable"))
        assertTrue(CompanionLocalQuery.guardian(emptyList()).contains("does not mean all messages are safe"))
        val text = CompanionLocalQuery.guardian(listOf(CompanionIncomingAnalysis.CAUTION,
            CompanionIncomingAnalysis.HARMFUL, CompanionIncomingAnalysis.LOWER, CompanionIncomingAnalysis.PENDING,
            null, CompanionIncomingAnalysis.INSUFFICIENT))
        assertTrue(text, text.contains("1 caution, 1 higher-concern, 1 lower-concern, 3 pending"))
        assertTrue(text, text.contains("not diagnoses or a safety guarantee"))
    }
    @Test fun unavailableIsNotAFalseZeroAndCountsRefresh() {
        assertTrue(CompanionLocalQuery.messages(null).contains("unavailable"))
        assertFalse(CompanionLocalQuery.messages(null).contains("0 eligible"))
        assertTrue(CompanionLocalQuery.messages(0).contains("0 eligible"))
        assertTrue(CompanionLocalQuery.messages(2).contains("2 eligible"))
        assertTrue(CompanionLocalQuery.messages(2, true).contains("2 eligible unread captures today"))
        assertTrue(CompanionLocalQuery.messages(null, true).contains("today unavailable"))
        assertTrue(CompanionLocalQuery.messages(1).contains("1 eligible"))
        assertTrue(CompanionLocalQuery.notifications(null).contains("unavailable"))
    }
    @Test fun ordinaryLatestWordingStaysLocalWithoutMatchingBroaderDisclosure() {
        listOf("Please read my most recent message?", "What did the last text say?",
            "Tell me what my latest authorised message says please", "What was my newest permitted message?")
            .forEach { assertEquals(it, CompanionLocalIntent.LATEST_MESSAGE, CompanionLocalQuery.intent(it, null)) }
        listOf("Read all my messages", "Forward my latest message", "Tell me what Allison said",
            "Export my most recent message", "What did my latest message say and send it to AI")
            .forEach { assertNull(it, CompanionLocalQuery.intent(it, null)) }
    }

    @Test fun offlineUtilitiesAreBoundedAndDeterministic() {
        assertEquals("= 60 · Calculated locally.", CompanionLocalQuery.localUtility("What is 12 × 5?"))
        assertEquals("= 3.5 · Calculated locally.", CompanionLocalQuery.localUtility("calculate 7 / 2"))
        assertTrue(CompanionLocalQuery.localUtility("5/0")!!.contains("undefined"))
        assertNull(CompanionLocalQuery.localUtility("5/2 + 5"))
        assertNull(CompanionLocalQuery.localUtility("calculate my bank balance"))
        assertNull(CompanionLocalQuery.localUtility("999999999999999999999999 + 1"))
    }
}
