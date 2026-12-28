package com.example.runtracker.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapMathTest {

    @Test
    fun tileX_atZoomZero_isAlwaysZero() {
        assertEquals(0, tileX(-179.9, 0))
        assertEquals(0, tileX(179.9, 0))
    }

    @Test
    fun tileXY_londonAtZoomTen_matchesKnownTile() {
        // London (51.5074, -0.1278) sits in tile 511/340 at zoom 10 on the standard grid.
        assertEquals(511, tileX(-0.1278, 10))
        assertEquals(340, tileY(51.5074, 10))
    }

    @Test
    fun tileY_clampsBeyondMercatorLimit() {
        assertEquals(0, tileY(89.9, 4))
        assertEquals(15, tileY(-89.9, 4))
    }

    @Test
    fun tilesInBox_singlePoint_isOneTile() {
        assertEquals(1L, tilesInBox(51.5, 51.5, -0.12, -0.12, 12))
    }

    @Test
    fun tilesInBox_grows_withZoom() {
        val z10 = tilesInBox(51.6, 51.4, -0.2, -0.0, 10)
        val z12 = tilesInBox(51.6, 51.4, -0.2, -0.0, 12)
        assertTrue(z12 > z10)
        assertTrue(z10 >= 1L)
    }

    @Test
    fun tilesInBox_crossingAntimeridian_countsBothSides() {
        // Box from 179 degrees east, across the line, to 179 degrees west: 2 degrees wide.
        // At zoom 6 the 179 and -179 edges sit in the first and last columns, so two columns are covered.
        val crossing = tilesInBox(1.0, -1.0, 179.0, -179.0, 6)
        val oneColumn = tilesInBox(1.0, -1.0, 0.0, 0.0, 6)
        assertEquals(2 * oneColumn, crossing)
    }

    @Test
    fun tilesInRange_sumsEachZoom() {
        val sum = (3..5).sumOf { tilesInBox(51.6, 51.4, -0.2, 0.0, it) }
        assertEquals(sum, tilesInRange(51.6, 51.4, -0.2, 0.0, 3, 5))
    }

    @Test
    fun offlineZoomRange_capsAtMaxZoom() {
        assertEquals(10..15, offlineZoomRange(12.0))
        assertEquals(14..15, offlineZoomRange(16.0))
        assertEquals(12..15, offlineZoomRange(14.0))
        assertEquals(15..15, offlineZoomRange(19.7))
    }

    @Test
    fun offlineZoomRange_floorsAtZero() {
        assertEquals(0..15, offlineZoomRange(1.2))
        assertEquals(0..15, offlineZoomRange(0.0))
    }

    @Test
    fun offlineZoomRange_bigAreaStillBoundedByTileLimit() {
        // A large view at the lower zoom levels still gets a bounded tile count check in the UI.
        val tiles = tilesInRange(52.0, 51.0, -1.0, 0.5, 0, 15)
        assertTrue(tiles > MAX_OFFLINE_TILES)
    }

    @Test
    fun normaliseLon_wrapsIntoRange() {
        assertEquals(-170.0, normaliseLon(190.0), 1e-9)
        assertEquals(170.0, normaliseLon(-190.0), 1e-9)
        assertEquals(0.0, normaliseLon(0.0), 1e-9)
    }

    @Test
    fun clampLat_keepsMercatorRange() {
        assertEquals(MERCATOR_MAX_LAT, clampLat(89.0), 1e-9)
        assertEquals(-MERCATOR_MAX_LAT, clampLat(-89.0), 1e-9)
        assertEquals(12.0, clampLat(12.0), 1e-9)
    }

    @Test
    fun circlePolygon_hasRequestedRadius_andCloses() {
        val center = MapPoint(51.5, -0.12)
        val ring = circlePolygon(center, 100.0, 36)
        assertEquals(37, ring.size)
        assertEquals(ring.first().lat, ring.last().lat, 1e-9)
        assertEquals(ring.first().lon, ring.last().lon, 1e-9)
        ring.forEach { assertEquals(100.0, distanceM(center, it), 0.5) }
    }

    @Test
    fun circlePolygon_zeroRadius_collapsesToCenter() {
        val center = MapPoint(10.0, 20.0)
        circlePolygon(center, 0.0, 8).forEach {
            assertEquals(10.0, it.lat, 1e-9)
            assertEquals(20.0, it.lon, 1e-9)
        }
    }

    @Test
    fun distanceM_oneDegreeLatitude_isAbout111km() {
        assertEquals(111_195.0, distanceM(MapPoint(0.0, 0.0), MapPoint(1.0, 0.0)), 150.0)
    }

    @Test
    fun pointJson_emptyWhenMissingOrNotFinite() {
        assertEquals(EMPTY_FEATURES, pointJson(null))
        assertEquals(EMPTY_FEATURES, pointJson(MapPoint(Double.NaN, 1.0)))
    }

    @Test
    fun pointJson_writesLonLatOrder() {
        val json = pointJson(MapPoint(51.5, -0.12))
        assertTrue(json.contains("\"type\":\"Point\""))
        assertTrue(json.contains("[-0.1200000,51.5000000]"))
    }

    @Test
    fun lineJson_needsTwoPoints() {
        assertEquals(EMPTY_FEATURES, lineJson(listOf(MapPoint(1.0, 1.0))))
        val json = lineJson(listOf(MapPoint(1.0, 2.0), MapPoint(3.0, 4.0), MapPoint(Double.NaN, 0.0)))
        assertTrue(json.contains("\"LineString\""))
        assertTrue(json.contains("[[2.0000000,1.0000000],[4.0000000,3.0000000]]"))
        assertFalse(json.contains("NaN"))
    }

    @Test
    fun polygonJson_needsThreePointsAndCloses() {
        assertEquals(EMPTY_FEATURES, polygonJson(listOf(MapPoint(0.0, 0.0), MapPoint(1.0, 1.0))))
        val json = polygonJson(listOf(MapPoint(0.0, 0.0), MapPoint(0.0, 1.0), MapPoint(1.0, 1.0)))
        assertTrue(json.contains("\"Polygon\""))
        // The first point is repeated at the end so the ring closes.
        assertTrue(json.contains("[[0.0000000,0.0000000],[1.0000000,0.0000000],[1.0000000,1.0000000],[0.0000000,0.0000000]]"))
    }
}
