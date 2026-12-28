package com.example.runtracker.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutePlanAlternativesTest {

    private val a = MapPoint(52.52, 13.40)
    private val b = MapPoint(52.53, 13.41)

    @Test
    fun footRouteUrl_alternatives_addsFlag() {
        val url = footRouteUrl(listOf(a, b), alternatives = true)
        assertTrue(url.endsWith("&steps=true&alternatives=true"))
    }

    @Test
    fun footRouteUrl_waypoints_buildsOnePairPerStop() {
        val c = MapPoint(52.54, 13.42)
        val d = MapPoint(52.55, 13.43)
        val url = footRouteUrl(listOf(a, b, c, d))
        assertTrue(url.contains("13.400000,52.520000;13.410000,52.530000;13.420000,52.540000;13.430000,52.550000"))
    }

    @Test
    fun parseFootRoutes_multipleAlternatives_readsUpToThree() {
        val body = """
            {"code":"Ok","routes":[
              {"distance":1000.0,"duration":600.0,"geometry":{"coordinates":[[13.4,52.52],[13.41,52.53]]}},
              {"distance":1200.5,"duration":720.0,"geometry":{"coordinates":[[13.4,52.52],[13.42,52.53]]}},
              {"distance":1500,"duration":900,"geometry":{"coordinates":[[13.4,52.52],[13.43,52.53]]}},
              {"distance":1800,"duration":1080,"geometry":{"coordinates":[[13.4,52.52],[13.44,52.53]]}}
            ]}
        """.trimIndent()
        val routes = parseFootRoutes(body)
        assertEquals(3, routes.size)
        assertEquals(1000.0, routes[0].distanceM, 1e-9)
        assertEquals(1200.5, routes[1].distanceM, 1e-9)
        assertEquals(13.42, routes[1].points[1].lon, 1e-9)
    }

    @Test
    fun parseFootRoutes_skipsBrokenRoutes() {
        val body = """
            {"code":"Ok","routes":[
              {"distance":5,"geometry":{"coordinates":[[13.4,52.52]]}},
              {"distance":1000.0,"duration":600.0,"geometry":{"coordinates":[[13.4,52.52],[13.41,52.53]]}}
            ]}
        """.trimIndent()
        val routes = parseFootRoutes(body)
        assertEquals(1, routes.size)
        assertEquals(1000.0, routes[0].distanceM, 1e-9)
    }

    @Test
    fun parseFootRoutes_notOk_isEmpty() {
        assertTrue(parseFootRoutes("""{"code":"NoRoute","routes":[]}""").isEmpty())
        assertTrue(parseFootRoutes("garbage").isEmpty())
    }

    @Test
    fun parsePhoton_sampleReply_buildsLabelsAndSwapsToLatLon() {
        val body = """
            {"type":"FeatureCollection","features":[
              {"type":"Feature","geometry":{"type":"Point","coordinates":[13.3777,52.5163]},
               "properties":{"name":"Brandenburg Gate","district":"Mitte","city":"Berlin","state":"Berlin","country":"Germany"}},
              {"type":"Feature","geometry":{"type":"Point","coordinates":[-0.18,51.5]},
               "properties":{"name":"Hyde Park","city":"London","country":"United Kingdom"}}
            ]}
        """.trimIndent()
        val places = parsePhoton(body)
        assertEquals(2, places.size)
        assertEquals("Brandenburg Gate, Mitte, Berlin, Germany", places[0].name)
        assertEquals(52.5163, places[0].point.lat, 1e-9)
        assertEquals(13.3777, places[0].point.lon, 1e-9)
        assertEquals("Hyde Park, London, United Kingdom", places[1].name)
        assertEquals(51.5, places[1].point.lat, 1e-9)
    }

    @Test
    fun parseNominatim_sampleReply_readsDisplayName() {
        val body = """[{"lat":"52.5","lon":"13.4","display_name":"Berlin, Germany"}]"""
        val places = parseNominatim(body)
        assertEquals(1, places.size)
        assertEquals("Berlin, Germany", places[0].name)
        assertEquals(52.5, places[0].point.lat, 1e-9)
    }

    @Test
    fun parsePhoton_andNominatim_badReplies_areEmpty() {
        assertTrue(parsePhoton("not json").isEmpty())
        assertTrue(parseNominatim("not json").isEmpty())
    }

    @Test
    fun encodeDecodePlaces_roundTrips_andKeepsCommasInNames() {
        val places = listOf(
            Place("Hyde Park, London", MapPoint(51.508, -0.1657)),
            Place("Dropped pin", MapPoint(52.52, 13.4)),
        )
        val back = decodePlaces(encodePlaces(places))
        assertEquals(places, back)
    }
}
