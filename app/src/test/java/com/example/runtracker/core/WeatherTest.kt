package com.example.runtracker.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherTest {
    @Test
    fun parsesCurrentBlock() {
        val json = """{"latitude":51.5,"current":{"time":"2026-12-27T10:00","temperature_2m":7.4,"weather_code":3}}"""
        val w = parseCurrentWeather(json)
        assertEquals(7.4, w!!.tempC, 1e-9)
        assertEquals(3, w.code)
    }

    @Test
    fun errorsAndOfflineReplies_giveNull() {
        assertNull(parseCurrentWeather(""))
        assertNull(parseCurrentWeather("""{"error":true,"reason":"bad"}"""))
        assertNull(parseCurrentWeather("""{"current":{"weather_code":1}}"""))
    }

    @Test
    fun labelsAndUnits() {
        assertEquals("Clear", weatherLabel(0))
        assertEquals("Rain", weatherLabel(63))
        assertEquals("Unknown", weatherLabel(999))
        assertEquals("-4°C", formatTemp(-3.6, false))
        assertEquals("32°F", formatTemp(0.0, true))
    }

    @Test
    fun urlHasCoordinatesAndFields() {
        val u = weatherUrl(51.5074, -0.1278)
        assertTrue(u.contains("latitude=51.5074&longitude=-0.1278"))
        assertTrue(u.contains("temperature_2m,weather_code"))
    }
}
