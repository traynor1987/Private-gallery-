package uk.co.traynor.privategallery.novaos2

import org.junit.Assert.assertEquals
import org.junit.Test

class NovaPrivacyDashboardTest {
    @Test fun guardianAccessRevocationOverridesAnOldConnectedFlag() {
        assertEquals(NovaPrivacyGuardian.ACCESS_OFF, NovaPrivacyGuardian.from(false, true, true))
        assertEquals(NovaPrivacyGuardian.DISCONNECTED, NovaPrivacyGuardian.from(true, false, true))
        assertEquals(NovaPrivacyGuardian.CAPTURE_OFF, NovaPrivacyGuardian.from(true, true, false))
        assertEquals(NovaPrivacyGuardian.CAPTURE_ACTIVE, NovaPrivacyGuardian.from(true, true, true))
    }

    @Test fun approximateLocationIsNotReportedAsPrecise() {
        assertEquals(NovaPrivacyLocation.OFF, NovaPrivacyLocation.from(false, false))
        assertEquals(NovaPrivacyLocation.APPROXIMATE, NovaPrivacyLocation.from(false, true))
        assertEquals(NovaPrivacyLocation.PRECISE, NovaPrivacyLocation.from(true, true))
    }

    @Test fun mediaGrantsDistinguishLegacySelectedAndFullWithoutInferringActivity() {
        assertEquals(NovaPrivacyMedia.LEGACY, NovaPrivacyMedia.from(32, null, null, null, true))
        assertEquals(NovaPrivacyMedia.OFF, NovaPrivacyMedia.from(32, null, null, null, false))
        assertEquals(NovaPrivacyMedia.UNAVAILABLE, NovaPrivacyMedia.from(32, null, null, null, null))
        assertEquals(NovaPrivacyMedia.IMAGES, NovaPrivacyMedia.from(33, true, false, true, null))
        assertEquals(NovaPrivacyMedia.OFF, NovaPrivacyMedia.from(33, false, false, true, null))
        assertEquals(NovaPrivacyMedia.SELECTED, NovaPrivacyMedia.from(34, false, false, true, null))
        assertEquals(NovaPrivacyMedia.IMAGES_SELECTED, NovaPrivacyMedia.from(34, true, false, true, null))
        assertEquals(NovaPrivacyMedia.VIDEOS_SELECTED, NovaPrivacyMedia.from(34, false, true, true, null))
        assertEquals(NovaPrivacyMedia.FULL, NovaPrivacyMedia.from(37, true, true, false, null))
        assertEquals(NovaPrivacyMedia.UNAVAILABLE, NovaPrivacyMedia.from(37, true, false, null, null))
    }

    @Test fun missingSystemReportsRemainUnavailable() {
        assertEquals(NovaPrivacyAccess.UNAVAILABLE, NovaPrivacyAccess.from(null))
        assertEquals(NovaPrivacyVpn.UNAVAILABLE, NovaPrivacyVpn.from(null))
        assertEquals(NovaPrivacyVpn.OFF, NovaPrivacyVpn.from(false))
        assertEquals(NovaPrivacyVpn.ACTIVE, NovaPrivacyVpn.from(true))
    }
}
