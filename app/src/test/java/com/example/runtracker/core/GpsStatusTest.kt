package com.example.runtracker.core

import org.junit.Assert.assertEquals
import org.junit.Test

class GpsStatusTest {
    @Test
    fun noFix_isSearching() {
        assertEquals(GpsLevel.SEARCHING, gpsLevel(null, null))
    }

    @Test
    fun staleFix_isSearching() {
        assertEquals(GpsLevel.SEARCHING, gpsLevel(5f, GPS_STALE_MS + 1))
    }

    @Test
    fun freshGoodFix_isReady_atTheLimit() {
        assertEquals(GpsLevel.READY, gpsLevel(8f, 500L))
        assertEquals(GpsLevel.READY, gpsLevel(25f, 500L))
    }

    @Test
    fun poorFix_isWeak() {
        assertEquals(GpsLevel.WEAK, gpsLevel(25.1f, 500L))
        assertEquals(GpsLevel.WEAK, gpsLevel(Float.MAX_VALUE, 500L))
    }

    @Test
    fun labels_matchTheChipWording() {
        assertEquals("Searching for GPS…", gpsLabel(GpsLevel.SEARCHING, null))
        assertEquals("GPS ready ±8 m", gpsLabel(GpsLevel.READY, 8.2f))
        assertEquals("GPS weak ±45 m", gpsLabel(GpsLevel.WEAK, 44.6f))
        assertEquals("GPS weak", gpsLabel(GpsLevel.WEAK, Float.MAX_VALUE))
    }

    @Test
    fun tinyRun_underTenMetres() {
        assertEquals(true, isTinyRun(5.0, 120_000L, 40))
    }

    @Test
    fun tinyRun_shortWithoutFixes() {
        assertEquals(true, isTinyRun(0.0, 9_000L, 0))
    }

    @Test
    fun normalRun_isNotTiny() {
        assertEquals(false, isTinyRun(500.0, 30_000L, 3))
        assertEquals(false, isTinyRun(50.0, 60_000L, 0))
    }
}
