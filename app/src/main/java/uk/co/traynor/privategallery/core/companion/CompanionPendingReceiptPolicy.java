package uk.co.traynor.privategallery.core.companion;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Collection;

/** Exact receipt IDs only; persist solely in an encrypted no-backup archive. */
public final class CompanionPendingReceiptPolicy {
    public static final int MAX_PENDING = 128;
    private CompanionPendingReceiptPolicy() {}
    /** A durable receipt is not permission to display. Keyguard/interactive state
     * intentionally belongs to the independently authorised presentation lease. */
    public static boolean captureAllowed(boolean credentialStorageUnlocked, boolean screenServicesKnown,
            boolean nonScreenRestrictionsAllow) {
        return credentialStorageUnlocked && screenServicesKnown && nonScreenRestrictionsAllow;
    }
    private static boolean valid(String id) { return id != null && id.matches("[a-f0-9]{64}"); }
    private static boolean matches(String current, String stored) {
        return current != null && !current.isBlank() && current.equals(stored);
    }
    public static List<String> add(String current, String stored, Collection<String> previous, Collection<String> admitted) {
        if (current == null || current.isBlank()) return List.of();
        LinkedHashSet<String> next = new LinkedHashSet<>();
        if (matches(current,stored)) for (String id : previous) if (valid(id) && next.size() < MAX_PENDING) next.add(id);
        for (String id : admitted) if (valid(id) && next.size() < MAX_PENDING) next.add(id);
        return new ArrayList<>(next);
    }
    public static List<String> project(String current, String stored, Collection<String> previous, Collection<String> eligible) {
        if (!matches(current,stored)) return List.of();
        LinkedHashSet<String> next = new LinkedHashSet<>();
        for (String id : previous)
            if (valid(id) && eligible.contains(id) && next.size() < MAX_PENDING) next.add(id);
        return new ArrayList<>(next);
    }
    public static List<String> acknowledge(Collection<String> previous, String exact) {
        List<String> next = new ArrayList<>();
        for (String id : previous) if (valid(id) && !id.equals(exact)) next.add(id);
        return next;
    }
}
