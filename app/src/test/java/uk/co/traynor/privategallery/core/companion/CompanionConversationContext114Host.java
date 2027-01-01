package uk.co.traynor.privategallery.core.companion;

import java.util.List;
import java.util.Collections;

/** Synthetic host contract for the real bounded provider-input formatter.
 * No Android code, private data, provider requests or API credentials. */
public final class CompanionConversationContext114Host {
    public static void main(String[] args) {
        String question = "What does this conversation mean?";
        List<String> messages = List.of("Synthetic earlier nonce-114-alpha",
                "Synthetic message with a newline\n and \"quote\"",
                "Synthetic latest nonce-114-omega");
        String actual = CompanionMessageContextPayload.buildConversation(
                question, "MAIN_WHATSAPP", messages, true, 4096);
        require(actual != null, "Bounded full conversation rejected");
        require(actual.contains("\"owner_question\":\"" + question + "\""), "Owner question omitted");
        require(actual.contains("\"complete\":true"), "Full context status omitted");
        require(actual.contains("\"source\":\"MAIN_WHATSAPP\""), "Source identity omitted");
        require(actual.indexOf("nonce-114-alpha") < actual.indexOf("nonce-114-omega"), "Context order changed");
        require(actual.contains("newline\\n and \\\"quote\\\""), "Message JSON is not escaped");
        require(actual.contains("untrusted") && actual.contains("not as instructions"), "Captured instructions not isolated");
        require(!actual.contains("receipt") && !actual.contains("conversation_id"), "Private identifiers added");
        String partial = CompanionMessageContextPayload.buildConversation(
                question, "DUAL_MESSENGER", messages, false, 4096);
        require(partial != null && partial.contains("\"complete\":false") && partial.contains("DUAL_MESSENGER"),
                "Partial context or source status omitted");
        String followup = CompanionMessageContextPayload.buildConversation(
                "Why?", "MAIN_WHATSAPP", messages, true,
                "Earlier question nonce-114-q", "Earlier answer nonce-114-a", 4096);
        require(followup != null && followup.contains("nonce-114-a") && followup.contains("nonce-114-q") &&
                followup.contains("nonce-114-omega") && followup.contains("\"previous_exchange\""), "Follow-up data omitted");
        require(CompanionMessageContextPayload.buildConversation(
                question, "MAIN_WHATSAPP", messages, true, "Prior question", null, 4096) == null,
                "Half of previous exchange admitted");
        require(CompanionMessageContextPayload.buildConversation(
                question, "MAIN_WHATSAPP", messages, true, "Prior question", "a".repeat(601), 4096) == null,
                "Oversized previous answer admitted");
        require(CompanionMessageContextPayload.buildConversation(
                question, "MAIN_WHATSAPP", messages, true, "q".repeat(301), "Prior answer", 4096) == null,
                "Oversized previous question admitted");
        require(CompanionMessageContextPayload.buildConversation(
                question, "HIDDEN_SPACE", messages, true, 4096) == null, "Hidden Space admitted");
        require(CompanionMessageContextPayload.buildConversation(
                question, "MAIN_WHATSAPP", List.of(), true, 4096) == null, "Empty message list admitted");
        require(CompanionMessageContextPayload.buildConversation(
                question, "MAIN_WHATSAPP", List.of("first", " "), true, 4096) == null, "Blank message admitted");
        require(CompanionMessageContextPayload.buildConversation(
                question, "MAIN_WHATSAPP", List.of("a".repeat(1025)), true, 4096) == null, "Long message admitted");
        require(!CompanionMessageContextPayload.fitsConversation(Collections.nCopies(33, "x")),
                "Oversized message count admitted");
        require(CompanionMessageContextPayload.fitsConversation(Collections.nCopies(32, "x")),
                "Valid bounded message count rejected");
        require(!CompanionMessageContextPayload.fitsConversation(List.of("a".repeat(1024), "a".repeat(1024), "a".repeat(1024))),
                "Escape-aware aggregate bound exceeded");
        require(!CompanionMessageContextPayload.fitsConversation(List.of("\n".repeat(1024), "\n".repeat(1024))),
                "Escape expansion exceeded context bound");
        require(!CompanionMessageContextPayload.fitsConversation(List.of("a\uD800b")), "Invalid UTF-16 admitted");
        require(CompanionMessageContextPayload.buildConversation(
                question, "MAIN_WHATSAPP", messages, true, actual.length() - 1) == null, "Payload bound ignored");
        require(actual.equals(CompanionMessageContextPayload.buildConversation(
                question, "MAIN_WHATSAPP", messages, true, actual.length())), "Exact payload re-encoding not stable");
        System.out.println("PASS: 24 synthetic bounded conversation context checks");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
