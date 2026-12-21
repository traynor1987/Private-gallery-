package uk.co.traynor.privategallery.core.photointelligence;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Session-local review data only. Never grants vault access or deletes a source.
 * The host must supply generation-bound authorities, clear presentation on lock,
 * and revalidate each item's source revision before dispatching existing transfers.
 * Do not persist this object, scores, or identifiers.
 */
public final class PhotoReviewPolicy implements AutoCloseable {
    public enum Source { DEVICE, PRIMARY, HIDDEN }
    public enum Destination { PRIMARY, HIDDEN }
    public record Item(Source source, String id, String revision) {
        public Item {
            Objects.requireNonNull(source);
            if (id == null || id.isBlank() || revision == null || revision.isBlank())
                throw new IllegalArgumentException("Invalid review item");
        }
    }
    public record Match(Item item, double sensitiveScore, double semanticScore) {}
    /** Immutable selections, not an authentication token or a transfer receipt. */
    public record Plan(Destination destination, List<Item> items) {
        public Plan { Objects.requireNonNull(destination); items = List.copyOf(items); }
    }
    private record Key(Source source, String id) {}
    private static final int MAX_RESULTS = 10_000;
    // Equal to the default sensitive suggestion threshold; this is a conservative destination rule.
    public static final double PRIMARY_SENSITIVE_LIMIT = 0.65;
    private final BooleanSupplier hidden;
    private final BooleanSupplier primary;
    private final LinkedHashMap<Key, Match> matches = new LinkedHashMap<>();
    private final LinkedHashSet<Key> selected = new LinkedHashSet<>();
    private boolean closed;
    private boolean primarySeen;

    public PhotoReviewPolicy(BooleanSupplier hidden, BooleanSupplier primary) {
        this.hidden = Objects.requireNonNull(hidden);
        this.primary = Objects.requireNonNull(primary);
    }
    private void requireActive() {
        if (closed || !hidden.getAsBoolean() || (primarySeen && !primary.getAsBoolean())) {
            close();
            throw new IllegalStateException("Review session ended");
        }
    }
    /**
     * Returns false when the bounded review page is full; host must report
     * incomplete scanning, not claim all photographs were reviewed.
     */
    public synchronized boolean record(Item item, double sensitiveScore, double semanticScore) {
        requireActive();
        Objects.requireNonNull(item);
        if (!Double.isFinite(sensitiveScore) || sensitiveScore < 0 || sensitiveScore > 1 ||
            !Double.isFinite(semanticScore) || semanticScore < -1 || semanticScore > 1)
            throw new IllegalArgumentException("Invalid model score");
        if (item.source() == Source.PRIMARY && !primary.getAsBoolean())
            throw new IllegalStateException("Primary authentication required");
        Key key = new Key(item.source(), item.id());
        Match old = matches.get(key);
        if (old != null && !old.item().equals(item))
            throw new IllegalArgumentException("Source changed; rescan required");
        if (old != null) return true;
        if (matches.size() >= MAX_RESULTS) return false;
        if (item.source() == Source.PRIMARY) primarySeen = true;
        matches.put(key, new Match(item, sensitiveScore, semanticScore));
        return true;
    }
    public synchronized List<Match> results() {
        requireActive();
        return List.copyOf(matches.values());
    }
    public synchronized void select(Item item, boolean value) {
        requireActive();
        Key key = new Key(item.source(), item.id());
        Match match = matches.get(key);
        if (match == null || !match.item().equals(item))
            throw new IllegalArgumentException("Item not reviewed");
        if (value) selected.add(key); else selected.remove(key);
    }
    public synchronized int selectedCount() {
        requireActive();
        return selected.size();
    }
    /** Conservative Primary destination screening, not a classifier guarantee.
     * Only explicit, reviewed Device selections below the default sensitive
     * suggestion score may enter Primary. The owner must additionally confirm
     * these are ordinary photos. No inference can authorize a transfer. */
    public static boolean primaryDestinationAllowed(List<Match> results, java.util.Set<Item> selected) {
        if (results == null || selected == null || selected.isEmpty() || selected.size() > MAX_RESULTS || results.size() > MAX_RESULTS) return false;
        var eligible = new java.util.HashSet<Item>();
        var seen = new java.util.HashSet<Key>();
        for (Match match : results) {
            if (match == null || match.item() == null ||
                !seen.add(new Key(match.item().source(), match.item().id())) ||
                !Double.isFinite(match.sensitiveScore()) || match.sensitiveScore() < 0 || match.sensitiveScore() > 1)
                return false;
            if (match.item().source() == Source.DEVICE &&
                match.sensitiveScore() < PRIMARY_SENSITIVE_LIMIT)
                eligible.add(match.item());
        }
        return eligible.containsAll(selected);
    }
    public synchronized Plan consume(Destination destination) {
        requireActive();
        Objects.requireNonNull(destination);
        if (selected.isEmpty()) throw new IllegalStateException("No selected items");
        if (destination == Destination.PRIMARY && !primary.getAsBoolean())
            throw new IllegalStateException("Primary authentication required");
        List<Item> items = new ArrayList<>(selected.size());
        for (Key key : selected) {
            if (key.source() == Source.HIDDEN)
                throw new IllegalArgumentException("Hidden Vault photo review is read-only");
            if (key.source() == Source.PRIMARY && destination == Destination.PRIMARY)
                throw new IllegalArgumentException("Already in Primary Vault");
            items.add(matches.get(key).item());
        }
        if (destination == Destination.PRIMARY && !primaryDestinationAllowed(results(), new java.util.HashSet<>(items)))
            throw new IllegalArgumentException("Only ordinary reviewed Device photos may enter Primary");
        selected.clear();
        return new Plan(destination, items);
    }
    @Override public synchronized void close() {
        closed = true;
        matches.clear();
        selected.clear();
    }
}
