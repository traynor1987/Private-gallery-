package uk.co.traynor.privategallery.core.companion;

import java.util.List;

public final class CompanionMessageTarget114Test {
    @org.junit.Test public void exactNamedSourceAndCaseOnlyTitle() {
        var target = CompanionMessageTarget.parse("Analyse my conversation with Alice on Friends WhatsApp");
        require(target != null && target.isValid() && target.named() && target.includeConversation());
        require(target.matchesTitle("Alice") && target.matchesTitle("ALICE"));
        require(!target.matchesTitle("Alice Smith") && !target.matchesTitle("Alicia"));
        require(!target.matchesTitle("Ali\u202Ece") && !target.matchesTitle(null));
        require(target.matchesSource("DUAL_MESSENGER"));
        require(!target.matchesSource("MAIN_WHATSAPP") && !target.matchesSource("FACEBOOK_MESSENGER"));
        require(!target.matchesSource(null) && !target.matchesSource("HIDDEN_SPACE"));
        require(!target.toString().contains("Alice"));
    }

    @org.junit.Test public void sourcesKeepSingleMessageAndConversationSeparate() {
        var one = CompanionMessageTarget.parse("What does my latest Friends WhatsApp message say?");
        var many = CompanionMessageTarget.parse("What does my latest Friends WhatsApp message mean?");
        require(one.isValid() && !one.named() && !one.includeConversation());
        require(many.isValid() && !many.named() && many.includeConversation());
        require(one.matchesSource("DUAL_MESSENGER") && !one.matchesSource("MAIN_WHATSAPP"));
        require(CompanionMessageTarget.parse("Analyse latest SMS conversation").matchesSource("DEVICE_MESSAGES"));
        require(CompanionMessageTarget.parse("Analyse my conversation on Messenger").matchesSource("FACEBOOK_MESSENGER"));
        require(CompanionMessageTarget.parse("What did my latest message on Main WhatsApp say").matchesSource("MAIN_WHATSAPP"));
        require(CompanionMessageTarget.parse("What does my latest message from Alice on SMS mean").matchesSource("DEVICE_MESSAGES"));
        require(CompanionMessageTarget.parse("Analyse latest WhatsApp FE conversation").matchesSource("DUAL_MESSENGER"));
    }

    @org.junit.Test public void targetedAmbiguousAndOfflineRequestsAreNotGeneralCloudQuestions() {
        for (String query : new String[] {
                "What did my latest WhatsApp message say",
                "Analyse latest WhatsApp conversation",
                "Analyse my conversation with Alice on WhatsApp",
                "Analyse my conversation with Alice on Hidden Space",
                "Analyse my conversation with Alice on Friends WhatsApp offline",
                "Analyse all my conversations",
                "Analyse my conversation with Alice\u202E on Main WhatsApp"
        }) {
            var found = CompanionMessageTarget.parse(query);
            require(found != null && !found.isValid());
        }
        require(CompanionMessageTarget.parse("Explain message queues") == null);
        require(CompanionMessageTarget.parse("What is the weather") == null);
        var name = CompanionMessageTarget.parse("Analyse my conversation with Alice");
        require(name.isValid() && name.matchesTitle("Alice") &&
                name.matchesSource("MAIN_WHATSAPP") && name.matchesSource("DUAL_MESSENGER"));
        // Both source identities match by name; the archive must not choose one
        // without unique grouping. Source-specific query eliminates the other.
        var explicit = CompanionMessageTarget.parse("Analyse my conversation with Alice on Main WhatsApp");
        require(explicit.isValid() && explicit.matchesSource("MAIN_WHATSAPP") &&
                !explicit.matchesSource("DUAL_MESSENGER"));
    }

    @org.junit.Test public void matchingDuplicateConcealedOrSeparateSourceNeverPicksAName() {
        record Thread(String source, String label, boolean concealed) {}
        var main = new Thread("MAIN_WHATSAPP", "Alice", false);
        var friends = new Thread("DUAL_MESSENGER", "Alice", true);
        var duplicate = new Thread("MAIN_WHATSAPP", "Alice", true);
        var other = new Thread("MAIN_WHATSAPP", "Bob", false);
        var named = CompanionMessageTarget.parse("Analyse my conversation with Alice");
        var explicit = CompanionMessageTarget.parse("Analyse my conversation with Alice on Main WhatsApp");
        var sourceOnly = CompanionMessageTarget.parse("Analyse Main WhatsApp conversation");
        require(named.shortlist(List.of(main, friends, other), Thread::source, Thread::label).isEmpty());
        require(explicit.shortlist(List.of(main, friends, other), Thread::source, Thread::label).equals(List.of(main)));
        require(explicit.shortlist(List.of(main, duplicate, other), Thread::source, Thread::label).isEmpty());
        require(explicit.shortlist(List.of(other), Thread::source, Thread::label).isEmpty());
        require(sourceOnly.shortlist(List.of(main, friends, other), Thread::source, Thread::label).equals(List.of(main, other)));
    }

    @org.junit.Test public void naturalEarlierRequestFindsExactOlderThreadInsteadOfNewestIncoming() {
        record Thread(String source, String label, String body) {}
        var main = new Thread("MAIN_WHATSAPP", "Leo", "wrong account");
        var older = new Thread("DUAL_MESSENGER", "Leo", "Could you buy milk?");
        var newer = new Thread("DUAL_MESSENGER", "Bob", "Hello");
        for (String query : List.of("What did Leo ask me to buy on Friends WhatsApp?",
                "What did Leo on Friends WhatsApp ask me to buy?",
                "What did Leo say earlier on Friends WhatsApp?",
                "Tell me what Leo asked me to buy on Friends WhatsApp",
                "Can you tell me what Leo asked me to buy on Friends WhatsApp?",
                "Could you please tell me what Leo said on Friends WhatsApp?")) {
            var target = CompanionMessageTarget.parse(query);
            require(target != null && target.isValid() && target.includeConversation());
            require(target.shortlist(List.of(newer, older, main), Thread::source, Thread::label).equals(List.of(older)));
        }
        var ambiguous = CompanionMessageTarget.parse("What did Leo ask me to buy?");
        require(ambiguous != null && ambiguous.isValid());
        require(ambiguous.shortlist(List.of(newer, older, main), Thread::source, Thread::label).isEmpty());
        require(ambiguous.shortlist(List.of(newer, older), Thread::source, Thread::label).equals(List.of(older)));
        require(!CompanionMessageTarget.parse("What did Leo ask me to buy on WhatsApp?").isValid());
        require(!CompanionMessageTarget.parse("What did Leo ask me to buy on Friends WhatsApp offline?").isValid());
        require(!CompanionMessageTarget.parse("Could you tell me what Leo asked me to buy on WhatsApp?").isValid());
        require(!CompanionMessageTarget.parse("Can you tell me what Leo asked me to buy on Friends WhatsApp offline?").isValid());
        require(!CompanionMessageTarget.parse("Could you tell me what Leo asked me to buy on Hidden Space?").isValid());
        require(!CompanionMessageTarget.parse("Can you explain all my messages?").isValid());
        require(CompanionMessageTarget.parse("Can you explain the weather?") == null);
        require(!CompanionMessageTarget.parse("What did Le\u202Eo ask me to buy?").isValid());
        require(!CompanionMessageTarget.parse("What did they ask me to buy?").isValid());
        require(CompanionMessageTarget.parse("What did Napoleon do?") == null);
    }

    @org.junit.Test public void oldRecurringAuthorityCannotApproveBroaderScope() {
        String authority = "3:31aa0d42-7b4a-4c98-8a22-f09f4e93e120:" + "a".repeat(64);
        var captured = CompanionConsentScope.CAPTURED_CONTEXT;
        String legacy = captured.id + "|" + authority;
        require(!legacy.equals(captured.bindingMaterial(authority)));
        require(captured.bindingMaterial(authority).equals(captured.id + "|named-and-source-selected-v2|" + authority));
        require(!captured.bindingMaterial(authority).equals(captured.bindingMaterial(authority.replaceFirst("3:", "4:"))));
        require(captured.bindingMaterial(null) == null);
        require(captured.allowsAutomatic("ALWAYS_ALLOW", true));
        require(!captured.allowsAutomatic("ALWAYS_ALLOW", false));
        require(!captured.allowsAutomatic("FRESH_CONSENT_REQUIRED", true));
        require(!CompanionConsentScope.CHAT.allowsAutomatic("ALWAYS_ALLOW", true));
    }

    public static void main(String[] args) {
        var test = new CompanionMessageTarget114Test();
        test.exactNamedSourceAndCaseOnlyTitle();
        test.sourcesKeepSingleMessageAndConversationSeparate();
        test.targetedAmbiguousAndOfflineRequestsAreNotGeneralCloudQuestions();
        test.matchingDuplicateConcealedOrSeparateSourceNeverPicksAName();
        test.oldRecurringAuthorityCannotApproveBroaderScope();
        test.naturalEarlierRequestFindsExactOlderThreadInsteadOfNewestIncoming();
        System.out.println("PASS: 6 named/source-target grammar, exact source, redaction, fail-closed, expanded-scope revocation tests");
    }

    private static void require(boolean condition) { if (!condition) throw new AssertionError(); }
}
