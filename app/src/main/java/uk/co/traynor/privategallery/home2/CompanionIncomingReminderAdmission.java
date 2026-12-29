package uk.co.traynor.privategallery.home2;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Exact-source read gate. Missing or withdrawn authority fails closed before and after the read. */
final class CompanionIncomingReminderAdmission {
    private CompanionIncomingReminderAdmission() {}

    static <T> T read(BooleanSupplier authorized, BooleanSupplier practical, Supplier<T> readSuggestion) {
        if (!authorized.getAsBoolean() || !practical.getAsBoolean() || !authorized.getAsBoolean()) return null;
        T value = readSuggestion.get();
        if (value == null || !authorized.getAsBoolean() || !practical.getAsBoolean() ||
                !authorized.getAsBoolean()) return null;
        return value;
    }
}
