package uk.co.traynor.privategallery.core.guardian;

import org.junit.Test;
import static org.junit.Assert.*;

public class GuardianNotificationRetentionPolicyTest {
    @Test public void onlyPlainTextEnvelopeCanBeDismissed() {
        assertTrue(GuardianNotificationRetentionPolicy.textOnlyEnvelope(false, false, false, false));
        assertFalse(GuardianNotificationRetentionPolicy.textOnlyEnvelope(true, false, false, false));
        assertFalse(GuardianNotificationRetentionPolicy.textOnlyEnvelope(false, true, false, false));
        assertFalse(GuardianNotificationRetentionPolicy.textOnlyEnvelope(false, false, true, false));
        assertFalse(GuardianNotificationRetentionPolicy.textOnlyEnvelope(false, false, false, true));
    }

    @Test public void captionNeverProvesMediaRetention() {
        assertTrue(GuardianNotificationRetentionPolicy.textOnlyEntry(true, "hello", false, null));
        assertFalse(GuardianNotificationRetentionPolicy.textOnlyEntry(true, "caption", true, "image/jpeg"));
        assertFalse(GuardianNotificationRetentionPolicy.textOnlyEntry(true, "caption", true, null));
        assertFalse(GuardianNotificationRetentionPolicy.textOnlyEntry(true, "caption", false, "image/png"));
        assertFalse(GuardianNotificationRetentionPolicy.textOnlyEntry(true, "caption", false, ""));
        assertFalse(GuardianNotificationRetentionPolicy.textOnlyEntry(false, "hello", false, null));
        assertFalse(GuardianNotificationRetentionPolicy.textOnlyEntry(true, null, false, null));
        assertFalse(GuardianNotificationRetentionPolicy.textOnlyEntry(true, " \t\n\u00a0", false, null));
    }
}
