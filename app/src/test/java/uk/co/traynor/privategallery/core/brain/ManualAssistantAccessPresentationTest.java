package uk.co.traynor.privategallery.core.brain;

import static uk.co.traynor.privategallery.core.brain.ManualAssistantAccessPolicy.*;
public final class ManualAssistantAccessPresentationTest {
    private static void require(boolean result) { if(!result) throw new AssertionError(); }
    @org.junit.Test public void distinguishesExplicitDenyFromFailClosedUnavailable() {
        var ask=fresh(Decision.ASK_EVERY_TIME); var deny=fresh(Decision.DENY);
        require(presentation(defaultState())==Presentation.ASK_EVERY_TIME);
        require(presentation(ask)==Presentation.ASK_EVERY_TIME);
        require(presentation(deny)==Presentation.DENIED);
        require(presentation(unavailable())==Presentation.UNAVAILABLE_BLOCKED);
        require(presentation(decodeBound(null, deny.revision()))==Presentation.UNAVAILABLE_BLOCKED);
        require(presentation(decodeBound(encode(ask), deny.revision()))==Presentation.UNAVAILABLE_BLOCKED);
        require(presentation(new State(null,deny.revision()))==Presentation.UNAVAILABLE_BLOCKED);
        require(presentation(new State(Decision.DENY,null))==Presentation.UNAVAILABLE_BLOCKED);
        require(presentation(null)==Presentation.UNAVAILABLE_BLOCKED);
    }
    @org.junit.Test public void unavailableMayBeRepairedOnlyByRestrictiveDeny() {
        require(canChoose(unavailable(),Decision.DENY));
        require(!canChoose(unavailable(),Decision.ASK_EVERY_TIME));
        require(!canChoose(unavailable(),null));
        require(!canChoose(null,Decision.ASK_EVERY_TIME));
        require(canChoose(fresh(Decision.DENY),Decision.ASK_EVERY_TIME));
        require(!canChoose(fresh(Decision.DENY),Decision.DENY));
        require(canChoose(defaultState(),Decision.DENY));
        require(!canChoose(defaultState(),Decision.ASK_EVERY_TIME));
    }
    public static void main(String[] args) {
        var test = new ManualAssistantAccessPresentationTest();
        test.distinguishesExplicitDenyFromFailClosedUnavailable();
        test.unavailableMayBeRepairedOnlyByRestrictiveDeny();
        System.out.println("2 ManualAssistantAccessPresentation tests passed");
    }
}
