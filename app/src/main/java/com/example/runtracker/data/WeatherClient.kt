package com.example.runtracker.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.example.runtracker.core.CurrentWeather
import com.example.runtracker.core.parseCurrentWeather
import com.example.runtracker.core.weatherUrl
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Current weather for the phone's last known place. Uses the network only for this one request.
 * Any failure (no location permission, no fix, offline, bad reply) returns null and the UI shows nothing.
 */
object WeatherClient {
    @SuppressLint("MissingPermission")
    suspend fun current(context: Context): CurrentWeather? = withContext<CurrentWeather?>(Dispatchers.IO) {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return@withContext null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return@withContext null
        val place: Location = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }
            ?: return@withContext null
        runCatching {
            val conn = URL(weatherUrl(place.latitude, place.longitude)).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 6000
                conn.readTimeout = 6000
                conn.setRequestProperty("User-Agent", "RunTracker")
                if (conn.responseCode != 200) {
                    null
                } else {
                    parseCurrentWeather(conn.inputStream.bufferedReader().use { it.readText() })
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }
}
