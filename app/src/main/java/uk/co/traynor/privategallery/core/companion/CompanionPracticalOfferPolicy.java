package uk.co.traynor.privategallery.core.companion;

import java.util.Set;

/** A reminder hint is not a safety assessment, permission to disclose text, or action grant. */
public final class CompanionPracticalOfferPolicy {
    private CompanionPracticalOfferPolicy() {}
    public static boolean canOffer(CompanionIncomingAnalysis analysis, boolean eligible, Set<String> intents) {
        return eligible && analysis == CompanionIncomingAnalysis.LOWER && intents != null &&
                (intents.contains("SHOPPING") || intents.contains("REMINDER"));
    }
}
