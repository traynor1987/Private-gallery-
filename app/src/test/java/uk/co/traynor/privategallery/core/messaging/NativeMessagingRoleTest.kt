package uk.co.traynor.privategallery.core.messaging

import org.junit.Assert.assertEquals
import org.junit.Test

class NativeMessagingRoleTest {
    @Test fun ordinaryBuildsAndUnavailableRoleRemainReadOnly() {
        val readOnly = NativeMessagingRoleSnapshot(false, false, false)
        assertEquals(readOnly, nativeMessagingRoleState(false, true, true, true, true))
        assertEquals(readOnly, nativeMessagingRoleState(true, false, true, true, true))
    }

    @Test fun chooserCanBeOfferedWithoutEnablingComposition() {
        assertEquals(NativeMessagingRoleSnapshot(true, false, false),
            nativeMessagingRoleState(true, true, false, false, false))
    }

    @Test fun nativeCompositionRequiresBothRoleAndDefaultPackageAndPermission() {
        assertEquals(NativeMessagingRoleSnapshot(false, true, true),
            nativeMessagingRoleState(true, true, true, true, true))
        assertEquals(NativeMessagingRoleSnapshot(false, true, false),
            nativeMessagingRoleState(true, true, true, true, false))
        assertEquals(NativeMessagingRoleSnapshot(false, false, false, needsRecovery = true),
            nativeMessagingRoleState(true, true, true, false, true))
    }
}
