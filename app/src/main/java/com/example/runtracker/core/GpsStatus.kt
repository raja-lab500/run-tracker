package com.example.runtracker.core

import kotlin.math.roundToInt

/** How good the GPS signal looks right now. */
enum class GpsLevel { SEARCHING, READY, WEAK }

/** A fix older than this counts as no signal, so the chip does not say "ready" for a stale position. */
const val GPS_STALE_MS = 15_000L

/** Accuracy at or above this is shown without a number, because it means no real accuracy was reported. */
private const val NO_ACCURACY_M = 1_000f

/**
 * Turns the latest fix into a level. No fix, or a fix older than [GPS_STALE_MS], means still searching.
 * A fix at or better than the engine's accuracy limit is ready; anything worse is weak.
 */
fun gpsLevel(accuracyM: Float?, ageMs: Long?, goodAccuracyM: Float = TrackConfig().maxAccuracyM): GpsLevel = when {
    accuracyM == null || ageMs == null || ageMs > GPS_STALE_MS || accuracyM.isNaN() -> GpsLevel.SEARCHING
    accuracyM <= goodAccuracyM -> GpsLevel.READY
    else -> GpsLevel.WEAK
}

/** The text on the GPS chip for a level. Uses a plain "±" and the ellipsis character. */
fun gpsLabel(level: GpsLevel, accuracyM: Float?): String = when (level) {
    GpsLevel.SEARCHING -> "Searching for GPS…"
    GpsLevel.READY -> "GPS ready ±${accuracyM?.roundToInt() ?: 0} m"
    GpsLevel.WEAK -> if (accuracyM == null || accuracyM >= NO_ACCURACY_M) "GPS weak" else "GPS weak ±${accuracyM.roundToInt()} m"
}

/**
 * A run too short to be worth keeping by default: under 10 m, or under 20 s with no GPS fix recorded.
 * The app asks "Discard or save?" for these instead of saving silently.
 */
fun isTinyRun(distanceM: Double, durationMs: Long, fixCount: Int): Boolean =
    distanceM < 10.0 || (durationMs < 20_000L && fixCount == 0)
