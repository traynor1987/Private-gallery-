package uk.co.traynor.privategallery.intelligence

import java.net.URI
import java.net.URLEncoder
import java.time.Instant
import javax.net.ssl.HttpsURLConnection
import kotlin.math.roundToInt
import org.json.JSONObject

internal data class BriefingWeatherPlace(val label: String, val latitude: Double, val longitude: Double)
internal data class BriefingWeather(val temperatureC: Int, val description: String)

internal fun decodeBriefingWeather(body: String, now: Instant): BriefingWeather {
    val json = JSONObject(body)
    require(json.getJSONObject("current_units").getString("temperature_2m") == "°C")
    val current = json.getJSONObject("current")
    val age = now.epochSecond - current.getLong("time")
    require(age in -900L..5400L)
    val temperature = current.getDouble("temperature_2m")
    require(temperature in -100.0..70.0)
    val description = when (current.getInt("weather_code")) {
        0 -> "Clear"
        1, 2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55, 56, 57 -> "Drizzle"
        61, 63, 65, 66, 67 -> "Rain"
        71, 73, 75, 77, 85, 86 -> "Snow"
        80, 81, 82 -> "Showers"
        95, 96, 99 -> "Thunderstorms"
        else -> "Conditions unavailable"
    }
    return BriefingWeather(temperature.roundToInt(), description)
}

internal fun weatherPlaces(query: String): List<BriefingWeatherPlace> {
    val name = URLEncoder.encode(query, Charsets.UTF_8.name())
    val json = JSONObject(weatherRequest("https://geocoding-api.open-meteo.com/v1/search?count=4&name=$name"))
    val results = json.optJSONArray("results") ?: return emptyList()
    require(results.length() <= 4)
    return List(results.length()) { index ->
        val place = results.getJSONObject(index)
        val label = listOf(place.getString("name"), place.optString("admin1"), place.optString("country"))
            .filter { it.isNotBlank() }.distinct().joinToString(", ")
        val lat = place.getDouble("latitude")
        val lon = place.getDouble("longitude")
        require(label.length in 1..160 && label.none(Char::isISOControl) && lat in -90.0..90.0 && lon in -180.0..180.0)
        BriefingWeatherPlace(label, lat, lon)
    }.distinct()
}

internal fun weatherAt(place: BriefingWeatherPlace): BriefingWeather {
    val url = "https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}" +
        "&current=temperature_2m,weather_code&timeformat=unixtime&temperature_unit=celsius"
    return decodeBriefingWeather(weatherRequest(url), Instant.now())
}

private fun weatherRequest(url: String): String {
    val connection = URI(url).toURL().openConnection() as HttpsURLConnection
    return try {
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.setRequestProperty("Accept", "application/json")
        require(connection.responseCode == 200)
        connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            val body = CharArray(16_385)
            var size = 0
            while (size < body.size) {
                val read = reader.read(body, size, body.size - size)
                if (read == -1) break
                size += read
            }
            require(size < body.size)
            String(body, 0, size)
        }
    } finally {
        connection.disconnect()
    }
}
