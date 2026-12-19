package uk.co.traynor.privategallery.novaos2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverRoadmapTest {
    @Test fun onlyHistoricalUnsignedPrototypeUsesItsCompiledSourceVersion() {
        val prototype = "uk.co.traynor.privategallery.hiddenprototype"
        val production = "uk.co.traynor.privategallery"
        val rehearsal = production + ".testedition"
        val source = """{"schema":1,"sourceBuild":106,"targetBuild":107,"items":["Private Camera"]}"""
        fun version(installed: Int, debug: Boolean, hiddenPrototype: Boolean, id: String) =
            DiscoverRoadmap.sourceVersion(installed, 106, debug, hiddenPrototype, id)
        assertEquals(106, version(71, true, true, prototype))
        assertEquals(DiscoverRoadmap(107, listOf("Private Camera")),
            DiscoverRoadmap.decode(source, version(71, true, true, prototype)))
        for (id in listOf(production, rehearsal, production + ".capture77.guardianprobe")) {
            assertEquals(71, version(71, true, true, id))
            assertTrue(runCatching { DiscoverRoadmap.decode(source, version(71, true, true, id)) }.isFailure)
        }
        assertEquals(71, version(71, false, true, prototype))
        assertEquals(71, version(71, true, false, prototype))
        assertEquals(105, version(105, true, true, prototype))
        assertEquals(106, version(106, false, false, production))
        assertTrue(runCatching { DiscoverRoadmap.decode(source, version(105, false, false, production)) }.isFailure)
    }

    @Test fun onlyMetadataForTheCurrentBuildIsShown() {
        val source = """{"schema":1,"sourceBuild":106,"targetBuild":107,"items":["Private Camera"]}"""
        assertEquals(DiscoverRoadmap(107, listOf("Private Camera")), DiscoverRoadmap.decode(source, 106))
        assertTrue(runCatching { DiscoverRoadmap.decode(source, 105) }.isFailure)
        assertTrue(runCatching { DiscoverRoadmap.decode(source.replace("107", "106"), 106) }.isFailure)
        assertTrue(runCatching { DiscoverRoadmap.decode(source.replace("Private Camera", ""), 106) }.isFailure)
    }
}
