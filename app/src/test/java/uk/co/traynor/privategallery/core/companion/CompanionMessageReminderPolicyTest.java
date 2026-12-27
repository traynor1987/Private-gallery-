package uk.co.traynor.privategallery.core.companion;

public final class CompanionMessageReminderPolicyTest {
    private static final CompanionMessageReminderPolicy.ReviewState ALLOWED =
        new CompanionMessageReminderPolicy.ReviewState(true, true, true, true, false, false, false);

    @org.junit.Test public void visibleHintIsConservativeAndDoesNotGrantAuthority() {
        require(!CompanionMessageReminderPolicy.looksActionable("Hi"));
        require(CompanionMessageReminderPolicy.looksActionable("Can you buy a loaf of bread?"));
        require(!CompanionMessageReminderPolicy.looksActionable("Please do not buy a loaf"));
        require(!CompanionMessageReminderPolicy.looksActionable(null));
        require(CompanionMessageReminderPolicy.suggest(
            new CompanionMessageReminderPolicy.ReviewState(false, true, true, true, false, false, false),
            () -> "Can you buy a loaf of bread?").isEmpty());
    }

    @org.junit.Test public void explicitGatePrecedesMessageRead() {
        for (int failed = 0; failed < 7; failed++) {
            var state = new CompanionMessageReminderPolicy.ReviewState(failed != 0, failed != 1,
                failed != 2, failed != 3, failed == 4, failed == 5, failed == 6);
            require(CompanionMessageReminderPolicy.suggest(state,
                () -> { throw new AssertionError("Protected content was read"); }).isEmpty());
        }
        require(CompanionMessageReminderPolicy.suggest(ALLOWED, () -> {
            throw new IllegalStateException("Synthetic unavailable message");
        }).isEmpty());
        require(CompanionMessageReminderPolicy.suggest(null, () -> {
            throw new AssertionError("Missing state read message");
        }).isEmpty());
    }

    @org.junit.Test public void literalBoundedSuggestionIsNotAParsedDueDate() {
        expect("Can you pick up bread tomorrow?", "pick up bread tomorrow");
        expect("Can you pick up bread tomorrow at 12:00?", "pick up bread tomorrow at 12:00");
        require(CompanionMessageReminderPolicy.suggest(ALLOWED, () -> "Can you buy bread tomorrow at 25:00?").isEmpty());
        expect("Could you please collect my parcel?", "collect my parcel");
        expect("Please buy milk and eggs.", "buy milk and eggs");
        expect("Remind me to call Dad!", "call Dad");
        expect("Please bring José’s coat.", "bring José’s coat");
        for (String text : new String[] { null, "", "Hello", "Please don't buy milk", "Can you not buy milk?",
            "Could you buy bread and then call Dad", "Could you buy bread and call Dad", "Can you buy milk? Bring eggs.", "Please call https://example.invalid",
            "Please buy bread\nPlease send mail", "Please buy bread\u202e", "Forwarded: can you collect my parcel?",
            "\"Please buy eggs\"", "Please buy " + "x".repeat(250), "Can you get?", "Please pick up -" }) {
            require(CompanionMessageReminderPolicy.suggest(ALLOWED, () -> text).isEmpty());
        }
    }

    @org.junit.Test public void ownerInputIsExplicitAndSeparatelyGated() {
        for (int denied = 0; denied < 5; denied++) {
            require(CompanionMessageReminderPolicy.suggestOwnerInput(denied != 0, denied != 1,
                denied != 2, denied != 3, denied == 4,
                () -> { throw new AssertionError("Denied owner text was read"); }).isEmpty());
        }
        require(CompanionMessageReminderPolicy.suggestOwnerInput(true, true, true, true, false,
            () -> "Can you buy bread?").orElseThrow().excerpt().equals("buy bread"));
        for (String unsupported : new String[] {"Can you not buy bread?", "Please buy bread and call Dad", "hello"}) {
            require(CompanionMessageReminderPolicy.suggestOwnerInput(true, true, true, true, false,
                () -> unsupported).isEmpty());
        }
    }

    @org.junit.Test public void explicitFloatingInputCanOfferTitleButDoesNotGrantPrimaryAccess() {
        require(CompanionMessageReminderPolicy.suggestFloatingOwnerInput(false, true,
            () -> { throw new AssertionError("Retired floating input read"); }).isEmpty());
        require(CompanionMessageReminderPolicy.suggestFloatingOwnerInput(true, false,
            () -> { throw new AssertionError("Unapproved floating input read"); }).isEmpty());
        require(CompanionMessageReminderPolicy.suggestFloatingOwnerInput(true, true,
            () -> "Remind me to buy bread.").orElseThrow().excerpt().equals("buy bread"));
        require(CompanionMessageReminderPolicy.suggestFloatingOwnerInput(true, true,
            () -> "Please do not buy bread.").isEmpty());
    }

    @org.junit.Test public void selectedNotificationRequiresFreshExplicitAuthorityBeforeReading() {
        for (int denied = 0; denied < 5; denied++) {
            require(CompanionMessageReminderPolicy.suggestSelectedNotification(denied != 0, denied != 1,
                denied != 2, denied != 3, denied == 4,
                () -> { throw new AssertionError("Protected notification was read"); }).isEmpty());
        }
        require(CompanionMessageReminderPolicy.suggestSelectedNotification(true,true,true,true,false,
            () -> "Can you buy bread?").orElseThrow().excerpt().equals("buy bread"));
    }

    private static void expect(String message, String expected) {
        var suggestion = CompanionMessageReminderPolicy.suggest(ALLOWED, () -> message).orElseThrow();
        require(expected.equals(suggestion.excerpt()));
        require(!suggestion.toString().contains(expected));
    }
    private static void require(boolean value) {
        if (!value) throw new AssertionError("Companion suggestion policy failed");
    }
    public static void main(String[] args) {
        var test = new CompanionMessageReminderPolicyTest();
        test.explicitGatePrecedesMessageRead();
        test.literalBoundedSuggestionIsNotAParsedDueDate();
        test.selectedNotificationRequiresFreshExplicitAuthorityBeforeReading();
        test.ownerInputIsExplicitAndSeparatelyGated();
        test.explicitFloatingInputCanOfferTitleButDoesNotGrantPrimaryAccess();
    }
}

