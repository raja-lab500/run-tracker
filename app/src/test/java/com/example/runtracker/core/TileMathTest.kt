package com.example.runtracker.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TileMathTest {
    @Test
    fun tileToLon_westEdgeOfTile511AtZoomTen() {
        assertEquals(-0.3515625, tileToLon(511, 10), 1e-9)
    }

    @Test
    fun tileToLon_eastEdgeOfTile511IsWestEdgeOfTile512() {
        assertEquals(0.0, tileToLon(512, 10), 1e-9)
    }

    @Test
    fun londonFallsInsideItsTileColumn() {
        val x = tileX(-0.1278, 10)
        assertTrue(-0.1278 >= tileToLon(x, 10))
        assertTrue(-0.1278 <= tileToLon(x + 1, 10))
    }

    @Test
    fun tileToLat_northEdgeOfTile340() {
        val north = tileToLat(340, 10)
        assertEquals(340, tileY(north - 1e-6, 10))
        assertEquals(339, tileY(north + 1e-6, 10))
    }

    @Test
    fun tileToLat_londonRowIsBetweenEdges() {
        assertTrue(tileToLat(340, 10) > 51.5074)
        assertTrue(tileToLat(341, 10) < 51.5074)
    }

    @Test
    fun worldFraction_roundTripsLonAndLat() {
        assertEquals(-0.1278, worldXToLon(lonToWorldX(-0.1278)), 1e-9)
        assertEquals(51.5074, worldYToLat(latToWorldY(51.5074)), 1e-9)
    }

    @Test
    fun latToWorldY_equatorIsHalfway() {
        assertEquals(0.5, latToWorldY(0.0), 1e-12)
    }

    @Test
    fun tileRange_smallBoxInsideOneTile_isOneTile() {
        val r = tileRange(51.51, 51.50, -0.12, -0.11, 10)
        assertEquals(340, r.yMin)
        assertEquals(340, r.yMax)
        assertEquals(511, r.xStart)
        assertEquals(1, r.columns)
        assertEquals(1L, r.count)
    }

    @Test
    fun tileRange_countMatchesTilesInBox() {
        val r = tileRange(52.0, 51.0, -1.0, 0.5, 12)
        assertEquals(tilesInBox(52.0, 51.0, -1.0, 0.5, 12), r.count)
    }

    @Test
    fun tileRange_crossingAntimeridian_wrapsColumns() {
        val r = tileRange(10.0, -10.0, 170.0, -170.0, 3)
        assertEquals(2, r.columns)
        assertEquals(7, r.tileColumn(0))
        assertEquals(0, r.tileColumn(1))
        assertEquals((r.yMax - r.yMin + 1).toLong() * 2, r.count)
    }

    @Test
    fun metersPerPixel_atEquatorZoomZero_isWorldWidthOverTile() {
        assertEquals(156543.03392, metersPerPixel(0.0, 0.0), 0.01)
    }

    @Test
    fun metersPerPixel_halvesEachZoomLevel() {
        val z10 = metersPerPixel(51.5, 10.0)
        val z11 = metersPerPixel(51.5, 11.0)
        assertEquals(z10 / 2, z11, 1e-9)
    }
}
