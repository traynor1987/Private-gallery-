package uk.co.traynor.privategallery.launcher;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Metadata-only active notification aggregation. Neither app messages nor titles are read by this policy. */
public final class LauncherNotificationBadgePolicy {
    private LauncherNotificationBadgePolicy() {}

    /** A null serial is the personal launcher profile, never a wildcard. */
    public record Source(String packageName, Long profileSerial) {}

    /** Exact Android key and group key are transient, never stored or exposed in the badge result. */
    public record Post(Source source, String key, String groupKey, boolean summary,
                       int reportedNumber, boolean eligible, boolean guarded) {}

    /** A null number represents a dot; it never means zero, one, or an unread-message count. */
    public record Badge(Integer number, boolean guarded) {
        public Badge {
            if (number != null && number <= 0) throw new IllegalArgumentException("Positive count or dot");
        }
    }

    /**
     * Use a summary only when no children exist in that exact group (including ineligible ones),
     * and deduplicate replaced keys. If any admitted notification has no reliable app-reported
     * number, use a dot rather than inventing a numeric unread total.
     */
    public static Map<Source, Badge> aggregate(List<Post> snapshot) {
        Map<Source, Map<String, Post>> bySource = new LinkedHashMap<>();
        for (Post post : snapshot) {
            if (post == null || post.source() == null || post.source().packageName() == null
                    || post.source().packageName().isBlank() || post.key() == null || post.key().isBlank()) continue;
            bySource.computeIfAbsent(post.source(), ignored -> new LinkedHashMap<>()).put(post.key(), post);
        }
        Map<Source, Badge> result = new LinkedHashMap<>();
        for (var entry : bySource.entrySet()) {
            Map<String, List<Post>> groups = new LinkedHashMap<>();
            List<Post> candidates = new ArrayList<>();
            for (Post post : entry.getValue().values()) {
                if (post.groupKey() == null) {
                    if (!post.summary()) candidates.add(post);
                } else {
                    groups.computeIfAbsent(post.groupKey(), ignored -> new ArrayList<>()).add(post);
                }
            }
            for (List<Post> group : groups.values()) {
                boolean hasChildren = group.stream().anyMatch(p -> !p.summary());
                if (hasChildren) {
                    group.stream().filter(p -> !p.summary()).forEach(candidates::add);
                } else {
                    List<Post> summaries = group.stream().filter(Post::summary).collect(java.util.stream.Collectors.toList());
                    // Multiple summaries for one group are ambiguous; don't add their counts.
                    if (summaries.size() == 1) candidates.add(summaries.get(0));
                    else if (summaries.stream().anyMatch(Post::eligible)) {
                        Post first = summaries.stream().filter(Post::eligible).findFirst().orElseThrow();
                        candidates.add(new Post(first.source(), first.key(), first.groupKey(), true, 0, true, first.guarded()));
                    }
                }
            }
            boolean admitted = false;
            boolean unknown = false;
            boolean guarded = true;
            long sum = 0;
            for (Post post : candidates) {
                if (!post.eligible()) continue;
                admitted = true;
                guarded &= post.guarded();
                if (post.reportedNumber() <= 0) unknown = true;
                else sum += post.reportedNumber();
                if (sum > Integer.MAX_VALUE) unknown = true;
            }
            if (admitted) result.put(entry.getKey(), new Badge(unknown ? null : (int) sum, guarded));
        }
        return Map.copyOf(result);
    }
}
