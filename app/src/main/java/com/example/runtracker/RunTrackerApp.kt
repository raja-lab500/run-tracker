package com.example.runtracker

import android.app.Application
import com.example.runtracker.core.CrashReporter
import com.example.runtracker.core.MapDiagnostics
import com.example.runtracker.tracking.Channels
import com.example.runtracker.ui.map.MAP_USER_AGENT
import com.example.runtracker.ui.map.MapStorage
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil

class RunTrackerApp : Application() {
    override fun onCreate() {
        // First, so any crash from here on is saved and shown on the next launch.
        CrashReporter.install(this)
        super.onCreate()
        // Each step is guarded so a failure here cannot stop the rest of the app from starting.
        runCatching { Channels.ensure(this) }
        // Also clears tile caches from older tile sources once, after an update.
        runCatching { MapStorage.init(this) }
        runCatching { MapDiagnostics.init(filesDir) }
        try {
            // Identify the app to map tile servers on every request.
            val client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    chain.proceed(chain.request().newBuilder().header("User-Agent", MAP_USER_AGENT).build())
                }
                .build()
            HttpRequestUtil.setOkHttpClient(client)
            MapLibre.getInstance(this)
            MapDiagnostics.note("maplibre-init", "Map engine loaded.")
        } catch (error: Throwable) {
            MapDiagnostics.record("maplibre-init", error)
        }
    }
}
