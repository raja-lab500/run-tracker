package com.example.runtracker

import android.app.Application
import com.example.runtracker.core.CrashReporter
import com.example.runtracker.core.MapDiagnostics
import com.example.runtracker.tracking.Channels
import com.example.runtracker.ui.map.MapStorage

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
        MapDiagnostics.note("map-init", "Built-in tile map ready.")
    }
}
