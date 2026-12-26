package uk.co.traynor.privategallery.core.companion;

import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * A conservative on-device suggestion, not an AI classification or authorization.
 * Access is gated BEFORE a caller retrieves the already-revealed message.
 * No network, write, date inference, or background action is performed here.
 */
public final class CompanionMessageReminderPolicy {
    private CompanionMessageReminderPolicy() {}

    public static final class ReviewState {
        private final boolean authenticated, foreground, visibleMessage, explicitReview;
        private final boolean held, potentiallyUpsetting, protectedMode;
        public ReviewState(boolean authenticated, boolean foreground, boolean visibleMessage, boolean explicitReview,
                           boolean held, boolean potentiallyUpsetting, boolean protectedMode) {
            this.authenticated = authenticated;
            this.foreground = foreground;
            this.visibleMessage = visibleMessage;
            this.explicitReview = explicitReview;
            this.held = held;
            this.potentiallyUpsetting = potentiallyUpsetting;
            this.protectedMode = protectedMode;
        }
        public boolean allowed() {
            return authenticated && foreground && visibleMessage && explicitReview && !held
                && !potentiallyUpsetting && !protectedMode;
        }
    }

    /** Never log a suggestion. Default object identity intentionally contains no text. */
    public static final class Suggestion {
        private final String excerpt;
        private Suggestion(String excerpt) { this.excerpt = excerpt; }
        public String excerpt() { return excerpt; }
    }

    private static final String ACTION =
        "(?:pick up|drop off|bring|buy|collect|get|return|take|book|call|email|text|send|check|finish|prepare)";
    private static final Pattern REQUEST = Pattern.compile(
        "^(?:(?:could|can|would) you(?: please)? |please |remember to |remind me to )"
            + "(" + ACTION + ") ([\\p{L}\\p{M}\\p{N} ’'\\-]{1,160})[?.!]?$",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern DATED_REQUEST = Pattern.compile(
        "^(?:(?:could|can|would) you(?: please)? |please |remember to |remind me to )"
            + "(" + ACTION + ") ([\\p{L}\\p{M}\\p{N} ’'\\-]{1,120} (?:today|tomorrow) at (?:[01][0-9]|2[0-3]):[0-5][0-9])[?.!]?$",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern MULTI_OR_NEGATED = Pattern.compile(
        "(?:\\b(?:and then|or else|then|unless|don't|do not|never|not)\\b|https?|www|\\band " + ACTION + " )",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** The owner must still authorize a separate task save with a chosen future time. */
    public static Optional<Suggestion> suggest(ReviewState state, Supplier<String> revealedText) {
        if (state == null || revealedText == null || !state.allowed()) return Optional.empty();
        return parse(revealedText);
    }

    /** Explicit authenticated review of one eligible captured notification, without revealing the body. */
    public static Optional<Suggestion> suggestSelectedNotification(boolean authenticated, boolean foreground,
            boolean explicitSelectionAndReview, boolean currentSourceEligible, boolean protectedMode,
            Supplier<String> selectedText) {
        if (!authenticated || !foreground || !explicitSelectionAndReview || !currentSourceEligible ||
                protectedMode || selectedText == null) return Optional.empty();
        return parse(selectedText);
    }

    /** Separate owner-input route; never labels typed/pasted text as authenticated message provenance. */
    public static Optional<Suggestion> suggestOwnerInput(boolean primary, boolean currentAuthority,
            boolean foreground, boolean explicitReview, boolean protectedMode, Supplier<String> ownerText) {
        if (!primary || !currentAuthority || !foreground || !explicitReview || protectedMode || ownerText == null)
            return Optional.empty();
        return parse(ownerText);
    }

    /** Explicit owner-entered floating text only. No Primary or captured-message authority is
     * implied: this title is only a candidate for a separate authenticated transfer. */
    static Optional<Suggestion> suggestFloatingOwnerInput(boolean liveSurface, boolean explicitInput,
            Supplier<String> ownerText) {
        if (!liveSurface || !explicitInput || ownerText == null) return Optional.empty();
        return parse(ownerText);
    }

    /** UI hint for text already lawfully displayed to the owner. Never grants review or save authority. */
    public static boolean looksActionable(String visibleText) {
        return parse(() -> visibleText).isPresent();
    }

    private static Optional<Suggestion> parse(Supplier<String> text) {
        final String raw;
        try { raw = text.get(); } catch (RuntimeException unavailable) { return Optional.empty(); }
        if (raw == null || raw.length() > 220 || raw.codePoints().anyMatch(c ->
                Character.isISOControl(c) || Character.getType(c) == Character.FORMAT)) return Optional.empty();
        String message = raw.trim();
        if (MULTI_OR_NEGATED.matcher(message).find()) return Optional.empty();
        var matcher = REQUEST.matcher(message);
        if (!matcher.matches()) {
            matcher = DATED_REQUEST.matcher(message);
            if (!matcher.matches()) return Optional.empty();
        }
        String object = matcher.group(2).stripTrailing();
        // A verb followed only by punctuation or whitespace is not a useful draft.
        if (object.codePoints().noneMatch(Character::isLetterOrDigit)) return Optional.empty();
        return Optional.of(new Suggestion(matcher.group(1) + " " + object));
    }
}

