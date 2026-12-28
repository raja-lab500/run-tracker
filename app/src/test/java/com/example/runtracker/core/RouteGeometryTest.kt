package com.example.runtracker.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteGeometryTest {

    @Test
    fun routeMidpoint_straightSegment_isHalfWayAlongLength() {
        val mid = routeMidpoint(listOf(MapPoint(0.0, 0.0), MapPoint(0.0, 0.02)))!!
        assertEquals(0.0, mid.lat, 1e-9)
        assertEquals(0.01, mid.lon, 1e-6)
    }

    @Test
    fun routeMidpoint_multiSegment_landsOnHalfTotalLength() {
        // Lengths along lon at the equator are linear, so the midpoint of 0 to 0.03 is 0.015.
        val mid = routeMidpoint(listOf(MapPoint(0.0, 0.0), MapPoint(0.0, 0.01), MapPoint(0.0, 0.03)))!!
        assertEquals(0.015, mid.lon, 1e-6)
    }

    @Test
    fun routeMidpoint_emptyIsNull_singlePointIsItself() {
        assertNull(routeMidpoint(emptyList()))
        val only = routeMidpoint(listOf(MapPoint(52.5, 13.4)))!!
        assertEquals(52.5, only.lat, 1e-9)
        assertEquals(13.4, only.lon, 1e-9)
    }

    @Test
    fun pickRouteIndex_bubbleWinsOverLine() {
        val lines = listOf(
            listOf(Pt2(0.0, 0.0), Pt2(100.0, 0.0)),
            listOf(Pt2(0.0, 50.0), Pt2(100.0, 50.0)),
        )
        val bubbles = listOf<Pt2?>(Pt2(50.0, 0.0), Pt2(50.0, 50.0))
        // Near the second bubble and on the second line: the bubble picks route 1.
        assertEquals(1, pickRouteIndex(Pt2(50.0, 49.0), lines, bubbles, 10.0, 5.0, 5.0))
    }

    @Test
    fun pickRouteIndex_nearLine_picksThatRoute() {
        val lines = listOf(
            listOf(Pt2(0.0, 0.0), Pt2(100.0, 0.0)),
            listOf(Pt2(0.0, 50.0), Pt2(100.0, 50.0)),
        )
        val bubbles = listOf<Pt2?>(Pt2(50.0, 0.0), Pt2(50.0, 50.0))
        assertEquals(0, pickRouteIndex(Pt2(20.0, 2.0), lines, bubbles, 10.0, 5.0, 5.0))
    }

    @Test
    fun pickRouteIndex_farAway_isNull() {
        val lines = listOf(listOf(Pt2(0.0, 0.0), Pt2(100.0, 0.0)))
        val bubbles = listOf<Pt2?>(Pt2(50.0, 0.0))
        assertNull(pickRouteIndex(Pt2(20.0, 200.0), lines, bubbles, 10.0, 5.0, 5.0))
    }

    @Test
    fun swapEndpoints_bothPlaces_reversesThem() {
        val a = Place("Home", MapPoint(52.5, 13.4))
        val b = Place("Park", MapPoint(52.53, 13.41))
        val (newStart, newEnd) = swapEndpoints(a, b, null)!!
        assertEquals(b, newStart)
        assertEquals(a, newEnd)
    }

    @Test
    fun swapEndpoints_noStart_usesCurrentLocationAsEnd() {
        val b = Place("Park", MapPoint(52.53, 13.41))
        val fix = MapPoint(52.5, 13.4)
        val (newStart, newEnd) = swapEndpoints(null, b, fix)!!
        assertEquals(b, newStart)
        assertEquals(YOUR_LOCATION, newEnd.name)
        assertEquals(fix, newEnd.point)
    }

    @Test
    fun swapEndpoints_missingPieces_giveNull() {
        assertNull(swapEndpoints(null, null, MapPoint(52.5, 13.4)))
        assertNull(swapEndpoints(null, Place("Park", MapPoint(52.53, 13.41)), null))
    }

    @Test
    fun bubbleMinutes_roundsAndKeepsAtLeastOne() {
        assertEquals("20 min", bubbleMinutes(1200.0))
        assertEquals("1 min", bubbleMinutes(10.0))
    }

    @Test
    fun planPaceSec_walkIsTwelveMinutesPerKm_runUsesOverrideThenHistoryThenDefault() {
        assertEquals(720.0, planPaceSec(true, 300.0, 400.0), 1e-9)
        assertEquals(300.0, planPaceSec(false, 300.0, 400.0), 1e-9)
        assertEquals(400.0, planPaceSec(false, null, 400.0), 1e-9)
        assertEquals(360.0, planPaceSec(false, null, null), 1e-9)
    }

    @Test
    fun directionsShareUrl_carriesBothEndsAsLatLon() {
        val url = directionsShareUrl(MapPoint(52.5, 13.4), MapPoint(52.53, 13.41))
        assertTrue(url.startsWith("https://www.openstreetmap.org/directions"))
        assertTrue(url.contains("52.50000,13.40000;52.53000,13.41000"))
    }
}
