package uk.co.traynor.privategallery.intelligence

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BriefingWeatherTest {
    private val fixture = """{"current_units":{"temperature_2m":"°C"},"current":{"time":3600,"temperature_2m":9.7,"weather_code":61}}"""

    @Test fun modelReadingNeedsKnownUnitsAndCurrentTime() {
        assertEquals(BriefingWeather(10, "Rain"), decodeBriefingWeather(fixture, Instant.ofEpochSecond(4200)))
        assertTrue(runCatching { decodeBriefingWeather(fixture, Instant.ofEpochSecond(9500)) }.isFailure)
        assertTrue(runCatching { decodeBriefingWeather(fixture, Instant.ofEpochSecond(1)) }.isFailure)
        assertTrue(runCatching { decodeBriefingWeather(fixture.replace("°C", "°F"), Instant.ofEpochSecond(4200)) }.isFailure)
    }
}
