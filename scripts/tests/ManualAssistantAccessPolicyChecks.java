import java.nio.charset.StandardCharsets;
import uk.co.traynor.privategallery.core.brain.ManualAssistantAccessPolicy;
import uk.co.traynor.privategallery.core.brain.ManualAssistantAccessPolicy.Decision;
import uk.co.traynor.privategallery.core.brain.ManualAssistantAccessPolicy.State;

/** Standalone host checks: no Android classes, model data or backend calls. */
public final class ManualAssistantAccessPolicyChecks {
    private static int checks = 0;
    private static void verify(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        checks++;
    }
    private static byte[] bytes(String text) { return text.getBytes(StandardCharsets.US_ASCII); }
    public static void main(String[] args) {
        var ask = ManualAssistantAccessPolicy.fresh(Decision.ASK_EVERY_TIME);
        var deny = ManualAssistantAccessPolicy.fresh(Decision.DENY);
        verify(ManualAssistantAccessPolicy.decodeBound(null, null).allowsReview(), "legacy still asks");
        verify(ask.allowsReview(), "manual review eligible");
        verify(!deny.allowsReview(), "deny never eligible");
        verify(!ManualAssistantAccessPolicy.unavailable().allowsReview(), "unavailable denies");
        verify(!new State(Decision.ASK_EVERY_TIME, "not-uuid").allowsReview(), "reject malformed in-memory revision");
        verify(ManualAssistantAccessPolicy.decodeBound(ManualAssistantAccessPolicy.encode(ask), ask.revision()).equals(ask), "ask round trip");
        verify(ManualAssistantAccessPolicy.decodeBound(ManualAssistantAccessPolicy.encode(deny), deny.revision()).equals(deny), "deny round trip");
        verify(!ManualAssistantAccessPolicy.decodeBound(null, deny.revision()).allowsReview(), "missing record");
        verify(!ManualAssistantAccessPolicy.decodeBound(ManualAssistantAccessPolicy.encode(ask), null).allowsReview(), "missing marker");
        verify(!ManualAssistantAccessPolicy.decodeBound(ManualAssistantAccessPolicy.encode(ask), deny.revision()).allowsReview(), "stale ciphertext");
        verify(!ManualAssistantAccessPolicy.decodeBound(ManualAssistantAccessPolicy.encode(ask), "unavailable").allowsReview(), "bad marker");
        var again = ManualAssistantAccessPolicy.fresh(Decision.ASK_EVERY_TIME);
        verify(!again.equals(ask), "restore Ask changes revision");
        verify(!ManualAssistantAccessPolicy.decodeBound(ManualAssistantAccessPolicy.encode(again), ask.revision()).allowsReview(), "stale approval cannot revive");
        for (String bad : new String[] {
            "", "1:ALWAYS:" + ask.revision(), "2:ASK_EVERY_TIME:" + ask.revision(),
            "1:ASK_EVERY_TIME:" + ask.revision() + ":extra",
            "1:ASK_EVERY_TIME:" + "ABCDEF12-1234-1234-1234-123456789ABC",
            "1:ASK_EVERY_TIME:" + ask.revision() + "\n",
            "1:ASK_EVERY_TIME:1-1-1-1-1",
            "1:ALLOW_ONCE:" + ask.revision()
        }) verify(!ManualAssistantAccessPolicy.decode(bytes(bad)).allowsReview(), "bad value denied: " + bad);
        try {
            ManualAssistantAccessPolicy.encode(ManualAssistantAccessPolicy.defaultState());
            throw new AssertionError("Default migration state is not writable");
        } catch (IllegalArgumentException expected) { checks++; }
        System.out.println(checks + " manual assistant restriction host checks passed");
    }
}
