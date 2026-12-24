package uk.co.traynor.privategallery.core.companion;

import java.util.Set;
import static uk.co.traynor.privategallery.core.companion.CompanionLocalIntentPolicy.Intent.*;

public final class CompanionLocalIntentPolicyTest {
    @org.junit.Test public void hintsAreConservativeAndNeverActions() { verify(); }

    private static Set<CompanionLocalIntentPolicy.Intent> tags(String text) {
        return CompanionLocalIntentPolicy.decode(CompanionLocalIntentPolicy.analyse(text));
    }

    private static void verify() {
        check(tags("Hi!").equals(Set.of(GREETING)));
        check(tags("Can you buy a loaf of bread?").equals(Set.of(REMINDER, SHOPPING, QUESTION)));
        check(tags("What's the plan for tomorrow?").equals(Set.of(PLANNING, QUESTION)));
        check(tags("https://example.org/shared").equals(Set.of(SHARED_LINK)));
        check(tags("Can you call me?").equals(Set.of(REMINDER, QUESTION)));
        check(tags("Can you buy bread and then call me?").equals(Set.of(QUESTION)));
        check(tags("Don't buy a loaf of bread.").isEmpty());
        check(tags("Hi. I never want to speak to you again.").isEmpty());
        check(tags("Your verification code is 123456.").isEmpty());
        check(tags("Can you send me your password?").isEmpty());
        check(tags("Can you buy a loaf of bread?\u202e").isEmpty());
        check(tags(null).isEmpty());
        check(tags("x".repeat(2049)).isEmpty());
        check(CompanionLocalIntentPolicy.decode(64).isEmpty());
        check(CompanionLocalIntentPolicy.decode(-1).isEmpty());
    }
    private static void check(boolean valid) {
        if (!valid) throw new AssertionError("Companion practical intent mismatch");
    }
    public static void main(String[] args) {
        verify();
        System.out.println("CompanionLocalIntentPolicyTest: 15 assertions passed");
    }
}
