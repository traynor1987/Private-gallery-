package uk.co.traynor.privategallery.novaos2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverRoadmapTest {
    @Test fun onlyMetadataForTheCurrentBuildIsShown() {
        val source = """{"schema":1,"sourceBuild":106,"targetBuild":107,"items":["Private Camera"]}"""
        assertEquals(DiscoverRoadmap(107, listOf("Private Camera")), DiscoverRoadmap.decode(source, 106))
        assertTrue(runCatching { DiscoverRoadmap.decode(source, 105) }.isFailure)
        assertTrue(runCatching { DiscoverRoadmap.decode(source.replace("107", "106"), 106) }.isFailure)
        assertTrue(runCatching { DiscoverRoadmap.decode(source.replace("Private Camera", ""), 106) }.isFailure)
    }
}
