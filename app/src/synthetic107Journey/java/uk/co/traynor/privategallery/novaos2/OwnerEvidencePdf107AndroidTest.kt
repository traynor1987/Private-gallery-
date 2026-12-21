package uk.co.traynor.privategallery.novaos2

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OwnerEvidencePdf107AndroidTest {
    @Test fun rendersReadableMultiPagePdfFromSyntheticCatalogue() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = File.createTempFile("synthetic-owner-observations", ".pdf", context.cacheDir)
        try {
            val record = OwnerAcceptanceRecord()
            val bytes = renderOwnerEvidencePdf(107, 107, true, record)
            assertTrue(bytes.take(5).toByteArray().contentEquals("%PDF-".encodeToByteArray()))
            file.writeBytes(bytes)
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
                assertEquals(ownerEvidencePdfPages(107, 107, true, record).size, renderer.pageCount)
                renderer.openPage(0).use { page ->
                    assertEquals(612, page.width)
                    assertEquals(792, page.height)
                }
            }
        } finally {
            file.delete()
        }
    }
}
