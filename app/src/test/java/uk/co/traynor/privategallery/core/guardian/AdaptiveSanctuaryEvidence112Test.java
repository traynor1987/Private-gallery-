package uk.co.traynor.privategallery.core.guardian;
import static org.junit.Assert.*;
import static uk.co.traynor.privategallery.core.guardian.AdaptiveSanctuaryDecision112.Severity.*;
import org.junit.Test;
import java.util.List;
public class AdaptiveSanctuaryEvidence112Test {
    @Test public void requiresDecisiveConcernNotMerelyAThreatTag() {
        assertEquals(UNCERTAIN, AdaptiveSanctuaryEvidence112.severity("UNCERTAIN","LOW",List.of("THREAT"),75));
        assertEquals(UNCERTAIN, AdaptiveSanctuaryEvidence112.severity("UPSETTING","HIGH",List.of("THREAT"),75));
        assertEquals(UNCERTAIN, AdaptiveSanctuaryEvidence112.severity("UPSETTING","MEDIUM",List.of("THREAT"),75));
        assertEquals(LOWER, AdaptiveSanctuaryEvidence112.severity("LOW_RISK","LOW",List.of("THREAT"),75));
    }
    @Test public void separateStrongAndCautionAndUnusable() {
        assertEquals(THREAT_LIKE, AdaptiveSanctuaryEvidence112.severity("UPSETTING","LOW",List.of("THREAT"),75));
        assertEquals(HIGH, AdaptiveSanctuaryEvidence112.severity("UPSETTING","LOW",List.of("INSULT"),50));
        assertEquals(CAUTION, AdaptiveSanctuaryEvidence112.severity("UPSETTING","LOW",List.of("GUILT"),25));
        assertEquals(UNCERTAIN, AdaptiveSanctuaryEvidence112.severity("UPSETTING","LOW",List.of(),0));
    }
}
