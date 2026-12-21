package uk.co.traynor.privategallery.launcher;

import java.util.HashSet;
import java.util.Map;

final class LauncherUnreadBadgePolicy {
    private LauncherUnreadBadgePolicy() {}

    static Integer combine(Integer sms, Integer mms) {
        if (sms == null || mms == null || sms < 0 || mms < 0) return null;
        long sum = (long) sms + mms;
        return sum <= Integer.MAX_VALUE ? (int) sum : null;
    }

    static Integer readCombined(java.util.function.BooleanSupplier allowed,
            java.util.function.Supplier<Integer> sms, java.util.function.Supplier<Integer> mms) {
        try {
            if (!allowed.getAsBoolean()) return null;
            Integer first = sms.get();
            if (first == null || first < 0 || !allowed.getAsBoolean()) return null;
            Integer second = mms.get();
            if (!allowed.getAsBoolean()) return null;
            return combine(first, second);
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    static int forMembers(Iterable<String> members, Map<String, Integer> counts) {
        long sum = 0;
        HashSet<String> unique = new HashSet<>();
        for (String member : members) {
            if (!unique.add(member)) continue;
            Integer count = counts.get(member);
            if (count != null && count > 0) sum += count;
            if (sum > Integer.MAX_VALUE) return 0;
        }
        return (int) sum;
    }
}
