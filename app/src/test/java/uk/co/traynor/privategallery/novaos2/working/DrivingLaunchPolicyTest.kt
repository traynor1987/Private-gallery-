package uk.co.traynor.privategallery.novaos2.working

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrivingLaunchPolicyTest {
    @Test fun unknownAndStationaryOfferOnlyExplicitParkedHandoff() {
        for (motion in listOf(null, false)) {
            assertEquals(DrivingLaunchAction.PARKED_HANDOFF, DrivingLaunchPolicy.action(true, false, true, motion))
            assertTrue(DrivingLaunchPolicy.canOfferParkedHandoff(true, motion))
        }
    }

    @Test fun knownMotionAndForegroundLossRefuseParkedHandoff() {
        assertEquals(DrivingLaunchAction.BLOCKED, DrivingLaunchPolicy.action(true, false, true, true))
        assertFalse(DrivingLaunchPolicy.canOfferParkedHandoff(true, true))
        for (motion in listOf(null, false, true)) {
            assertFalse(DrivingLaunchPolicy.canOfferParkedHandoff(false, motion))
            assertEquals(DrivingLaunchAction.BLOCKED, DrivingLaunchPolicy.action(true, false, false, motion))
            assertEquals(DrivingLaunchAction.BLOCKED, DrivingLaunchPolicy.action(true, true, false, motion))
            assertEquals(DrivingLaunchAction.BLOCKED, DrivingLaunchPolicy.action(false, true, true, motion))
        }
    }

    @Test fun existingAllowlistedNavigationAudioAndRoadRoutesRemainDirect() {
        for (motion in listOf(null, false, true)) {
            assertEquals(DrivingLaunchAction.DIRECT, DrivingLaunchPolicy.action(true, true, true, motion))
        }
        assertTrue(WorkingShortcut.NAVIGATION.allowedInDriving("com.google.android.apps.maps"))
        assertTrue(WorkingShortcut.AUDIO.allowedInDriving("com.spotify.music"))
        assertTrue(WorkingShortcut.ROAD_INFORMATION.allowedInDriving("uk.co.traynor.speedbuddy"))
        assertFalse(WorkingShortcut.UBER.allowedInDriving("com.ubercab.driver"))
    }

    @Test fun syntheticFreshStationaryMovingAndStaleGpsDoNotGrantInModeWorkLaunch() {
        val stationary = WorkingSpeed(1000, 0f, 1f, 1f)
        val moving = stationary.copy(metersPerSecond = 1f)
        assertEquals(false, stationary.isMoving(1000))
        assertEquals(true, moving.isMoving(1000))
        assertNull(stationary.isMoving(7000))
        assertEquals(DrivingLaunchAction.PARKED_HANDOFF, DrivingLaunchPolicy.action(true, false, true, stationary.isMoving(1000)))
        assertEquals(DrivingLaunchAction.BLOCKED, DrivingLaunchPolicy.action(true, false, true, moving.isMoving(1000)))
        assertEquals(DrivingLaunchAction.PARKED_HANDOFF, DrivingLaunchPolicy.action(true, false, true, stationary.isMoving(7000)))
    }
}
