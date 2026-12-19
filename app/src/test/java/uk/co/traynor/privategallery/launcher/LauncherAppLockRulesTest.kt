package uk.co.traynor.privategallery.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class LauncherAppLockRulesTest {
    @Test fun profileScopedLocksRoundTripWithoutLockingAnotherCopyOfTheApp() {
        val main = LauncherAppLockKey("com.example.chat", null)
        val friends = LauncherAppLockKey("com.example.chat", 42)
        val saved = LauncherAppLockRules.decode(LauncherAppLockRules.encode(setOf(friends)))
        assertEquals(setOf(friends), saved)
        assertFalse(main in saved)
        assertEquals("[]", LauncherAppLockRules.encode(emptySet()))
    }

    @Test fun invalidArchiveCannotSilentlyBecomeAnUnlockedPolicy() {
        listOf(
            """["com.example.chat","com.example.chat"]""",
            """["com.example.chat#-7"]""",
            """["com.example.chat#0042"]""",
            """["com.example.chat/.Activity"]""",
            """[42]""",
        ).forEach { raw ->
            assertThrows(IllegalArgumentException::class.java) { LauncherAppLockRules.decode(raw) }
        }
    }
}
