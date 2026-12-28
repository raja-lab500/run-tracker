package com.example.runtracker.core

import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Current conditions from Open-Meteo. Temperature is in Celsius. */
data class CurrentWeather(val tempC: Double, val code: Int)

/** Open-Meteo forecast URL for current temperature and weather code. No API key needed. */
fun weatherUrl(lat: Double, lon: Double): String = String.format(
    Locale.US,
    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code",
    lat,
    lon,
)

/** Reads the "current" block of an Open-Meteo reply. Returns null for anything else (errors, empty text, offline). */
fun parseCurrentWeather(json: String): CurrentWeather? = runCatching {
    val cur = Json.parseToJsonElement(json).jsonObject.getValue("current").jsonObject
    CurrentWeather(
        tempC = cur.getValue("temperature_2m").jsonPrimitive.double,
        code = cur["weather_code"]?.jsonPrimitive?.int ?: 0,
    )
}.getOrNull()

/** Short label for a WMO weather code as used by Open-Meteo. */
fun weatherLabel(code: Int): String = when (code) {
    0 -> "Clear"
    1, 2 -> "Partly cloudy"
    3 -> "Overcast"
    45, 48 -> "Fog"
    51, 53, 55, 56, 57 -> "Drizzle"
    61, 63, 65, 66, 67, 80, 81, 82 -> "Rain"
    71, 73, 75, 77, 85, 86 -> "Snow"
    95, 96, 99 -> "Thunderstorm"
    else -> "Unknown"
}

/** Temperature in Celsius or Fahrenheit, rounded to whole degrees. */
fun formatTemp(tempC: Double, imperial: Boolean): String =
    if (imperial) "${Math.round(tempC * 9.0 / 5.0 + 32.0)}°F" else "${Math.round(tempC)}°C"
