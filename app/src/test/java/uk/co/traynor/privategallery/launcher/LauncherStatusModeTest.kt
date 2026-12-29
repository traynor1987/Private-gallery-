package uk.co.traynor.privategallery.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherStatusModeTest {
    @Test fun existingPreferenceIsPreservedAndExplicitModeWins() {
        assertEquals(LauncherStatusMode.ONE_UI, LauncherStatusMode.fromStored(null, true))
        assertEquals(LauncherStatusMode.HIDDEN, LauncherStatusMode.fromStored(null, false))
        assertEquals(LauncherStatusMode.NOVAOS, LauncherStatusMode.fromStored("NOVAOS", false))
        assertEquals(LauncherStatusMode.ONE_UI, LauncherStatusMode.fromStored("invalid", true))
    }

    @Test fun integratedModeHidesOnlyWithVisibleEligibleClock() {
        assertTrue(launcherHomeStatusBarOverride(LauncherStatusMode.NOVAOS, true, true, true))
        assertFalse(launcherHomeStatusBarOverride(LauncherStatusMode.NOVAOS, false, true, true))
        assertFalse(launcherHomeStatusBarOverride(LauncherStatusMode.NOVAOS, true, false, true))
        assertFalse(launcherHomeStatusBarOverride(LauncherStatusMode.NOVAOS, true, true, false))
        assertFalse(launcherHomeStatusBarOverride(LauncherStatusMode.ONE_UI, true, true, true))
        assertTrue(launcherHomeStatusBarOverride(LauncherStatusMode.HIDDEN, true, false, false))
    }

    @Test fun mobileSignalPermissionNeedsForegroundUnlockedUnprotectedNormalHome() {
        fun allowed(
            mode: LauncherStatusMode = LauncherStatusMode.NOVAOS,
            foreground: Boolean = true,
            unprotected: Boolean = true,
            normalEnvironment: Boolean = true,
            deviceReady: Boolean = true,
            testEdition: Boolean = false,
        ) = launcherHomeSignalRequestAllowed(mode, foreground, unprotected, normalEnvironment, deviceReady, testEdition)

        assertTrue(allowed())
        assertFalse(allowed(mode = LauncherStatusMode.ONE_UI))
        assertFalse(allowed(mode = LauncherStatusMode.HIDDEN))
        assertFalse(allowed(foreground = false))
        assertFalse(allowed(unprotected = false)) // Includes paused Sanctuary sessions.
        assertFalse(allowed(normalEnvironment = false))
        assertFalse(allowed(deviceReady = false))
        assertFalse(allowed(testEdition = true))
    }

    @Test fun batteryUsesActualScaleOrUnknown() {
        assertEquals(96, launcherBatteryPercent(48, 50))
        assertEquals(0, launcherBatteryPercent(0, 100))
        assertNull(launcherBatteryPercent(-1, 100))
        assertNull(launcherBatteryPercent(10, 0))
        assertNull(launcherBatteryPercent(101, 100))
    }
}
