package com.example.runtracker.core

/**
 * Fastest contiguous time to cover [targetM] inside a route, or null if the route is too short.
 * Two-pointer scan over cumulative distance.
 */
fun bestEffortMs(points: List<RoutePoint>, targetM: Double): Long? {
    if (points.size < 2 || targetM <= 0.0) return null
    val cum = DoubleArray(points.size)
    for (i in 1 until points.size) {
        val a = points[i - 1]
        val b = points[i]
        cum[i] = cum[i - 1] + haversineM(a.lat, a.lon, b.lat, b.lon)
    }
    var best: Long? = null
    var j = 0
    for (i in points.indices) {
        while (j < i && cum[i] - cum[j + 1] >= targetM) j++
        if (cum[i] - cum[j] >= targetM) {
            val t = points[i].durationMs - points[j].durationMs
            if (best == null || t < best) best = t
        }
    }
    return best
}
