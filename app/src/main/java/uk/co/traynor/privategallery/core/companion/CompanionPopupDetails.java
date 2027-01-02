package uk.co.traynor.privategallery.core.companion;

import java.util.ArrayList;
import java.util.Set;

/** Ephemeral, exact-marker presentation only; no arbitrary advisory summaries, IDs or URLs.
 * Neither a warning nor an unverified result may expose retained lower-concern text. */
public final class CompanionPopupDetails {
    public static final CompanionPopupDetails EMPTY = new CompanionPopupDetails(null, false, null, null, false);
    private final String preview;
    private final boolean link;
    private final CompanionIncomingAnalysis warning;
    private final String explanation;
    private final boolean severe;

    private CompanionPopupDetails(String preview, boolean link, CompanionIncomingAnalysis warning,
            String explanation, boolean severe) {
        this.preview = preview; this.link = link; this.warning = warning;
        this.explanation = explanation; this.severe = severe;
    }

    /** The store separately verifies lower concern, preview consent and exact unread eligibility.
     * A link affordance requires an entire safe HTTPS link, never a clipped preview. */
    public static CompanionPopupDetails preview(String reportedSender, String verifiedBody, boolean exactLink) {
        if (verifiedBody == null || verifiedBody.isBlank()) return EMPTY;
        String sender = reportedSender == null ? "" : reportedSender.codePoints()
                .filter(c -> !Character.isISOControl(c) && Character.getType(c) != Character.FORMAT)
                .limit(60).collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString().strip();
        String body = sender.isEmpty() ? verifiedBody : sender + " messaged you: " + verifiedBody;
        return new CompanionPopupDetails(body, exactLink, null, null, false);
    }

    /** Source-free local HTTPS intent on an AI-excluded, independently eligible message.
     * Never substitutes a local hint for a safety assessment. */
    public static CompanionPopupDetails excludedLocalLink() {
        return new CompanionPopupDetails(null, true, null, null, false);
    }

    /** Only fixed, qualified behavior labels from an authenticated saved advisory. */
    public static CompanionPopupDetails warning(CompanionIncomingAnalysis verified, Set<String> patterns, boolean severe) {
        if (verified == null || !verified.warning || patterns == null) return EMPTY;
        var labels = new ArrayList<String>();
        if (patterns.contains("INSULT")) labels.add("verbal abuse");
        if (patterns.contains("THREAT")) labels.add("threats");
        if (patterns.contains("GASLIGHTING") || patterns.contains("BLAME_SHIFTING") ||
                patterns.contains("GUILT") || patterns.contains("EMOTIONAL_PRESSURE") ||
                patterns.contains("COERCION")) labels.add("manipulative pressure");
        if (patterns.contains("BOUNDARY_PRESSURE") || patterns.contains("REPEATED_DEMAND") ||
                patterns.contains("REPEATED_CONTACT")) labels.add("boundary pressure");
        if (patterns.contains("PASSIVE_AGGRESSION")) labels.add("passive aggression");
        String hint = labels.isEmpty() ? null : String.join(" and ", labels.subList(0, Math.min(2, labels.size())));
        return new CompanionPopupDetails(null, false, verified, hint, severe);
    }

    public String previewText(CompanionIncomingAnalysis status, boolean normalAllowed) {
        return status == CompanionIncomingAnalysis.LOWER && normalAllowed ? preview : null;
    }

    public String body(CompanionIncomingAnalysis status, boolean normalAllowed, boolean practical) {
        if (status == CompanionIncomingAnalysis.EXCLUDED && normalAllowed && link && preview == null)
            return "Link received · not analysed by AI. Review privately.";
        if (status == warning && explanation != null)
            return (status == CompanionIncomingAnalysis.HARMFUL ? "Potentially harmful message" : "A message may be upsetting")
                    + " · possible " + explanation + ". Review privately.";
        String base = status.popupBody(normalAllowed, practical, preview);
        return status.practicalReady(practical) && normalAllowed && preview != null ? base + " · Add a reminder?" : base;
    }

    public String action(CompanionIncomingAnalysis status, boolean normalAllowed, boolean practical) {
        if (normalAllowed && link &&
                ((status == CompanionIncomingAnalysis.LOWER && preview != null && !status.practicalReady(practical)) ||
                 (status == CompanionIncomingAnalysis.EXCLUDED && preview == null)))
            return "Review link privately";
        return status.popupAction(practical);
    }

    public boolean offerSanctuary(CompanionIncomingAnalysis status) {
        return status != null && status == warning && status.warning && severe;
    }

    @Override public String toString() { return "CompanionPopupDetails(redacted)"; }
}
