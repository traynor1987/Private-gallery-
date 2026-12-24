package uk.co.traynor.privategallery.novaos2

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OwnerEvidence107Test {
    @Test fun localNextChecksNeverInventOutcomesOrRepeatPassedRows() {
        val record = OwnerAcceptanceRecord(mapOf(0 to OwnerResult.PASS, 1 to OwnerResult.PARTIAL,
            2 to OwnerResult.FAIL, 3 to OwnerResult.BLOCKED, 4 to OwnerResult.SKIP),
            mapOf(2 to OwnerObservation.FOLD_COVER))
        val report = ownerNextChecksReport(107, record)
        assertTrue(report.indexOf("owner-3 ·") < report.indexOf("owner-2 ·"))
        assertTrue(report.indexOf("owner-2 ·") < report.indexOf("owner-4 ·"))
        assertTrue(report.contains("Recorded context: Physical Fold cover display"))
        assertFalse(report.contains("owner-1 ·"))
        assertTrue(report.contains("Untested 79"))
        assertTrue(report.contains("73 additional incomplete checks"))
        val allPass = OwnerAcceptanceRecord(ownerAcceptanceChecks.associate { it.index to OwnerResult.PASS })
        assertTrue(ownerNextChecksReport(107, allPass).contains("Independent certification is still separate"))
        assertEquals(5, record.results.size)
    }


    @Test fun legacyNumericStatusesRoundTripWithoutInventingContextOrOutcomes() {
        val old = """{"0":"PASS","51":"FAIL","75":"PARTIAL","83":"BLOCKED"}"""
        val saved = readOwnerAcceptanceRecord(old)
        assertEquals(mapOf(0 to OwnerResult.PASS, 51 to OwnerResult.FAIL,
            75 to OwnerResult.PARTIAL, 83 to OwnerResult.BLOCKED), saved.results)
        assertTrue(saved.observations.isEmpty())
        val serialized = JSONObject(ownerAcceptanceRecordJson(saved))
        assertEquals(JSONObject(old).keys().asSequence().toSet(), serialized.keys().asSequence().toSet())
        assertEquals(saved, readOwnerAcceptanceRecord(serialized.toString()))
        assertNull(saved.results[80])
        assertEquals(84, ownerAcceptanceChecks.size)
    }

    @Test fun metadataDoesNotSetResultAndCannotFollowChangedStatus() {
        val empty = OwnerAcceptanceRecord()
        assertEquals(empty, ownerRecordObservation(empty, 0, OwnerObservation.FOLD_COVER))
        val partial = ownerRecordResult(empty, 0, OwnerResult.PARTIAL)
        val context = ownerRecordObservation(partial, 0, OwnerObservation.FOLD_INNER)
        assertEquals(partial.results, context.results)
        assertEquals(OwnerObservation.FOLD_INNER, context.observations[0])
        assertEquals(context, ownerRecordResult(context, 0, OwnerResult.PARTIAL))
        assertEquals(emptyMap<Int, OwnerObservation>(), ownerRecordResult(context, 0, OwnerResult.PASS).observations)
        assertEquals(empty, ownerRecordResult(context, 0, OwnerResult.UNTESTED))
        assertEquals(partial, ownerRecordObservation(context, 0, null))
        assertEquals(context, readOwnerAcceptanceRecord(ownerAcceptanceRecordJson(context)))
        assertTrue(runCatching { ownerRecordObservation(context, 84, OwnerObservation.FOLD_COVER) }.isFailure)
    }

    @Test fun ignoreMalformedForeignOrStaleObservationWhilePreservingKnownOutcomes() {
        val input = """
            {"0":"PASS","1":"PARTIAL","2":"UNTESTED","83":"FAIL",
            "_evidence_v1":{"0":{"result":"FAIL","context":"FOLD_COVER"},
            "1":{"result":"PARTIAL","context":"FOLD_INNER"},"2":{"result":"UNTESTED","context":"OTHER_DEVICE"},
            "83":{"result":"FAIL","context":"PRIVATE_NOT_SUPPORTED"},"84":{"result":"PASS","context":"FOLD_COVER"}}}
        """.trimIndent()
        val saved = readOwnerAcceptanceRecord(input)
        assertEquals(mapOf(0 to OwnerResult.PASS, 1 to OwnerResult.PARTIAL, 83 to OwnerResult.FAIL), saved.results)
        assertEquals(mapOf(1 to OwnerObservation.FOLD_INNER), saved.observations)
        assertFalse(ownerAcceptanceRecordJson(saved).contains("PRIVATE_NOT_SUPPORTED"))
        assertEquals(saved, readOwnerAcceptanceRecord(ownerAcceptanceRecordJson(saved)))
    }

    @Test fun markdownExplicitlySeparateOwnerContextFromIndependentCertification() {
        val result = ownerRecordObservation(ownerRecordResult(OwnerAcceptanceRecord(), 83, OwnerResult.PARTIAL),
            83, OwnerObservation.SYNTHETIC_FIXTURE)
        val markdown = ownerEvidenceMarkdown(107, 107, true, result)
        assertTrue(markdown.contains("Edition: Test Edition"))
        assertTrue(markdown.contains("Source build: 107"))
        assertTrue(markdown.contains("neither results nor context are independently verified"))
        assertTrue(markdown.contains("Untested: 83"))
        assertTrue(markdown.contains("Pass: 0"))
        assertTrue(markdown.contains("owner-84 | "))
        assertTrue(markdown.contains("| Partial | Synthetic fixture |"))
        val ids = markdown.lineSequence().mapNotNull {
            Regex("^\\| owner-(\\d+) \\|").find(it)?.groupValues?.get(1)?.toInt()
        }.toList()
        assertEquals((1..84).toList(), ids.sorted())
        assertEquals(84, ids.distinct().size)
        assertFalse(markdown.contains("| Pass |"))
        assertTrue(ownerEvidenceMarkdown(107, 107, false, result).contains("Edition: Ordinary"))
    }

    @Test fun fullRecordFitsExistingEncryptedStoreWithoutChangingStableReportSchemas() {
        val full = OwnerAcceptanceRecord(ownerAcceptanceChecks.associate { it.index to OwnerResult.BLOCKED },
            ownerAcceptanceChecks.associate { it.index to OwnerObservation.SYNTHETIC_FIXTURE })
        val encoded = ownerAcceptanceRecordJson(full)
        assertTrue(encoded.encodeToByteArray().size <= 8192)
        assertEquals(full, readOwnerAcceptanceRecord(encoded))
        val existing = JSONObject(ownerReportJson(107, full.results))
        assertEquals(1, existing.getInt("schema"))
        assertEquals(84, existing.getJSONArray("checks").length())
        assertFalse(existing.has("_evidence_v1"))
    }
}
