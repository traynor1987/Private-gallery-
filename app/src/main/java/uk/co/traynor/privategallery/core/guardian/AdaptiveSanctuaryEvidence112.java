package uk.co.traynor.privategallery.core.guardian;

import java.util.Collection;

/** Only strictly decisive, already validated AI metadata is admitted for automatic protection.
 * This has no body, no model calls, and no authority; it cannot create/alter a Guardian hold. */
final class AdaptiveSanctuaryEvidence112 {
    private AdaptiveSanctuaryEvidence112() {}

    static AdaptiveSanctuaryDecision112.Severity severity(String assessment, String uncertainty,
            Collection<String> patterns, int concernPoints) {
        if ("LOW_RISK".equals(assessment)) return AdaptiveSanctuaryDecision112.Severity.LOWER;
        if (!"UPSETTING".equals(assessment) || !"LOW".equals(uncertainty) || patterns == null || concernPoints <= 0)
            return AdaptiveSanctuaryDecision112.Severity.UNCERTAIN;
        if (patterns.contains("THREAT")) return AdaptiveSanctuaryDecision112.Severity.THREAT_LIKE;
        return concernPoints >= 50 ? AdaptiveSanctuaryDecision112.Severity.HIGH : AdaptiveSanctuaryDecision112.Severity.CAUTION;
    }
}
