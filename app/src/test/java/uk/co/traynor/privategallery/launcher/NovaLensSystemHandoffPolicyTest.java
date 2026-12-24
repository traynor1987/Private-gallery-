package uk.co.traynor.privategallery.launcher;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class NovaLensSystemHandoffPolicyTest {
    @Test public void acceptsOnlyCanonicalMainSettingsIdentity() {
        assertEquals("com.android.settings/.Settings", NovaLensSystemHandoffPolicy.select(true,
                List.of("com.android.settings/.Settings")));
        assertEquals("com.android.settings/com.android.settings.Settings", NovaLensSystemHandoffPolicy.select(true,
                List.of("com.android.settings/com.android.settings.Settings")));
    }

    @Test public void blocksProtectedAndUnknownOrClonedIdentity() {
        assertNull(NovaLensSystemHandoffPolicy.select(false, List.of("com.android.settings/.Settings")));
        assertNull(NovaLensSystemHandoffPolicy.select(true, List.of(
                "example.settings/.Settings", "com.android.settings/.Settings#42",
                "com.android.settings/.AccessibilitySettings")));
        assertNull(NovaLensSystemHandoffPolicy.select(true, List.of()));
        assertNull(NovaLensSystemHandoffPolicy.select(true, null));
    }

    @Test public void ambiguousSettingsEntryDoesNotSelectAnArbitraryTarget() {
        assertNull(NovaLensSystemHandoffPolicy.select(true, List.of(
                "com.android.settings/.Settings", "com.android.settings/com.android.settings.Settings")));
        assertEquals("com.android.settings/.Settings", NovaLensSystemHandoffPolicy.select(true,
                List.of("com.android.settings/.Settings", "com.android.settings/.Settings")));
    }
}
