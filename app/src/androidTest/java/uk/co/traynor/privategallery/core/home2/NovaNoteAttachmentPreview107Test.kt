package uk.co.traynor.privategallery.core.home2

import android.graphics.Bitmap
import android.graphics.Color
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import org.junit.Rule
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.home2.NovaNote
import uk.co.traynor.privategallery.home2.NovaNotesDraft
import uk.co.traynor.privategallery.home2.NovaNotesLibrary
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic images only; no provider URI, owner photo or permission. */
@RunWith(AndroidJUnit4::class)
class NovaNoteAttachmentPreview107Test {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private fun attachment(width: Int, height: Int, mime: String): NovaNoteAttachment {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val bytes = try {
            bitmap.eraseColor(Color.BLUE)
            ByteArrayOutputStream().use { stream ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
                stream.toByteArray()
            }
        } finally { bitmap.recycle() }
        return try {
            assertTrue(bytes.size <= NovaNoteAttachment.MAX_BYTES)
            NovaNoteAttachment(UUID.randomUUID().toString(), "fixture.png", mime,
                Base64.getEncoder().encodeToString(bytes))
        } finally { bytes.fill(0) }
    }

    @Test fun authenticatedAttachmentPreviewRetiresAndLimitIsVisible() {
        val base=compose.activity
        val root=File(base.cacheDir,"note-attachment-preview-${UUID.randomUUID()}")
        val context=object:ContextWrapper(base) {
            override fun getFilesDir()=File(root,"files").apply{mkdirs()}
            override fun getNoBackupFilesDir()=File(root,"private").apply{mkdirs()}
            override fun getCacheDir()=File(root,"cache").apply{mkdirs()}
        }
        val owner=Any()
        val current=AtomicReference(owner)
        var picks=0
        try {
            EvidenceAccess.primary(context,owner,{current.get()},{true},{ByteArray(32){27}},Any()).use { access ->
                SpaceContext(context,access).use { space ->
                    val source=attachment(32,32,"image/png")
                    val note=NovaNote("attachment-fixture","Synthetic note","Synthetic body",attachments=listOf(
                        source,source.copy(id=UUID.randomUUID().toString(),name="other.png"),
                        source.copy(id=UUID.randomUUID().toString(),name="third.png")))
                    val library=NovaNotesLibrary(space)
                    assertNotNull(library.save(library.read(),listOf(note)))
                    compose.setContent { MaterialTheme {
                        NovaNotesDraft(space,onBack={},openNoteId=note.id,chooseAttachment={picks++})
                    } }
                    compose.waitUntil(10_000) { compose.onAllNodesWithTag("note-attachment-limit").fetchSemanticsNodes().isNotEmpty() }
                    compose.onNodeWithTag("note-attachment-limit").performScrollTo().assertIsDisplayed()
                    compose.onNodeWithText("3 of 3 files · up to 24 KiB each").assertExists()
                    compose.onNodeWithText("Attach file (up to 24 KiB)").performScrollTo().assertIsNotEnabled()
                    compose.onNodeWithText("fixture.png").performScrollTo().performClick()
                    compose.waitUntil(10_000) { compose.onAllNodesWithTag("note-attachment-image-preview").fetchSemanticsNodes().isNotEmpty() }
                    compose.onNodeWithTag("note-attachment-image-preview").assertIsDisplayed()
                    compose.runOnIdle { current.set(Any()); assertFalse(space.current()); assertEquals(0,picks) }
                    compose.waitUntil(5_000) { compose.onAllNodesWithTag("note-attachment-image-preview").fetchSemanticsNodes().isEmpty() }
                    compose.onNodeWithText("Close").assertDoesNotExist()
                }
            }
        } finally { root.deleteRecursively() }
    }

    @Test fun localImagePreviewUsesOnlyBoundedMatchingDecodedBytes() {
        val source = attachment(1024, 512, "image/png")
        val preview = checkNotNull(NovaNoteAttachmentPreview.decode(source))
        try {
            assertEquals(512, preview.width)
            assertEquals(256, preview.height)
            assertEquals(Color.BLUE, preview.getPixel(0, 0))
        } finally { preview.recycle() }
        assertNull(NovaNoteAttachmentPreview.decode(attachment(32, 32, "image/jpeg")))
        assertNull(NovaNoteAttachmentPreview.decode(attachment(32, 32, "image/gif")))
        assertNull(NovaNoteAttachmentPreview.decode(attachment(4097, 1, "image/png")))
        assertNull(NovaNoteAttachmentPreview.decode(NovaNoteAttachment(
            UUID.randomUUID().toString(), "bad.png", "image/png", "bm90IGFuIGltYWdl")))
    }
}
