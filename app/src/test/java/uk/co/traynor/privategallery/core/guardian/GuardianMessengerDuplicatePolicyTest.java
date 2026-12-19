package uk.co.traynor.privategallery.core.guardian;

import org.junit.Test;
import static org.junit.Assert.*;

public class GuardianMessengerDuplicatePolicyTest {
    @Test public void requiresEveryIndependentGate() {
        assertTrue(allowed(true, true, true, true, false, true));
        assertFalse(allowed(false, true, true, true, false, true));
        assertFalse(allowed(true, false, true, true, false, true));
        assertFalse(allowed(true, true, false, true, false, true));
        assertFalse(allowed(true, true, true, false, false, true));
        assertFalse(allowed(true, true, true, true, true, true));
        assertFalse(allowed(true, true, true, true, false, false));
    }

    @Test public void refusesOtherOrUnresolvedProfiles() {
        assertFalse(identity(-1, -1, -1, "shortcut:a", "shortcut:a", "com.facebook.orca", "FACEBOOK_MESSENGER"));
        assertFalse(identity(1, 2, 1, "shortcut:a", "shortcut:a", "com.facebook.orca", "FACEBOOK_MESSENGER"));
        assertFalse(identity(1, 1, 2, "shortcut:a", "shortcut:a", "com.facebook.orca", "FACEBOOK_MESSENGER"));
    }

    @Test public void refusesOtherAccountsAndUnprovenConversation() {
        assertFalse(identity(1, 1, 1, "shortcut:a", "shortcut:a", "com.whatsapp", "FACEBOOK_MESSENGER"));
        assertFalse(identity(1, 1, 1, "shortcut:a", "shortcut:a", "com.facebook.orca", "MAIN_WHATSAPP"));
        assertFalse(identity(1, 1, 1, "shortcut:a", "shortcut:a", "com.facebook.orca", null));
        assertFalse(identity(1, 1, 1, "shortcut:a", "shortcut:b", "com.facebook.orca", "FACEBOOK_MESSENGER"));
        assertFalse(identity(1, 1, 1, "notification:key", "notification:key", "com.facebook.orca", "FACEBOOK_MESSENGER"));
        assertFalse(identity(1, 1, 1, "shortcut:", "shortcut:", "com.facebook.orca", "FACEBOOK_MESSENGER"));
        assertFalse(identity(1, 1, 1, null, null, "com.facebook.orca", "FACEBOOK_MESSENGER"));
    }

    private boolean allowed(boolean capture, boolean optIn, boolean access, boolean verified, boolean quiet, boolean durable) {
        return GuardianMessengerDuplicatePolicy.permits(capture, optIn, access, verified, quiet, durable,
                1, 1, 1, "shortcut:a", "shortcut:a", "com.facebook.orca", "FACEBOOK_MESSENGER");
    }

    private boolean identity(long personal, long event, long row, String conversation, String stored,
                             String app, String account) {
        return GuardianMessengerDuplicatePolicy.permits(true, true, true, true, false, true,
                personal, event, row, conversation, stored, app, account);
    }
}
