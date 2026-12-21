package uk.co.traynor.privategallery.novaos2

import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.home2.SpaceContext

class NovaUsageReview107UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun changingPeriodAndClearingReviewRequireNewExplicitRead() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "usage-review-${UUID.randomUUID()}")
        val isolated = object : ContextWrapper(context) {
            override fun getFilesDir() = File(root, "files").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
        }
        val owner = Any()
        try {
            EvidenceAccess.primary(isolated, owner, { owner }, { true }, { ByteArray(32) { 18 } }, Any()).use { lease ->
                SpaceContext(isolated, lease).use { space ->
                    compose.setContent { MaterialTheme {
                        NovaStorageWorkspace(space, emptyMap(), false, {}, space::current)
                    } }
                    compose.onNodeWithTag("storage-review-apps").performScrollTo().performClick()
                    compose.onNodeWithTag("nova-usage-permission-status").performScrollTo().assertIsDisplayed()
                    compose.onNodeWithText("Read activity for this period").performScrollTo().performClick()
                    compose.onNodeWithTag("nova-usage-clear-review").performScrollTo().assertIsDisplayed()
                    compose.onNodeWithText("Today").performScrollTo().performClick()
                    compose.onNodeWithTag("nova-usage-clear-review").assertDoesNotExist()
                    compose.onNodeWithText("Read activity for this period").performScrollTo().performClick()
                    compose.onNodeWithTag("nova-usage-clear-review").performScrollTo().performClick()
                    compose.onNodeWithTag("nova-usage-clear-review").assertDoesNotExist()
                    compose.onNodeWithText("Read activity for this period").performScrollTo().assertIsDisplayed()
                }
            }
        } finally { root.deleteRecursively() }
    }
}
