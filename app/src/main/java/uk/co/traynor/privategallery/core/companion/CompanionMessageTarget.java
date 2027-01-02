package uk.co.traynor.privategallery.core.companion;

import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A narrow explicit owner query selector, never a provider prompt or durable contact identifier. */
public final class CompanionMessageTarget {
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final String ACTION = "(?:analyse|analyze|explain|summari[sz]e|interpret|review)";
    private static final String LATEST = "(?:latest|last|newest|most recent)";
    private static final String SOURCE = "(main whatsapp|friends whatsapp|whatsapp fe|dual messenger whatsapp|sms|phone messages|facebook messenger|messenger)";
    private static final String THREAD = "(?:conversation|message thread)";
    private static final String MESSAGE = "(?:message|text)";
    private static final String PREFIX = "(?:my |the )?";
    private static final Pattern NAMED_THREAD = Pattern.compile("^"+ACTION+" "+PREFIX+"(?:"+LATEST+" )?(?:full )?"+THREAD+" with (.+)$", FLAGS);
    private static final Pattern NAMED_MESSAGE = Pattern.compile("^(?:what (?:does|did) "+PREFIX+LATEST+" "+MESSAGE+" from (.+) (say|mean)|"+ACTION+" "+PREFIX+LATEST+" "+MESSAGE+" from (.+))$", FLAGS);
    private static final Pattern SOURCE_THREAD = Pattern.compile("^"+ACTION+" "+PREFIX+"(?:"+LATEST+" )?(?:full )?"+SOURCE+" "+THREAD+"$", FLAGS);
    private static final Pattern SOURCE_THREAD_ON = Pattern.compile("^"+ACTION+" "+PREFIX+"(?:"+LATEST+" )?(?:full )?"+THREAD+" on "+SOURCE+"$", FLAGS);
    private static final Pattern SOURCE_MESSAGE_ON = Pattern.compile("^(?:what (?:does|did) "+PREFIX+LATEST+" "+MESSAGE+" on "+SOURCE+" (say|mean)|"+ACTION+" "+PREFIX+LATEST+" "+MESSAGE+" on "+SOURCE+")$", FLAGS);
    private static final Pattern SOURCE_MESSAGE = Pattern.compile("^(?:what (?:does|did) "+PREFIX+LATEST+" "+SOURCE+" "+MESSAGE+" (say|mean)|"+ACTION+" "+PREFIX+LATEST+" "+SOURCE+" "+MESSAGE+")$", FLAGS);
    // Explicit source-qualified unread questions use the same bounded selector.
    // A missing/unknown/ambiguous account is invalid, never a global or generic chat fallback.
    private static final String UNREAD_VERB = "(?:check|show|read)";
    private static final String UNREAD_QUESTION = "(?:any|do i have any|have i got any)";
    private static final Pattern UNREAD_ON = Pattern.compile("^(?:"+UNREAD_VERB+" "+PREFIX+
            "(?:new |unread )?messages|"+UNREAD_QUESTION+" (?:new |unread )?messages|what messages do i have) on (.+)$", FLAGS);
    private static final Pattern UNREAD_SOURCE = Pattern.compile("^(?:"+UNREAD_VERB+" "+PREFIX+
            "|"+UNREAD_QUESTION+" )(?:new |unread )?(.+?) (?:new |unread )?messages$", FLAGS);
    // Conflicting or unsupported qualifiers fail closed; only the exact patterns above admit a source.
    private static final Pattern UNREAD_UNSUPPORTED = Pattern.compile("^(?:"+UNREAD_VERB+" |"+UNREAD_QUESTION+
            " |what messages do i have )(?=.*\\bmessages?\\b)(?=.*\\b(?:on|sms|whatsapp|messenger)\\b).*$", FLAGS);
    // Owner questions referring to a named conversation, not a global newest-message lookup.
    // Keep this vocabulary focused on message/history intents; no fuzzy title matching.
    private static final String ASK_ACTION = "(?:ask(?:ed)? me to (?:buy|get|pick up|bring|do|remember|collect)|say|said|message(?:d)? me|text(?:ed)? me)";
    private static final Pattern NATURAL = Pattern.compile("^(?:what did |tell me what )(.+?) "+ASK_ACTION+
            "(?: earlier)?(?: on (.+))?$", FLAGS);
    // Explicitly scoped but unsupported wording must not silently go to ordinary cloud chat.
    private static final Pattern UNSUPPORTED_TARGET = Pattern.compile("^(?:"+ACTION+" |what (?:does|did|is|was) |tell me |read |show )(?=.*\\b(?:my|latest|last|newest|most recent|all|sms|whatsapp|messenger)\\b).*\\b(?:messages?|texts?|conversations?|message threads?)\\b.*$", FLAGS);
    private static final Pattern SOURCE_SUFFIX = Pattern.compile("^(.*) on ([^\\r\\n]+)$", FLAGS);
    private static final Pattern OFFLINE = Pattern.compile(" (?:locally|offline|without ai|without cloud|without the cloud)$", FLAGS);
    private static final CompanionMessageTarget INVALID = new CompanionMessageTarget(false, null, null, false);

    private final boolean valid;
    private final String source;
    private final String title;
    private final boolean includeConversation;
    private final boolean unreadOnly;

    private CompanionMessageTarget(boolean valid, String source, String title, boolean includeConversation) {
        this(valid, source, title, includeConversation, false);
    }
    private CompanionMessageTarget(boolean valid, String source, String title, boolean includeConversation, boolean unreadOnly) {
        this.unreadOnly = unreadOnly;
        this.valid = valid;
        this.source = source;
        this.title = title;
        this.includeConversation = includeConversation;
    }
    public boolean isValid() { return valid; }
    public boolean named() { return title != null; }
    public boolean includeConversation() { return includeConversation; }
    public boolean unreadOnly() { return unreadOnly; }
    public boolean globalUnread() { return valid && unreadOnly && source == null && title == null; }

    /** Explicit owner question for newest unread in the existing four-source scope.
     * The store independently enforces current eligibility and unread status. */
    public static CompanionMessageTarget latestUnread() {
        return new CompanionMessageTarget(true, null, null, false, true);
    }

    /**
     * null = not an explicit target query. Invalid sentinel = contextual wording
     * that must receive local guidance, never ordinary cloud fallback.
     * Invoke AFTER existing generic local grammar to preserve its exact behavior.
     */
    public static CompanionMessageTarget parse(String raw) {
        if (raw == null) return null;
        String text = raw.trim().replaceAll(" +", " ").replaceFirst("[?.!]+$", "").trim()
                .replaceFirst("(?i)^please ", "").replaceFirst("(?i) please$", "")
                .replaceFirst("(?i)^(?:can|could|would) you (?:please )?", "");
        boolean offline = OFFLINE.matcher(text).find();
        if (offline) text = OFFLINE.matcher(text).replaceFirst("");
        // Do not let unusual formatting turn a likely explicit target into a cloud question.
        if (text.length() > 300 || unsafe(text)) {
            String plain = text.replaceAll("[\\p{C}]", " ");
            return UNSUPPORTED_TARGET.matcher(plain).matches() || NATURAL.matcher(plain).matches() ||
                    UNREAD_ON.matcher(plain).matches() || UNREAD_SOURCE.matcher(plain).matches() ||
                    UNREAD_UNSUPPORTED.matcher(plain).matches() ? INVALID : null;
        }
        Matcher m = UNREAD_ON.matcher(text);
        if (m.matches()) return offline ? INVALID : unreadSource(m.group(1));
        m = UNREAD_SOURCE.matcher(text);
        if (m.matches()) return offline ? INVALID : unreadSource(m.group(1));
        m = NAMED_THREAD.matcher(text);
        if (m.matches()) return offline ? INVALID : named(m.group(1), true);
        m = NAMED_MESSAGE.matcher(text);
        if (m.matches()) return offline ? INVALID : named(m.group(1) != null ? m.group(1) : m.group(3),
                m.group(2) == null || !"say".equalsIgnoreCase(m.group(2)));
        m = SOURCE_THREAD.matcher(text);
        if (m.matches()) return offline ? INVALID : source(m.group(1), true);
        m = SOURCE_THREAD_ON.matcher(text);
        if (m.matches()) return offline ? INVALID : source(m.group(1), true);
        m = SOURCE_MESSAGE_ON.matcher(text);
        if (m.matches()) return offline ? INVALID : source(m.group(1) != null ? m.group(1) : m.group(3),
                m.group(2) == null || !"say".equalsIgnoreCase(m.group(2)));
        m = SOURCE_MESSAGE.matcher(text);
        if (m.matches()) return offline ? INVALID : source(m.group(1) != null ? m.group(1) : m.group(3),
                m.group(2) == null || !"say".equalsIgnoreCase(m.group(2)));
        m = NATURAL.matcher(text);
        if (m.matches()) {
            String name = m.group(1);
            if (name.matches("(?i)(?:they|he|she|it|you|someone|anyone|everyone|my contacts|(?:my|the) (?:latest|last|newest|most recent|all).*|.*(?:message|messages|conversation|conversations))")) return INVALID;
            // A suffix before AND after the action is ambiguous; require only one source.
            if (m.group(2) != null && SOURCE_SUFFIX.matcher(name).matches()) return INVALID;
            return offline ? INVALID : named(name + (m.group(2) == null ? "" : " on " + m.group(2)), true);
        }
        return UNSUPPORTED_TARGET.matcher(text).matches() || UNREAD_UNSUPPORTED.matcher(text).matches() ? INVALID : null;
    }

    private static CompanionMessageTarget named(String rawName, boolean conversation) {
        String name = rawName.trim();
        String account = null;
        Matcher suffix = SOURCE_SUFFIX.matcher(name);
        if (suffix.matches()) {
            name = suffix.group(1).trim();
            account = account(suffix.group(2));
            if (account == null) return INVALID; // bare WhatsApp is ambiguous
        }
        if (name.isEmpty() || name.length() > 80 || unsafe(name)) return INVALID;
        return new CompanionMessageTarget(true, account, name.toLowerCase(Locale.ROOT), conversation);
    }

    private static CompanionMessageTarget unreadSource(String rawSource) {
        String account = account(rawSource);
        return account == null ? INVALID : new CompanionMessageTarget(true, account, null, false, true);
    }
    private static CompanionMessageTarget source(String rawSource, boolean conversation) {
        String account = account(rawSource);
        return account == null ? INVALID : new CompanionMessageTarget(true, account, null, conversation);
    }
    private static String account(String value) {
        if (value == null) return null;
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "main whatsapp" -> "MAIN_WHATSAPP";
            case "friends whatsapp", "whatsapp fe", "dual messenger whatsapp" -> "DUAL_MESSENGER";
            case "facebook messenger", "messenger" -> "FACEBOOK_MESSENGER";
            case "sms", "phone messages" -> "DEVICE_MESSAGES";
            default -> null;
        };
    }
    public boolean matchesSource(String actual) {
        if (!valid || actual == null) return false;
        if (!actual.equals("MAIN_WHATSAPP") && !actual.equals("DUAL_MESSENGER") &&
                !actual.equals("FACEBOOK_MESSENGER") && !actual.equals("DEVICE_MESSAGES")) return false;
        return source == null || source.equals(actual);
    }
    public boolean matchesTitle(String actual) {
        return valid && (title == null || actual != null && !unsafe(actual) &&
                title.equals(actual.trim().toLowerCase(Locale.ROOT)));
    }
    /** Match before visibility filtering: even a blocked duplicate makes the
     * display name ambiguous. The caller must independently enforce all visibility gates. */
    public <T> List<T> shortlist(List<T> threads, Function<T, String> sourceOf,
            Function<T, String> titleOf) {
        if (!valid) return List.of();
        List<T> matching = new ArrayList<>();
        for (T thread : threads)
            if (matchesSource(sourceOf.apply(thread)) && matchesTitle(titleOf.apply(thread))) matching.add(thread);
        return named() && matching.size() != 1 ? List.of() : List.copyOf(matching);
    }

    private static boolean unsafe(String value) {
        return value.codePoints().anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT);
    }
    @Override public String toString() { return "CompanionMessageTarget(redacted)"; }
}
