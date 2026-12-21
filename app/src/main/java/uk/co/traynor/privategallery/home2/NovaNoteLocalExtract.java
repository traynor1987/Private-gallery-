package uk.co.traynor.privategallery.home2;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/** Deterministic local extract, not an AI inference or task suggestion. Pure text only. */
final class NovaNoteLocalExtract {
    private static final int MAX_BODY = 32_000;
    private static final int MAX_PASSAGES = 3;
    private static final int MAX_PASSAGE = 160;
    private static final Pattern BOUNDARY =
            Pattern.compile("(?<=[.!?])\\s+|[\\r\\n\\u2028\\u2029]+");

    private NovaNoteLocalExtract() {}

    static List<String> passages(String savedBody) {
        if (savedBody == null || savedBody.length() > MAX_BODY) {
            throw new IllegalArgumentException("Invalid note body");
        }
        List<String> passages = new ArrayList<>();
        for (String raw : BOUNDARY.split(savedBody)) {
            int start = 0, end = raw.length();
            while (start < end && spacing(raw.charAt(start))) start++;
            while (end > start && spacing(raw.charAt(end - 1))) end--;
            if (start == end) continue;
            end = Math.min(end, start + MAX_PASSAGE);
            // Do not produce a dangling half-surrogate by clipping a passage.
            if (end < raw.length() && end > start && Character.isHighSurrogate(raw.charAt(end - 1))
                    && Character.isLowSurrogate(raw.charAt(end))) end--;
            if (end > start) passages.add(raw.substring(start, end));
            if (passages.size() == MAX_PASSAGES) break;
        }
        return Collections.unmodifiableList(passages);
    }

    private static boolean spacing(char value) {
        return Character.isWhitespace(value) || Character.isSpaceChar(value);
    }
}
