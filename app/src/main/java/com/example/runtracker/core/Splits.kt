package com.example.runtracker.core

/**
 * Per-kilometre splits rebuilt from a stored route.
 * Same rule as the live engine: the split time is interpolated inside the segment that crosses the kilometre mark.
 * Only whole kilometres are reported; the partial last kilometre is not a split.
 */
fun splitsFromRoute(points: List<RoutePoint>): List<SplitInfo> {
    if (points.size < 2) return emptyList()
    val out = ArrayList<SplitInfo>()
    var cum = 0.0
    var nextKm = 1
    var lastSplitT = points[0].durationMs
    for (i in 1 until points.size) {
        val a = points[i - 1]
        val b = points[i]
        val seg = haversineM(a.lat, a.lon, b.lat, b.lon)
        val before = cum
        cum += seg
        while (cum >= nextKm * 1000.0) {
            val target = nextKm * 1000.0
            val frac = if (seg > 0.0) ((target - before) / seg).coerceIn(0.0, 1.0) else 1.0
            val tAt = a.durationMs + (frac * (b.durationMs - a.durationMs)).toLong()
            val dur = (tAt - lastSplitT).coerceAtLeast(0L)
            out.add(SplitInfo(nextKm, dur, dur / 1000.0))
            lastSplitT = tAt
            nextKm++
        }
    }
    return out
}
