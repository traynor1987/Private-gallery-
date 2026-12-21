package uk.co.traynor.privategallery.home2;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/** Pure presentation policy. Never obtains a provider or storage grant. */
final class NovaFilesPanePolicy {
    private NovaFilesPanePolicy() {}

    static boolean splitPane(float widthDp, boolean browsing, boolean transferPending) {
        return Float.isFinite(widthDp) && widthDp >= 680f && browsing && !transferPending;
    }

    /** Refuse changed rows and ambiguous duplicate IDs; metadata equality is exact. */
    static <T> T currentSelection(T selected, List<T> visible, Function<T, String> id) {
        if (selected == null || visible == null || id == null) return null;
        String expectedId = id.apply(selected);
        if (expectedId == null || expectedId.isEmpty()) return null;
        T match = null;
        for (T row : visible) {
            if (row == null || !Objects.equals(expectedId, id.apply(row))) continue;
            if (match != null) return null;
            match = row;
        }
        return Objects.equals(selected, match) ? match : null;
    }

    /** Root is index zero; only ancestors of the currently listed folder are valid. */
    static boolean ancestor(int position, int pathDepth) {
        return pathDepth > 0 && position >= 0 && position < pathDepth;
    }
}
