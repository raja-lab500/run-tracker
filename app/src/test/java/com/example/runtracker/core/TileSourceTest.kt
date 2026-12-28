package com.example.runtracker.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TileSourceTest {

    @Test
    fun esri_buildsZoomYThenXWithoutExtension() {
        // London tile at zoom 10 is x=511, y=340. Esri orders the path as z/y/x.
        assertEquals(
            "https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/10/340/511",
            TileSources.ESRI_DARK.url(10, 511, 340),
        )
    }

    @Test
    fun esri_orderIsNotSwappedForOtherZooms() {
        assertEquals(
            "https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/3/1/2",
            TileSources.ESRI_DARK.url(3, 2, 1),
        )
    }

    @Test
    fun osm_buildsZoomXThenYWithPng() {
        assertEquals("https://tile.openstreetmap.org/10/511/340.png", TileSources.OSM_STANDARD.url(10, 511, 340))
        assertEquals("https://tile.openstreetmap.org/10/511/340.png", TileSources.OSM_DARK.url(10, 511, 340))
    }

    @Test
    fun zxy_and_zyx_builders_differ_only_in_order() {
        val zxy = TileSourceSpec("t", "t", "https://example.test/", TileOrder.ZXY, "", 10, false)
        val zyx = zxy.copy(order = TileOrder.ZYX)
        assertEquals("https://example.test/4/7/9", zxy.url(4, 7, 9))
        assertEquals("https://example.test/4/9/7", zyx.url(4, 7, 9))
    }

    @Test
    fun maxZoom_values_match_the_servers() {
        assertEquals(16, TileSources.ESRI_DARK.maxZoom)
        assertEquals(19, TileSources.OSM_DARK.maxZoom)
        assertEquals(19, TileSources.OSM_STANDARD.maxZoom)
    }

    @Test
    fun chain_darkMapTriesEsriFirstThenOsmDark() {
        val chain = TileSources.chain(true)
        assertEquals(listOf(TileSources.ESRI_DARK, TileSources.OSM_DARK), chain)
        assertTrue(chain[1].darkFilter)
        assertFalse(chain[0].darkFilter)
    }

    @Test
    fun chain_lightMapTriesOsmStandardThenEsri() {
        assertEquals(listOf(TileSources.OSM_STANDARD, TileSources.ESRI_DARK), TileSources.chain(false))
    }

    @Test
    fun noSource_mentionsCarto() {
        val all = listOf(TileSources.ESRI_DARK, TileSources.OSM_DARK, TileSources.OSM_STANDARD)
        all.forEach { s ->
            assertFalse(s.url(5, 3, 4).contains("carto", ignoreCase = true))
            assertFalse(s.id.contains("carto", ignoreCase = true))
        }
        assertFalse(TILE_ATTRIBUTION.contains("CARTO", ignoreCase = true))
    }

    @Test
    fun sourceIds_areUnique() {
        val ids = listOf(TileSources.ESRI_DARK, TileSources.OSM_DARK, TileSources.OSM_STANDARD).map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun coordFor_belowOrAtMaxZoom_isUnchanged() {
        assertEquals(Triple(12, 2000, 1300), coordFor(TileSources.ESRI_DARK, 12, 2000, 1300))
        assertEquals(Triple(16, 40000, 20000), coordFor(TileSources.ESRI_DARK, 16, 40000, 20000))
    }

    @Test
    fun coordFor_aboveMaxZoom_usesParentTileAtTopLevel() {
        // Zoom 18 over an Esri source that stops at 16: two levels up, so x and y shift right by 2.
        assertEquals(Triple(16, 40001 shr 2, 20003 shr 2), coordFor(TileSources.ESRI_DARK, 18, 40001, 20003))
        assertEquals(Triple(16, 10, 5), coordFor(TileSources.ESRI_DARK, 17, 21, 11))
    }

    @Test
    fun coordFor_osmAtZoom19_isUnchanged() {
        assertEquals(Triple(19, 300000, 200000), coordFor(TileSources.OSM_STANDARD, 19, 300000, 200000))
    }

    @Test
    fun darkTileMatrix_hasTwentyValues_andKeepsAlphaRow() {
        val m = darkTileMatrix()
        assertEquals(20, m.size)
        assertEquals(0f, m[15], 0f)
        assertEquals(0f, m[16], 0f)
        assertEquals(0f, m[17], 0f)
        assertEquals(1f, m[18], 0f)
        assertEquals(0f, m[19], 0f)
    }

    @Test
    fun darkTileMatrix_whiteBecomesDarkGreyAndBlackStaysNearBackground() {
        val m = darkTileMatrix()
        // Each colour row sums to 1 (luminance weights), so white maps to offset minus 0.9 * 255.
        val white = m[0] * 255f + m[1] * 255f + m[2] * 255f + m[4]
        val black = m[4]
        assertEquals(18f, white, 0.5f)
        assertEquals(247.5f, black, 0.5f)
    }

    @Test
    fun offlineConstants_matchBrief() {
        assertEquals(1200L, MAX_OFFLINE_TILES)
        assertEquals(15, OFFLINE_MAX_ZOOM)
        assertTrue(OFFLINE_PARALLEL_DOWNLOADS in 2..3)
        assertTrue(OFFLINE_DELAY_MS > 0L)
    }
}
