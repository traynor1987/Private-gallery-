package uk.co.traynor.privategallery.core.guardian;

import static org.junit.Assert.*;
import static uk.co.traynor.privategallery.core.guardian.AdaptiveSanctuaryDecision112.*;
import org.junit.Test;
import java.util.List;
import java.util.Set;

public class AdaptiveSanctuaryDecision112Test {
    private static final long NOW = 100 * MINUTE;
    private static final String PROFILE = "a".repeat(64), CHAT = "b".repeat(64);
    private static final Grant GRANT = new Grant(true, PROFILE, 30, 45, 15, 2, 2);
    private Evidence e(String id, Severity s, long at) {
        return new Evidence(id.repeat(64), CHAT, s, at, true, true, false);
    }
    private Outcome decision(Session session, Evidence input, List<Evidence> past, long now) {
        return decide(GRANT, PROFILE, true, false, now, session, input, past, Set.of(), true);
    }
    @Test public void quietAndUncertainNeverTrigger() {
        for (Severity s : List.of(Severity.LOWER, Severity.UNCERTAIN))
            assertEquals(Decision.NONE, decision(null, e("c", s, NOW), List.of(), NOW).kind());
    }
    @Test public void oneOffAndDuplicatesRecommendOnly() {
        Evidence first = e("c", Severity.HIGH, NOW);
        assertEquals(Decision.RECOMMEND, decision(null, first, List.of(first,first), NOW).kind());
    }
    @Test public void repeatedDistinctStartAndOnlyFreshSeriousExtend() {
        Evidence first = e("c", Severity.HIGH, NOW-1), second = e("d", Severity.HIGH,NOW);
        Outcome start = decision(null, second, List.of(first), NOW);
        assertEquals(Decision.START, start.kind());
        Session session = start.next();
        assertEquals(NOW + 30*MINUTE, session.expires());
        assertEquals(Decision.NONE, decision(session, second, List.of(), NOW+1).kind());
        assertEquals(Decision.NONE, decision(session,e("e",Severity.CAUTION,NOW+1),List.of(),NOW+1).kind());
        Outcome extend = decision(session,e("e",Severity.HIGH,NOW+2),List.of(),NOW+2);
        assertEquals(Decision.EXTEND, extend.kind());
        assertEquals(NOW +45*MINUTE, extend.next().expires());
        assertEquals(Decision.NONE, decision(extend.next(),e("f",Severity.THREAT_LIKE,NOW+3),List.of(),NOW+3).kind());
        assertEquals(Decision.END, decision(extend.next(),null,List.of(),NOW+45*MINUTE).kind());
    }
    @Test public void cannotRearmFromAlreadyHandledOrDuringCooldown() {
        Evidence event = e("c",Severity.THREAT_LIKE,NOW);
        assertEquals(Decision.NONE,decide(GRANT,PROFILE,true,false,NOW,null,event,List.of(),Set.of(event.captureId()),true).kind());
        assertEquals(Decision.NONE,decide(GRANT,PROFILE,true,false,NOW,null,event,List.of(),Set.of(),false).kind());
        assertEquals(Decision.NONE,decide(GRANT,PROFILE,true,false,NOW,null,event,List.of(),null,true).kind());
    }
    @Test public void consentAndOwnerFeedbackFailClosed() {
        Evidence bad = e("c", Severity.THREAT_LIKE, NOW);
        assertEquals(Decision.NONE,decide(GRANT, "f".repeat(64),true,false,NOW,null,bad,List.of(),Set.of(),true).kind());
        assertEquals(Decision.NONE,decide(GRANT,PROFILE,false,false,NOW,null,bad,List.of(),Set.of(),true).kind());
        assertEquals(Decision.NONE,decide(GRANT,PROFILE,true,true,NOW,null,bad,List.of(),Set.of(),true).kind());
        for (Evidence denied : List.of(new Evidence(bad.captureId(),CHAT,Severity.THREAT_LIKE,NOW,false,true,false),
              new Evidence(bad.captureId(),CHAT,Severity.THREAT_LIKE,NOW,true,false,false),
              new Evidence(bad.captureId(),CHAT,Severity.THREAT_LIKE,NOW,true,true,true),
              e("c",Severity.THREAT_LIKE,NOW-FRESHNESS-1))) {
            assertEquals(Decision.NONE,decision(null,denied,List.of(),NOW).kind());
        }
        Session session = decision(null,bad,List.of(),NOW).next();
        assertNotNull(session);
        assertEquals(Decision.END,decide(GRANT,PROFILE,false,false,NOW+1,session,null,List.of(),Set.of(),true).kind());
    }
}
