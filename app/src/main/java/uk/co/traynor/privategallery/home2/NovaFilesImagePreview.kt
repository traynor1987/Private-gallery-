package uk.co.traynor.privategallery.home2

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import uk.co.traynor.privategallery.core.home2.NoteAttachmentPreviewPolicy

/** Decoder receives bounded bytes from the selected SAF document; no IO or cache. */
internal object NovaFilesImagePreview {
    fun decode(mime: String, bytes: ByteArray, count: Int): Bitmap? {
        if (!NovaFilesPreviewPolicy.supportsImage(mime, null, false) ||
            !NovaFilesPreviewPolicy.validByteCount(null, count) || count > bytes.size) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, count, bounds)
        val sample = NoteAttachmentPreviewPolicy.sampleSize(mime, bounds.outMimeType, bounds.outWidth, bounds.outHeight)
        if (sample == 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, count, options) ?: return null
        if (!NoteAttachmentPreviewPolicy.previewDimensions(decoded.width, decoded.height)) {
            decoded.recycle()
            return null
        }
        return decoded
    }
}
