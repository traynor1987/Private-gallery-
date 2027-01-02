package uk.co.traynor.privategallery.core.companion;

/** Generic, source-free status for the currently verified volatile incoming event.
 * Only an actual saved advisory with concern evidence may produce an attention warning.
 * NONE is deliberately distinct from a completed lower-concern analysis.
 */
public enum CompanionIncomingAnalysis {
    NONE("No current incoming message", false, false),
    PENDING("AI analysis pending", false, false),
    EXCLUDED("Not included in automatic AI analysis", false, true),
    UNAVAILABLE("AI analysis unavailable or unconfirmed", false, true),
    LOWER("AI analysis saved · lower concern", false, true),
    INSUFFICIENT("AI analysis saved · insufficient evidence", false, true),
    CAUTION("AI analysis saved · caution", true, true),
    HARMFUL("AI analysis saved · potentially harmful", true, true);

    public final String label;
    public final boolean warning;
    public final boolean reviewable;

    CompanionIncomingAnalysis(String label, boolean warning, boolean reviewable) {
        this.label = label;
        this.warning = warning;
        this.reviewable = reviewable;
    }

    public boolean visible() { return this != NONE; }

    /** One verified presentation marker, not the total unread message count. */
    public boolean popupVisible(boolean normalPreviews, boolean exactPractical) {
        return this != NONE && (this != LOWER || normalPreviews || practicalReady(exactPractical));
    }

    /** Generic private attention is independent of preview-text and durable-receipt
     * consent. Call only after an exact eligible marker and current surface admission. */
    public boolean privateAlertVisible(boolean attentionOptedIn) {
        return attentionOptedIn && visible();
    }

    /** A saved lower-concern classification is not enough to signal a reminder.
     * The exact current visible-lease practical-intent check must also have passed.
     * This is a separate helpful affordance, not a Guardian warning. */
    public boolean practicalReady(boolean exactPractical) {
        return this == LOWER && exactPractical;
    }

    /** Shared presentation for collapsed Home and outside cards. Never accept text or
     * practical actions for a warning, pending, excluded or unconfirmed result, even
     * if a caller retains a previously authorised lower-concern preview. */
    public String popupBody(boolean normalPreviewAllowed, boolean exactPractical, String verifiedLowerPreview) {
        return switch(this) {
            case HARMFUL -> "Potentially harmful message. Review when ready.";
            case CAUTION -> "A message may be upsetting. Review when ready.";
            case LOWER -> normalPreviewAllowed && verifiedLowerPreview != null && !verifiedLowerPreview.isBlank()
                    ? verifiedLowerPreview
                    : practicalReady(exactPractical) ? "A message may contain a reminder." : "New message · review privately";
            default -> label;
        };
    }
    public String popupAction(boolean exactPractical) {
        return warning ? "Review safely" : practicalReady(exactPractical) ? "Set reminder" : "View";
    }

    /** A completed receipt is not a saved advisory. A submission still in the
     * exact deferred queue may be pending; an unconfirmed retired claim is not. */
    public static CompanionIncomingAnalysis unsaved(boolean eligible, boolean connectionAvailable,
            boolean deferred, boolean claimed, boolean previouslySaved) {
        if (previouslySaved) return UNAVAILABLE;
        if (!eligible) return claimed ? UNAVAILABLE : EXCLUDED;
        if (!connectionAvailable) return UNAVAILABLE;
        if (deferred) return PENDING;
        return UNAVAILABLE;
    }
}
