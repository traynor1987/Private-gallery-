package uk.co.traynor.privategallery.novaos2.working

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkingRoadLimitTest {
    private val fix = WorkingRoadFix(WorkingRoadPoint(51.5, -0.1), 9f, 0f, 2_000)

    private fun road(mph: Int?, longitude: Double = -0.1, oneWay: Int = 0) =
        WorkingRoad(listOf(WorkingRoadPoint(51.499, longitude), WorkingRoadPoint(51.501, longitude)), mph, oneWay)

    @Test fun onlyConsistentCurrentRoadCandidatesDisplayAnEstimate() {
        assertEquals(30, matchWorkingRoadLimit(fix, listOf(road(30))))
        assertEquals(30, matchWorkingRoadLimit(fix, listOf(road(30), road(30, -0.1001))))
        assertNull(matchWorkingRoadLimit(fix, listOf(road(30), road(20, -0.1001))))
        assertNull(matchWorkingRoadLimit(fix, listOf(road(30), road(null, -0.1001))))
        assertNull(matchWorkingRoadLimit(fix, listOf(road(30, oneWay = -1))))
        assertTrue(!fix.current(6_001))
    }

    @Test fun conditionalLimitsAndIncompleteExtractsFailClosed() {
        val now = Instant.parse("2026-12-17T12:00:00Z")
        val fixture = """{"osm3s":{"timestamp_osm_base":"2026-12-17T00:00:00Z"},"elements":[{"type":"way","tags":{"maxspeed":"30 mph"},"geometry":[{"lat":51.499,"lon":-0.1},{"lat":51.501,"lon":-0.1}]},{"type":"count","tags":{"ways":"1"}}]}"""
        assertEquals(30, decodeWorkingRoads(fixture, now).single().mph)
        assertTrue(runCatching { decodeWorkingRoads(fixture, now.plusSeconds(172_800)) }.isFailure)
        assertNull(decodeWorkingRoads(fixture.replace("\"30 mph\"", "\"30 mph\",\"maxspeed:conditional\":\"20 mph @ (Mo-Fr)\""), now).single().mph)
        assertTrue(runCatching { decodeWorkingRoads(fixture.replace("\"ways\":\"1\"", "\"ways\":\"2\""), now) }.isFailure)
    }
}
