package uk.co.traynor.privategallery.core.companion;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Local, conservative practical-intent hints, independent of safety assessment.
 *
 * These are content-purpose cues only: never an assertion that a sender or message is safe,
 * never a reminder authorisation, never instructions to open a link or contact anyone.
 * The encrypted archive stores only a bounded mask, not extra message excerpts.
 */
public final class CompanionLocalIntentPolicy {
    private CompanionLocalIntentPolicy() {}
    public enum Intent {
        GREETING(1, "#greeting"), SHOPPING(2, "#shopping"), REMINDER(4, "#reminder"),
        PLANNING(8, "#planning"), SHARED_LINK(16, "#sharedlink"), QUESTION(32, "#question");
        private final int bit;
        private final String tag;
        Intent(int bit, String tag) { this.bit = bit; this.tag = tag; }
        public String tag() { return tag; }
    }

    private static final int KNOWN_MASK = 63;
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern GREETING = Pattern.compile(
            "^(?:hi|hello|hey|good morning|good evening|good afternoon)[.! ]*$", FLAGS);
    private static final Pattern SHOPPING = Pattern.compile(
            "\\b(?:buy|shopping|groceries|pick up (?:a|an|some|the))\\b", FLAGS);
    private static final Pattern PLANNING = Pattern.compile(
            "\\b(?:what(?:['’]s| is) the plan|what (?:time|day) (?:shall|should|can|are|will) (?:we|you)|" +
            "when (?:shall|should|can|are|will) (?:we|you)|are we (?:meeting|going))\\b", FLAGS);
    private static final Pattern WEB_LINK = Pattern.compile(
            "(?<![\\p{L}\\p{N}])https?://[^\\s/@]+(?:/[^\\s]*)?", FLAGS);
    private static final Pattern SENSITIVE = Pattern.compile(
            "\\b(?:password|passcode|otp|verification code|security code|bank details|account number|" +
            "passport number|authentication code)\\b", FLAGS);

    public static int analyse(String capturedText) {
        if (capturedText == null || capturedText.length() > 2048 ||
            capturedText.codePoints().anyMatch(c -> Character.getType(c) == Character.FORMAT ||
                    Character.isISOControl(c) && c != '\n' && c != '\t')) return 0;
        String text = capturedText.strip();
        if (text.isEmpty() || SENSITIVE.matcher(text).find()) return 0;
        int mask = 0;
        if (GREETING.matcher(text).matches()) mask |= Intent.GREETING.bit;
        if (CompanionMessageReminderPolicy.looksActionable(text)) {
            mask |= Intent.REMINDER.bit;
            if (SHOPPING.matcher(text).find()) mask |= Intent.SHOPPING.bit;
        }
        if (PLANNING.matcher(text).find()) mask |= Intent.PLANNING.bit;
        if (WEB_LINK.matcher(text).find()) mask |= Intent.SHARED_LINK.bit;
        if (text.endsWith("?")) mask |= Intent.QUESTION.bit;
        return mask;
    }

    public static Set<Intent> decode(int storedMask) {
        if (storedMask < 0 || (storedMask & ~KNOWN_MASK) != 0) return Collections.emptySet();
        EnumSet<Intent> intents = EnumSet.noneOf(Intent.class);
        for (Intent intent : Intent.values()) if ((storedMask & intent.bit) != 0) intents.add(intent);
        return Collections.unmodifiableSet(intents);
    }
}
