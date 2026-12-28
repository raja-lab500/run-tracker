package com.example.runtracker.core

import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Label used for the start when it is the current GPS fix, and for a swapped end. */
const val YOUR_LOCATION = "Your location"

/** A point on screen, in pixels. Plain numbers so the hit test can be unit tested. */
data class Pt2(val x: Double, val y: Double)

/**
 * The point halfway along a route, measured by length along the line. The time bubble sits here.
 * Null for an empty route. A single point is its own midpoint.
 */
fun routeMidpoint(points: List<MapPoint>): MapPoint? {
    if (points.isEmpty()) return null
    if (points.size == 1) return points[0]
    val segs = (0 until points.size - 1).map { straightM(points[it], points[it + 1]) }
    val total = segs.sum()
    if (total <= 0.0) return points[0]
    var half = total / 2.0
    for (i in segs.indices) {
        val len = segs[i]
        if (half <= len) {
            val t = if (len <= 0.0) 0.0 else half / len
            val a = points[i]
            val b = points[i + 1]
            return MapPoint(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
        }
        half -= len
    }
    return points.last()
}

/** Distance from a point to a line segment, in the same units as the inputs. */
fun distToSegment(p: Pt2, a: Pt2, b: Pt2): Double {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val lenSq = dx * dx + dy * dy
    if (lenSq <= 0.0) return hypot(p.x - a.x, p.y - a.y)
    val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0.0, 1.0)
    return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
}

/**
 * Which route a tap picked, as an index into [lines], or null. A tap inside a bubble picks that
 * route first (bubbles are listed in the same order as the routes; null means no bubble). Otherwise
 * the nearest line within [lineSlop] pixels wins.
 */
fun pickRouteIndex(
    tap: Pt2,
    lines: List<List<Pt2>>,
    bubbles: List<Pt2?>,
    bubbleHalfW: Double,
    bubbleHalfH: Double,
    lineSlop: Double,
): Int? {
    bubbles.forEachIndexed { i, b ->
        if (b != null && abs(tap.x - b.x) <= bubbleHalfW && abs(tap.y - b.y) <= bubbleHalfH) return i
    }
    var best: Int? = null
    var bestD = lineSlop
    lines.forEachIndexed { i, pts ->
        for (k in 0 until pts.size - 1) {
            val d = distToSegment(tap, pts[k], pts[k + 1])
            if (d <= bestD) {
                bestD = d
                best = i
            }
        }
    }
    return best
}

/**
 * Start and end after a swap. The old end becomes the new start. The old start becomes the new
 * end; when the old start was the current fix (null), the new end is "Your location" at [fix].
 * Null when there is no end to swap, or no start and no fix to fall back on.
 */
fun swapEndpoints(start: Place?, end: Place?, fix: MapPoint?): Pair<Place, Place>? {
    if (end == null) return null
    val newEnd = start ?: fix?.let { Place(YOUR_LOCATION, it) } ?: return null
    return end to newEnd
}

/** Time label for a bubble, for example "20 min". At least one minute. */
fun bubbleMinutes(sec: Double): String {
    val m = maxOf(1, (sec / 60.0).roundToInt())
    return "$m min"
}

/** Pace in seconds per km for the time estimate. Walk always uses the walking pace. */
fun planPaceSec(walk: Boolean, override: Double?, history: Double?): Double =
    if (walk) WALK_PACE_SEC_PER_KM else override ?: history ?: DEFAULT_PACE_SEC_PER_KM

/** Public directions link on openstreetmap.org, with start and end coordinates. */
fun directionsShareUrl(from: MapPoint, to: MapPoint): String {
    fun c(v: Double) = String.format(Locale.US, "%.5f", v)
    return "https://www.openstreetmap.org/directions?engine=fossgis_osrm_foot" +
        "&route=${c(from.lat)},${c(from.lon)};${c(to.lat)},${c(to.lon)}"
}

/** Share text: destination name, distance, time and the directions link. */
fun routeShareText(
    destName: String,
    distanceLabel: String,
    timeLabel: String,
    from: MapPoint,
    to: MapPoint,
): String = "Run to $destName: $distanceLabel, about $timeLabel.\n${directionsShareUrl(from, to)}"
