package com.example.runtracker.core

import java.net.URLEncoder
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Foot router (OpenStreetMap based). Takes "lon,lat" pairs separated by semicolons. */
const val FOOT_ROUTER_BASE = "https://routing.openstreetmap.de/routed-foot/route/v1/foot/"

/** Place search, first choice (OpenStreetMap Nominatim). Use at most one request per second. */
const val NOMINATIM_BASE = "https://nominatim.openstreetmap.org/search"

/** Place search fallback, used when Nominatim does not answer with a success code. */
const val PHOTON_BASE = "https://photon.komoot.io/api/"

/** Pace used for the time estimate when there is no run history. Six minutes per km. */
const val DEFAULT_PACE_SEC_PER_KM = 360.0

/** Walking pace for the Walk mode. Twelve minutes per km. */
const val WALK_PACE_SEC_PER_KM = 720.0

/** The router can return up to this many routes to choose from. */
const val MAX_ALTERNATIVES = 3

/** Intermediate stops allowed on one planned route. */
const val MAX_STOPS = 3

/** A loop may come out this far above or below the asked distance before it is rescaled. */
const val LOOP_TOLERANCE = 0.25

/** Metres per degree of latitude (close enough for a few-km planning circle). */
private const val M_PER_DEG_LAT = 111_320.0

/** A walking route from the router: the line to draw, its length and the router's time guess. */
data class RoutedLine(val points: List<MapPoint>, val distanceM: Double, val durationS: Double)

/** One search result or a saved stop. */
data class Place(val name: String, val point: MapPoint)

private fun coord(v: Double): String = String.format(Locale.US, "%.6f", v)

/** Foot route from one point to another. */
fun footRouteUrl(from: MapPoint, to: MapPoint): String = footRouteUrl(listOf(from, to))

/**
 * Foot route through several points, in order. With [alternatives] the router may return up to
 * [MAX_ALTERNATIVES] routes; without it only one.
 */
fun footRouteUrl(points: List<MapPoint>, alternatives: Boolean = false): String {
    val coords = points.joinToString(";") { "${coord(it.lon)},${coord(it.lat)}" }
    val alt = if (alternatives) "&alternatives=true" else ""
    return "$FOOT_ROUTER_BASE$coords?overview=full&geometries=geojson&steps=true$alt"
}

/** Search URL for a place name. The query is URL encoded. */
fun nominatimUrl(query: String, limit: Int = 5): String {
    val q = URLEncoder.encode(query.trim(), "UTF-8")
    return "$NOMINATIM_BASE?format=jsonv2&q=$q&limit=$limit"
}

/** Fallback search URL for a place name. The query is URL encoded. */
fun photonUrl(query: String, limit: Int = 5): String {
    val q = URLEncoder.encode(query.trim(), "UTF-8")
    return "$PHOTON_BASE?q=$q&limit=$limit"
}

/**
 * Reads every route in a foot router reply, up to [MAX_ALTERNATIVES]. Bad, empty or not-OK
 * replies give an empty list. Coordinates arrive as [lon, lat] pairs.
 */
fun parseFootRoutes(body: String): List<RoutedLine> {
    return try {
        val root = Json.parseToJsonElement(body).jsonObject
        val code = root["code"]?.jsonPrimitive?.content
        if (code != null && code != "Ok") return emptyList()
        val routes = root["routes"]?.jsonArray ?: return emptyList()
        routes.mapNotNull { el -> parseOneRoute(el.jsonObject) }.take(MAX_ALTERNATIVES)
    } catch (e: Exception) {
        emptyList()
    }
}

/** The first route in a foot router reply, or null when there is none. */
fun parseFootRoute(body: String): RoutedLine? = parseFootRoutes(body).firstOrNull()

private fun parseOneRoute(route: JsonObject): RoutedLine? {
    val coords = route["geometry"]?.jsonObject?.get("coordinates")?.jsonArray ?: return null
    val points = coords.mapNotNull { pair ->
        val a = pair.jsonArray
        if (a.size < 2) null
        else MapPoint(a[1].jsonPrimitive.content.toDouble(), a[0].jsonPrimitive.content.toDouble())
    }
    if (points.size < 2) return null
    val distance = route["distance"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: return null
    val duration = route["duration"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: 0.0
    return RoutedLine(points, distance, duration)
}

/** Reads a Nominatim reply. Bad or empty replies give an empty list, never an error. */
fun parseNominatim(body: String): List<Place> {
    return try {
        Json.parseToJsonElement(body).jsonArray.mapNotNull { el ->
            val o = el.jsonObject
            val lat = o["lat"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: return@mapNotNull null
            val lon = o["lon"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: return@mapNotNull null
            val name = o["display_name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            Place(name, MapPoint(lat, lon))
        }
    } catch (e: Exception) {
        emptyList()
    }
}

/**
 * Reads a Photon (GeoJSON) reply. Photon has no display name, so one is built from the name,
 * district, city, state and country. Coordinates arrive as [lon, lat].
 */
fun parsePhoton(body: String): List<Place> {
    return try {
        val features = Json.parseToJsonElement(body).jsonObject["features"]?.jsonArray ?: return emptyList()
        features.mapNotNull { el ->
            val f = el.jsonObject
            val coords = f["geometry"]?.jsonObject?.get("coordinates")?.jsonArray ?: return@mapNotNull null
            if (coords.size < 2) return@mapNotNull null
            val lon = coords[0].jsonPrimitive.content.toDoubleOrNull() ?: return@mapNotNull null
            val lat = coords[1].jsonPrimitive.content.toDoubleOrNull() ?: return@mapNotNull null
            val props = f["properties"]?.jsonObject ?: JsonObject(emptyMap())
            val parts = listOf("name", "district", "city", "state", "country").map {
                (props[it] as? JsonPrimitive)?.contentOrNull
            }
            val name = placeLabel(parts)
            if (name.isBlank()) null else Place(name, MapPoint(lat, lon))
        }
    } catch (e: Exception) {
        emptyList()
    }
}

/** Joins the non-empty, distinct parts with commas, for example "Hyde Park, London, England". */
fun placeLabel(parts: List<String?>): String =
    parts.mapNotNull { it?.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", ")

/**
 * Waypoints for a rough loop back to [start]. The circle has radius targetM / (2 pi), so its
 * circumference is about the asked distance. The circle's centre is one radius north of the start,
 * so the start sits on the edge. Points are spread around it, skipping the start's own angle.
 */
fun loopWaypoints(start: MapPoint, targetM: Double, count: Int = 3): List<MapPoint> {
    val n = count.coerceIn(2, 3)
    val r = targetM / (2 * PI)
    val centreLat = start.lat + r / M_PER_DEG_LAT
    val lonScale = M_PER_DEG_LAT * maxOf(cos(Math.toRadians(centreLat)), 1e-6)
    return (1..n).map { k ->
        val a = Math.toRadians(180.0 + k * 360.0 / (n + 1))
        val north = r * cos(a)
        val east = r * sin(a)
        MapPoint(centreLat + north / M_PER_DEG_LAT, start.lon + east / lonScale)
    }
}

/** True when the routed loop is within the tolerance of the asked distance. */
fun loopAccepted(routedM: Double, targetM: Double): Boolean =
    targetM > 0 && routedM >= targetM * (1 - LOOP_TOLERANCE) && routedM <= targetM * (1 + LOOP_TOLERANCE)

/**
 * The distance to ask for on the next try. [askedM] was the circle size that gave [routedM]; the
 * new size scales it so the routed loop lands on [targetM], the distance the member chose.
 */
fun rescaleLoopTarget(askedM: Double, targetM: Double, routedM: Double): Double {
    if (routedM <= 0.0) return askedM
    return (askedM * targetM / routedM).coerceIn(askedM * 0.2, askedM * 5.0)
}

/** Straight-line distance between two points, in metres. */
fun straightM(a: MapPoint, b: MapPoint): Double = haversineM(a.lat, a.lon, b.lat, b.lon)

/**
 * Metres still to go on a planned route from [current]: the gap to the nearest point on the line,
 * plus the length of the line from there to its end. Empty route gives 0.
 */
fun remainingAlongRouteM(route: List<MapPoint>, current: MapPoint): Double {
    if (route.isEmpty()) return 0.0
    if (route.size == 1) return straightM(current, route[0])
    var best = 0
    var bestGap = Double.MAX_VALUE
    route.forEachIndexed { i, p ->
        val gap = straightM(current, p)
        if (gap < bestGap) {
            bestGap = gap
            best = i
        }
    }
    var rest = 0.0
    for (i in best until route.lastIndex) rest += straightM(route[i], route[i + 1])
    return bestGap + rest
}

/** Length of a line through the points, in metres. */
fun polylineM(points: List<MapPoint>): Double {
    var total = 0.0
    for (i in 0 until points.size - 1) total += straightM(points[i], points[i + 1])
    return total
}

/** Estimated time in seconds for a distance at a pace in seconds per km. */
fun estimatedTimeSec(distanceM: Double, paceSecPerKm: Double? = null): Double =
    (distanceM / 1000.0) * (paceSecPerKm ?: DEFAULT_PACE_SEC_PER_KM)

/**
 * Average pace from past runs in seconds per km, or null when there is too little history
 * (under 500 m in total) or the pace is not believable (outside 2 to 15 minutes per km).
 */
fun historyPaceSecPerKm(distancesM: List<Double>, durationsMs: List<Long>): Double? {
    val totalM = distancesM.sum()
    val totalS = durationsMs.sum() / 1000.0
    if (totalM < 500.0 || totalS <= 0.0) return null
    val pace = totalS / (totalM / 1000.0)
    return if (pace in 120.0..900.0) pace else null
}

/** Saved places, one per line as "lat,lon,name". The name is last, so it may contain commas. */
fun encodePlaces(places: List<Place>): String = places.joinToString("\n") { p ->
    "${coord(p.point.lat)},${coord(p.point.lon)},${p.name.replace('\n', ' ').replace('\r', ' ')}"
}

/** Reads the text written by [encodePlaces]. Lines that do not parse are skipped. */
fun decodePlaces(text: String): List<Place> = text.lines().mapNotNull { line ->
    val parts = line.split(",", limit = 3)
    if (parts.size < 3) return@mapNotNull null
    val lat = parts[0].toDoubleOrNull() ?: return@mapNotNull null
    val lon = parts[1].toDoubleOrNull() ?: return@mapNotNull null
    Place(parts[2], MapPoint(lat, lon))
}
