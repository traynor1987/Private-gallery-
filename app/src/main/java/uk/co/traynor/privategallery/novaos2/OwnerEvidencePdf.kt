package uk.co.traynor.privategallery.novaos2

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream

/** Format only the bounded owner-observation report; never accept arbitrary imported content. */
internal fun ownerEvidencePdfPages(build: Int, sourceBuild: Int, testEdition: Boolean,
    record: OwnerAcceptanceRecord): List<List<String>> {
    val report = ownerEvidenceMarkdown(build, sourceBuild, testEdition, record)
    return report.lineSequence().flatMap { line ->
        // Fixed-width font: at 10 pt, 82 columns fit inside US Letter margins.
        if (line.isEmpty()) sequenceOf("") else line.chunked(82).asSequence()
    }.toList().chunked(47)
}

internal fun renderOwnerEvidencePdf(build: Int, sourceBuild: Int, testEdition: Boolean,
    record: OwnerAcceptanceRecord): ByteArray {
    val pages = ownerEvidencePdfPages(build, sourceBuild, testEdition, record)
    require(pages.isNotEmpty() && pages.size <= 16)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        typeface = Typeface.MONOSPACE
        textSize = 10f
    }
    val document = PdfDocument()
    try {
        pages.forEachIndexed { index, lines ->
            val page = document.startPage(PdfDocument.PageInfo.Builder(612, 792, index + 1).create())
            try {
                page.canvas.drawText("NovaOS owner observations (not certification)", 36f, 36f, paint)
                lines.forEachIndexed { row, line ->
                    page.canvas.drawText(line, 36f, 58f + row * 14f, paint)
                }
                page.canvas.drawText("Page ${index + 1} of ${pages.size}", 36f, 756f, paint)
            } finally {
                document.finishPage(page)
            }
        }
        return ByteArrayOutputStream().use { out ->
            document.writeTo(out)
            out.toByteArray().also { require(it.isNotEmpty() && it.size <= 2_097_152) }
        }
    } finally {
        document.close()
    }
}
