package uk.co.traynor.privategallery.novaos2.working

import java.net.URI
import java.net.URLEncoder
import java.time.Duration
import java.time.Instant
import javax.net.ssl.HttpsURLConnection
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import org.json.JSONObject

internal data class WorkingRoadPoint(val latitude: Double, val longitude: Double) {
    init { require(latitude in -90.0..90.0 && longitude in -180.0..180.0) }

    fun metresFrom(origin: WorkingRoadPoint): Pair<Double, Double> {
        val east = (longitude - origin.longitude) * 111_195 * cos(Math.toRadians(origin.latitude))
        return east to (latitude - origin.latitude) * 111_195
    }

    fun distanceFrom(origin: WorkingRoadPoint): Double = metresFrom(origin).let { (x, y) -> hypot(x, y) }
}

internal data class WorkingRoadFix(
    val point: WorkingRoadPoint, val accuracy: Float, val bearing: Float, val measuredAt: Long,
) {
    fun current(now: Long) = accuracy in 0f..18f && bearing in 0f..360f && now - measuredAt in 0L..4_000L
}

internal data class WorkingRoad(
    val points: List<WorkingRoadPoint>, val mph: Int?, val oneWay: Int = 0,
)

private data class RoadCandidate(val distance: Double, val mph: Int?)

/** Distance and heading rules are based on Speed Buddy's conservative road matching. */
internal fun matchWorkingRoadLimit(fix: WorkingRoadFix, roads: List<WorkingRoad>): Int? {
    val matches = roads.mapNotNull { road ->
        road.points.zipWithNext().mapNotNull segment@{ (first, last) ->
            val (x, y) = first.metresFrom(fix.point)
            val (x2, y2) = last.metresFrom(fix.point)
            val dx = x2 - x
            val dy = y2 - y
            val lengthSquared = dx * dx + dy * dy
            if (lengthSquared < 1.0) return@segment null
            val offset = (-(x * dx + y * dy) / lengthSquared).coerceIn(0.0, 1.0)
            val distance = hypot(x + offset * dx, y + offset * dy)
            if (distance > 30) return@segment null
            val heading = Math.toDegrees(atan2(dx, dy))
            val forward = abs((heading - fix.bearing + 540) % 360 - 180)
            val difference = when (road.oneWay) {
                1 -> forward
                -1 -> 180 - forward
                else -> minOf(forward, 180 - forward)
            }
            distance.takeIf { difference <= 50 }
        }.minOrNull()?.let { RoadCandidate(it, road.mph) }
    }.sortedBy { it.distance }
    val nearest = matches.firstOrNull() ?: return null
    if (nearest.distance > minOf(15.0, fix.accuracy + 4.0)) return null
    return nearest.mph?.takeIf { limit ->
        matches.drop(1).none { it.distance - nearest.distance <= fix.accuracy + 5 && it.mph != limit }
    }
}

internal fun decodeWorkingRoads(response: String, now: Instant): List<WorkingRoad> {
    val root = JSONObject(response)
    require(!root.has("remark"))
    val updated = Instant.parse(root.getJSONObject("osm3s").getString("timestamp_osm_base"))
    val age = Duration.between(updated, now)
    require(age >= Duration.ofMinutes(-5) && age <= Duration.ofHours(48))
    val elements = root.getJSONArray("elements")
    require(elements.length() in 1..501)
    val count = elements.getJSONObject(elements.length() - 1)
    require(count.getString("type") == "count" && count.getJSONObject("tags").getInt("ways") == elements.length() - 1)
    return List(elements.length() - 1) { index ->
        val way = elements.getJSONObject(index)
        require(way.getString("type") == "way")
        val tags = way.getJSONObject("tags")
        val geometry = way.getJSONArray("geometry")
        require(geometry.length() in 2..2_000)
        val points = List(geometry.length()) { pointIndex ->
            val point = geometry.getJSONObject(pointIndex)
            WorkingRoadPoint(point.getDouble("lat"), point.getDouble("lon"))
        }
        val restricted = tags.keys().asSequence().any { it.startsWith("maxspeed:") && it !in setOf("maxspeed:type", "maxspeed:source") }
        val mph = if (restricted) null else MPH.matchEntire(tags.optString("maxspeed"))?.groupValues?.get(1)
            ?.toInt()?.takeIf { it in 5..80 }
        val direction = when {
            tags.optString("oneway") == "-1" -> -1
            tags.optString("oneway") in setOf("yes", "1", "true") -> 1
            tags.optString("oneway") != "no" && tags.optString("junction") == "roundabout" -> 1
            else -> 0
        }
        WorkingRoad(points, mph, direction)
    }
}

private val MPH = Regex("(\\d{1,2}) mph", RegexOption.IGNORE_CASE)

internal fun fetchWorkingRoads(centre: WorkingRoadPoint): List<WorkingRoad> {
    val query = """[out:json][timeout:6][maxsize:4194304];
        way["highway"~"^(motorway|trunk|primary|secondary|tertiary|unclassified|residential|living_street|service|track|road|motorway_link|trunk_link|primary_link|secondary_link|tertiary_link)$"](around:400,${centre.latitude},${centre.longitude});
        out body geom;out count;""".trimIndent()
    val encoded = URLEncoder.encode(query, Charsets.UTF_8.name())
    val connection = URI("https://ovp.dresel.systems/api/interpreter?data=$encoded").toURL().openConnection() as HttpsURLConnection
    return try {
        connection.connectTimeout = 6_000
        connection.readTimeout = 8_000
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.setRequestProperty("User-Agent", "NovaOS owner road lookup")
        connection.setRequestProperty("Accept", "application/json")
        val deadline = System.nanoTime() + 14_000_000_000L
        require(connection.responseCode == 200 && connection.contentType?.startsWith("application/json") == true)
        connection.inputStream.bufferedReader(Charsets.UTF_8).use { source ->
            val buffer = CharArray(8_192)
            val body = StringBuilder()
            while (true) {
                require(System.nanoTime() < deadline)
                val length = source.read(buffer)
                if (length < 0) break
                require(body.length + length <= 512 * 1024)
                body.append(buffer, 0, length)
            }
            decodeWorkingRoads(body.toString(), Instant.now())
        }
    } finally {
        connection.disconnect()
    }
}

internal fun WorkingRoadPoint.lookupCentre() = WorkingRoadPoint(
    (latitude * 1000).roundToInt() / 1000.0, (longitude * 1000).roundToInt() / 1000.0,
)
