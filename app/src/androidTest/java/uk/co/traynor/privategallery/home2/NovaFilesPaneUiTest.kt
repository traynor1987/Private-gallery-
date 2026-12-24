package uk.co.traynor.privategallery.home2

import android.provider.DocumentsContract.Document
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertTrue
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class NovaFilesPaneUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun metadataInspectorDoesNotOpenDocumentAndClearsOnRetiredPresentation() {
        val row = NovaFile("synthetic-id", "Synthetic.txt", "text/plain", null, null, 0)
        val selection = mutableStateOf<NovaFile?>(row)
        val allowed = mutableStateOf(true)
        var action: NovaFile? = null
        compose.setContent {
            MaterialTheme {
                NovaFilesInspector(selection.value, allowed.value, Modifier.fillMaxSize()) { action = it }
            }
        }
        compose.onNodeWithText("Synthetic.txt").assertIsDisplayed()
        compose.onNodeWithText("Size unavailable").assertIsDisplayed()
        compose.onNodeWithText("Last modified unavailable").assertIsDisplayed()
        compose.runOnIdle { assertNull(action) }
        compose.onNodeWithText("File actions").performClick()
        compose.runOnIdle { assertEquals(row, action); allowed.value = false }
        compose.onNodeWithText("Synthetic.txt").assertDoesNotExist()
        compose.onNodeWithText("File actions").assertDoesNotExist()
        compose.runOnIdle { allowed.value = true; selection.value = null }
        compose.onNodeWithText("Select a file or open folder details.").assertIsDisplayed()
    }

    @Test fun localPreviewRejectsBadBytesAndRetiresVisiblePixelsAndText() {
        fun encoded(w: Int, h: Int): ByteArray {
            val source = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            return try {
                source.eraseColor(android.graphics.Color.BLUE)
                ByteArrayOutputStream().use { output ->
                    assertTrue(source.compress(Bitmap.CompressFormat.PNG, 100, output))
                    output.toByteArray()
                }
            } finally { source.recycle() }
        }
        val bytes = encoded(1024, 640)
        val oversized = encoded(4097, 1)
        val image = checkNotNull(NovaFilesImagePreview.decode("image/png", bytes, bytes.size))
        try {
            assertTrue(image.width <= 512 && image.height <= 512)
            assertNull(NovaFilesImagePreview.decode("image/jpeg", bytes, bytes.size))
            assertNull(NovaFilesImagePreview.decode("image/png", oversized, oversized.size))
            assertNull(NovaFilesImagePreview.decode("image/png", byteArrayOf(1, 2, 3), 3))
            assertNull(NovaFilesImagePreview.decode("image/png", bytes, bytes.size + 1))
            val current = NovaFilesPreviewPolicy.Lease()
            val lease = mutableStateOf<NovaFilesPreviewPolicy.Lease?>(current)
            val allowed = mutableStateOf(true)
            compose.setContent {
                MaterialTheme {
                    Column {
                        NovaFilesPreviewContent(lease.value, allowed.value,
                            NovaFilesAccess.Preview("Synthetic local preview", false), image)
                    }
                }
            }
            compose.onNodeWithTag("nova-files-text-preview").assertIsDisplayed()
            compose.onNodeWithTag("nova-files-image-preview").assertIsDisplayed()
            compose.runOnIdle { allowed.value = false; current.retire() }
            compose.onNodeWithTag("nova-files-image-preview").assertDoesNotExist()
            compose.onNodeWithTag("nova-files-text-preview").assertDoesNotExist()
            compose.runOnIdle { allowed.value = true }
            compose.onNodeWithTag("nova-files-image-preview").assertDoesNotExist()
            compose.onNodeWithTag("nova-files-text-preview").assertDoesNotExist()
            compose.runOnIdle { lease.value = null }
        } finally {
            bytes.fill(0); oversized.fill(0); image.recycle()
        }
    }

    @Test fun breadcrumbsExposeOnlyVisitedAncestorsAndNeverCurrentFolderAsAction() {
        val root = NovaFile("root", "Root", Document.MIME_TYPE_DIR, null, null, 0)
        val first = root.copy(id = "one", name = "One")
        val second = root.copy(id = "two", name = "Two")
        var ancestor = -1
        compose.setContent {
            MaterialTheme {
                Column { NovaFilesBreadcrumbs(root, listOf(first, second), true) { ancestor = it } }
            }
        }
        compose.onNodeWithTag("nova-files-ancestor-0").performClick()
        compose.runOnIdle { assertEquals(0, ancestor) }
        compose.onNodeWithTag("nova-files-ancestor-1").performClick()
        compose.runOnIdle { assertEquals(1, ancestor) }
        compose.onNodeWithTag("nova-files-current-folder").assertIsDisplayed()
        compose.onNodeWithTag("nova-files-ancestor-2").assertDoesNotExist()
    }
}
