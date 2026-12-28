package com.example.runtracker.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutePlanTest {

    private val berlin = MapPoint(52.52, 13.40)
    private val nearby = MapPoint(52.53, 13.41)

    @Test
    fun footRouteUrl_twoPoints_usesLonLatPairsAndOptions() {
        val url = footRouteUrl(berlin, nearby)
        assertTrue(url.startsWith("https://routing.openstreetmap.de/routed-foot/route/v1/foot/"))
        assertTrue(url.contains("13.400000,52.520000;13.410000,52.530000"))
        assertTrue(url.endsWith("?overview=full&geometries=geojson&steps=true"))
    }

    @Test
    fun nominatimUrl_encodesQueryAndSetsLimit() {
        val url = nominatimUrl("  Hyde Park, London ")
        assertEquals(
            "https://nominatim.openstreetmap.org/search?format=jsonv2&q=Hyde+Park%2C+London&limit=5",
            url,
        )
    }

    @Test
    fun parseFootRoute_sampleReply_readsLineDistanceAndDuration() {
        val body = """
            {"code":"Ok","routes":[{"distance":1234.5,"duration":900.0,
             "geometry":{"type":"LineString","coordinates":[[13.4,52.52],[13.41,52.53],[13.42,52.53]]}}],
             "waypoints":[]}
        """.trimIndent()
        val line = parseFootRoute(body)!!
        assertEquals(3, line.points.size)
        assertEquals(MapPoint(52.52, 13.4), line.points[0])
        assertEquals(MapPoint(52.53, 13.42), line.points[2])
        assertEquals(1234.5, line.distanceM, 0.001)
        assertEquals(900.0, line.durationS, 0.001)
    }

    @Test
    fun parseFootRoute_badReplies_giveNull() {
        assertNull(parseFootRoute("""{"code":"NoRoute","routes":[]}"""))
        assertNull(parseFootRoute("not json at all"))
        assertNull(parseFootRoute("""{"code":"Ok","routes":[]}"""))
        assertNull(parseFootRoute(""))
    }

    @Test
    fun parseNominatim_sampleReply_readsPlaces() {
        val body = """[{"lat":"52.5162","lon":"13.3777","display_name":"Berlin, Germany"}]"""
        val places = parseNominatim(body)
        assertEquals(1, places.size)
        assertEquals("Berlin, Germany", places[0].name)
        assertEquals(MapPoint(52.5162, 13.3777), places[0].point)
    }

    @Test
    fun parseNominatim_badReply_givesEmptyList() {
        assertTrue(parseNominatim("<html>blocked</html>").isEmpty())
        assertTrue(parseNominatim("").isEmpty())
    }

    @Test
    fun loopWaypoints_threePoints_sitOnCircleThroughStart() {
        val target = 3000.0
        val r = target / (2 * Math.PI)
        val wps = loopWaypoints(berlin, target, count = 3)
        assertEquals(3, wps.size)
        val centre = MapPoint(berlin.lat + r / 111_320.0, berlin.lon)
        // The start sits on the edge of the circle.
        assertEquals(r, haversineM(centre.lat, centre.lon, berlin.lat, berlin.lon), r * 0.02)
        wps.forEach { p ->
            assertEquals(r, haversineM(centre.lat, centre.lon, p.lat, p.lon), r * 0.02)
        }
    }

    @Test
    fun loopWaypoints_twoPoints_andCountIsClamped() {
        assertEquals(2, loopWaypoints(berlin, 2000.0, count = 2).size)
        assertEquals(3, loopWaypoints(berlin, 2000.0, count = 9).size)
    }

    @Test
    fun loopAccepted_withinQuarterEitherWay() {
        assertTrue(loopAccepted(2900.0, 3000.0))
        assertTrue(loopAccepted(3700.0, 3000.0))
        assertFalse(loopAccepted(2000.0, 3000.0))
        assertFalse(loopAccepted(3800.0, 3000.0))
        assertFalse(loopAccepted(3000.0, 0.0))
    }

    @Test
    fun rescaleLoopTarget_scalesAskedDistance_andIsCapped() {
        assertEquals(4500.0, rescaleLoopTarget(3000.0, 3000.0, 2000.0), 0.001)
        assertEquals(15000.0, rescaleLoopTarget(3000.0, 3000.0, 100.0), 0.001)
        assertEquals(3000.0, rescaleLoopTarget(3000.0, 3000.0, 0.0), 0.001)
    }

    @Test
    fun remainingAlongRouteM_fromStart_isWholeLine() {
        val a = MapPoint(52.0, 13.0)
        val b = MapPoint(52.0, 13.01)
        val c = MapPoint(52.0, 13.02)
        val total = straightM(a, b) + straightM(b, c)
        assertEquals(total, remainingAlongRouteM(listOf(a, b, c), a), 0.01)
    }

    @Test
    fun remainingAlongRouteM_halfway_isRestOfLine() {
        val a = MapPoint(52.0, 13.0)
        val b = MapPoint(52.0, 13.01)
        val c = MapPoint(52.0, 13.02)
        assertEquals(straightM(b, c), remainingAlongRouteM(listOf(a, b, c), b), 0.01)
    }

    @Test
    fun remainingAlongRouteM_edgeCases() {
        assertEquals(0.0, remainingAlongRouteM(emptyList(), berlin), 0.0)
        val single = remainingAlongRouteM(listOf(nearby), berlin)
        assertEquals(straightM(berlin, nearby), single, 0.01)
    }

    @Test
    fun haversine_oneDegreeOfLongitudeOnEquator_isAbout111km() {
        assertEquals(111_195.0, haversineM(0.0, 0.0, 0.0, 1.0), 50.0)
    }

    @Test
    fun estimatedTime_usesDefaultPaceWithoutHistory() {
        assertEquals(1800.0, estimatedTimeSec(5000.0), 0.001)
        assertEquals(1500.0, estimatedTimeSec(5000.0, 300.0), 0.001)
    }

    @Test
    fun historyPace_averagesRecentDistanceAndTime() {
        val pace = historyPaceSecPerKm(listOf(1000.0, 1000.0), listOf(300_000L, 300_000L))
        assertEquals(300.0, pace!!, 0.01)
    }

    @Test
    fun historyPace_tooLittleOrUnbelievable_isNull() {
        assertNull(historyPaceSecPerKm(listOf(100.0), listOf(60_000L)))
        assertNull(historyPaceSecPerKm(listOf(1000.0), listOf(60_000L)))
        assertNull(historyPaceSecPerKm(emptyList(), emptyList()))
    }
}
