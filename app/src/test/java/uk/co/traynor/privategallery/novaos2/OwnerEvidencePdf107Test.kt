package uk.co.traynor.privategallery.novaos2

import org.junit.Assert.*
import org.junit.Test

class OwnerEvidencePdf107Test {
    @Test fun pagesRetainEveryFixedCatalogueLineWithoutInventingResults() {
        val record = ownerRecordObservation(ownerRecordResult(OwnerAcceptanceRecord(), 83, OwnerResult.PARTIAL),
            83, OwnerObservation.SYNTHETIC_FIXTURE)
        val report = ownerEvidenceMarkdown(107, 107, false, record)
        val pages = ownerEvidencePdfPages(107, 107, false, record)
        assertEquals(report.lineSequence().flatMap { line ->
            if (line.isEmpty()) sequenceOf("") else line.chunked(82).asSequence()
        }.toList(), pages.flatten())
        assertTrue(pages.size in 2..16)
        assertTrue(pages.all { it.size in 1..47 })
        assertTrue(pages.flatten().all { it.length <= 82 })
        assertTrue(pages.flatten().any { it.contains("Untested: 83") })
        assertTrue(pages.flatten().any { it.contains("Pass: 0") })
        assertTrue(pages.flatten().any { it.contains("owner-84 |") })
    }
}
