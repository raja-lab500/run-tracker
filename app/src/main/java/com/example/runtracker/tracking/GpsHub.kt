package com.example.runtracker.tracking

import android.os.SystemClock
import com.example.runtracker.core.RawSample
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The newest raw GPS fix, for the Run screen pin and the GPS chip. [atMs] uses elapsedRealtime. */
data class GpsFix(val lat: Double, val lon: Double, val accuracyM: Float, val atMs: Long)

/**
 * Holds the latest fix from either the Run screen preview or the recording service, so the map
 * can show where you are before a run starts.
 */
object GpsHub {
    private val fixState = MutableStateFlow<GpsFix?>(null)
    val fix: StateFlow<GpsFix?> = fixState.asStateFlow()

    fun onRaw(sample: RawSample) {
        fixState.value = GpsFix(sample.lat, sample.lon, sample.accuracyM, SystemClock.elapsedRealtime())
    }
}
