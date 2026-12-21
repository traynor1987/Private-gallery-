package uk.co.traynor.privategallery.home2

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.home2.SpaceContext

/** Diagnostic-only negative control: the actual provider is always excluded, not replaced. */
class NovaCalendarSyntheticIsolationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun realProviderStaysHiddenAndAndroidPermissionAbsent() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(BuildConfig.NOVAOS_TEST_EDITION)
        assertEquals(PackageManager.PERMISSION_DENIED, base.checkSelfPermission(Manifest.permission.READ_CALENDAR))
        val root = File(base.cacheDir, "calendar-isolation-${UUID.randomUUID()}")
        val context = object : ContextWrapper(base) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
        val owner = Any()
        val key = ByteArray(32) { 72 }
        val access = EvidenceAccess.primary(context, owner, { owner }, { true }, { key.copyOf() }, Any())
        val space = SpaceContext(context, access)
        try {
            compose.setContent {
                MaterialTheme {
                    val result = NovaAndroidCalendarRange(space, listOf(LocalDate.of(2027, 1, 1)), ZoneId.of("Europe/London"))
                    if (result.availability == NovaAndroidCalendarRangePolicy.Availability.HIDDEN && result.report == null)
                        Text("Real calendar provider blocked")
                }
            }
            compose.onNodeWithText("Real calendar provider blocked").assertIsDisplayed()
            compose.onNodeWithText("Android Calendar").assertDoesNotExist()
            compose.onNodeWithText("Show Android Calendar").assertDoesNotExist()
        } finally {
            space.close()
            access.close()
            key.fill(0)
            root.deleteRecursively()
        }
    }
}
