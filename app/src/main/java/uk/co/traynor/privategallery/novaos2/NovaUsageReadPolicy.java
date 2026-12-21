package uk.co.traynor.privategallery.novaos2;

import java.util.Set;

/** An in-memory, identity-bound explicit review. Never an Android permission or saved grant. */
public final class NovaUsageReadPolicy {
    private NovaUsageReadPolicy() {}
    public static final class Request {
        private final int days;
        private final Set<String> apps;
        private final boolean permission;
        public Request(int days, Set<String> apps, boolean permission) {
            if (days != 1 && days != 7) throw new IllegalArgumentException("Unsupported usage range");
            this.days = days;
            this.apps = Set.copyOf(apps);
            this.permission = permission;
        }
        public int days() { return days; }
        public boolean permission() { return permission; }
    }
    public static boolean matches(Request selected, int days, Set<String> apps,
                                   boolean permission, boolean foregroundAuthority) {
        return selected != null && foregroundAuthority && apps != null
            && selected.days == days && selected.permission == permission && selected.apps.equals(apps);
    }
}
