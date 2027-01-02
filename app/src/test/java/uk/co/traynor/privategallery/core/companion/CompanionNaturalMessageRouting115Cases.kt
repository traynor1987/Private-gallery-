package uk.co.traynor.privategallery.core.companion

/** Executes real production classifier methods, independently of any AI provider. */
internal object CompanionNaturalMessageRouting115Cases {
    fun verify() {
        val failures = mutableListOf<String>()
        fun expect(label: String, actual: Any?, expected: Any?) {
            if (actual != expected) failures += "$label: expected $expected, got $actual"
        }
        for (question in listOf("Check my messages", "Any new messages?", "Any messages?",
            "Could you please check my messages?", "Do I have any new messages?",
            "Have I got any new messages?", "What messages do I have?")) {
            expect("route: $question", CompanionLocalQuery.intent(question, null)?.name, "LATEST_UNREAD_MESSAGE")
            expect("context review: $question", CompanionLocalQuery.latestMessageAiIntent(question), true)
        }
        for (question in listOf("Check my messages offline", "Any new messages without AI")) {
            expect("local-only route: $question", CompanionLocalQuery.intent(question, null)?.name, "LATEST_UNREAD_MESSAGE")
            expect("local-only no AI: $question", CompanionLocalQuery.latestMessageAiIntent(question), false)
        }
        for (question in listOf("What did they want?", "What did he want?", "What did she want?")) {
            expect("follow-up: $question", CompanionLocalQuery.capturedFollowUp(question), true)
            expect("no global fallback: $question", CompanionLocalQuery.intent(question, null), null)
        }
        expect("explicit count", CompanionLocalQuery.intent("How many unread messages?", null)?.name, "MESSAGES")
        expect("explicit captured total", CompanionLocalQuery.intent("How many captured messages?", null)?.name, "HISTORY")
        expect("offline follow-up", CompanionLocalQuery.capturedFollowUp("What did they want offline?"), false)
        expect("ambiguous source stays invalid", CompanionMessageTarget.parse("What did my latest WhatsApp message say?")?.isValid, false)
        expect("Friends source", CompanionMessageTarget.parse("What did Leo ask me to buy on Friends WhatsApp?")?.matchesSource("DUAL_MESSENGER"), true)
        expect("source separation", CompanionMessageTarget.parse("What did Leo ask me to buy on Friends WhatsApp?")?.matchesSource("MAIN_WHATSAPP"), false)
        for ((question, source) in listOf("Any new messages on Friends WhatsApp?" to "DUAL_MESSENGER",
            "Check my SMS messages" to "DEVICE_MESSAGES", "Check my Messenger messages" to "FACEBOOK_MESSENGER",
            "Any new messages on Main WhatsApp?" to "MAIN_WHATSAPP")) {
            val selected = CompanionMessageTarget.parse(question)
            expect("not global: $question", CompanionLocalQuery.intent(question, null), null)
            expect("valid explicit source: $question", selected?.isValid, true)
            expect("unread only: $question", selected?.unreadOnly(), true)
            expect("no global refresh after source question: $question", selected?.globalUnread(), false)
            expect("matching source: $question", selected?.matchesSource(source), true)
            for (other in listOf("MAIN_WHATSAPP", "DUAL_MESSENGER", "FACEBOOK_MESSENGER", "DEVICE_MESSAGES").filter { it != source })
                expect("no cross-source: $question / $other", selected?.matchesSource(other), false)
        }
        expect("global unread selector", CompanionMessageTarget.latestUnread().globalUnread(), true)
        expect("conflicting sources must not enter generic chat", CompanionMessageTarget.parse("Check my SMS messages on Friends WhatsApp")?.isValid, false)
        expect("conflicting source question", CompanionMessageTarget.parse("Any new SMS messages on Messenger?")?.isValid, false)
        expect("ambiguous WhatsApp unread", CompanionMessageTarget.parse("Any new messages on WhatsApp?")?.isValid, false)
        expect("unknown source unread", CompanionMessageTarget.parse("Check my messages on unknown app")?.isValid, false)
        expect("offline explicit source must not cross to global", CompanionMessageTarget.parse("Any new messages on Friends WhatsApp offline")?.isValid, false)
        expect("export remains unsupported", CompanionLocalQuery.intent("Export all my messages", null), null)
        check(failures.isEmpty()) { failures.joinToString("\n") }
    }
}
fun main() {
    CompanionNaturalMessageRouting115Cases.verify()
    println("Companion routing contract passed")
}
