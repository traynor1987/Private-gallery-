package uk.co.traynor.privategallery.core.home2

import android.graphics.Bitmap
import android.graphics.BitmapFactory

/** Caller supplies only an already-authorized encrypted note attachment. No URI or provider I/O. */
internal object NovaNoteAttachmentPreview {
    fun supports(mime: String): Boolean = NoteAttachmentPreviewPolicy.supports(mime)
    /** Caller owns the result and must recycle it when the private view retires. */
    fun decode(attachment: NovaNoteAttachment): Bitmap? {
        if (!supports(attachment.mime)) return null
        val bytes = attachment.readBytes()
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val sample = NoteAttachmentPreviewPolicy.sampleSize(
                attachment.mime, bounds.outMimeType, bounds.outWidth, bounds.outHeight)
            if (sample == 0) return null
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
            if (!NoteAttachmentPreviewPolicy.previewDimensions(decoded.width, decoded.height)) {
                decoded.recycle()
                return null
            }
            return decoded
        } finally { bytes.fill(0) }
    }
}
