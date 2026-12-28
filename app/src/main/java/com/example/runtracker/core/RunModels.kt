package com.example.runtracker.core

enum class RunState { IDLE, RUNNING, PAUSED, FINISHED }

/** One raw location fix as delivered by the location provider. */
data class RawSample(
    val lat: Double,
    val lon: Double,
    val altM: Double?,
    /** Monotonic clock in ms (elapsedRealtime), used for timing. */
    val timeMs: Long,
    /** Wall clock in epoch ms, stored with the route for GPX and history. */
    val wallMs: Long,
    val accuracyM: Float,
    val speedMps: Float?,
)

/** A point that has passed the filters and is part of the route. */
data class RoutePoint(
    val lat: Double,
    val lon: Double,
    val altM: Double?,
    val wallMs: Long,
    val accuracyM: Float,
    val speedMps: Double,
    /** Active run duration at this point, excluding paused time. */
    val durationMs: Long,
)

data class SplitInfo(val km: Int, val durationMs: Long, val paceSecPerKm: Double)

sealed class EngineEvent {
    data class SplitReached(val split: SplitInfo) : EngineEvent()
    object AutoPaused : EngineEvent()
    object AutoResumed : EngineEvent()
}

data class LiveStats(
    val state: RunState,
    val autoPaused: Boolean,
    val distanceM: Double,
    val durationMs: Long,
    val avgPaceSecPerKm: Double?,
    val currentPaceSecPerKm: Double?,
    val currentSpeedMps: Double,
    val avgSpeedMps: Double,
    val maxSpeedMps: Double,
    val elevationGainM: Double,
    val calories: Double,
    val splits: List<SplitInfo>,
    val lastAccuracyM: Float?,
    val livePosition: Pair<Double, Double>?,
)

data class TrackConfig(
    val maxAccuracyM: Float = 25f,
    val maxSpeedMps: Double = 9.0,
    val minMoveM: Double = 2.0,
    val pauseSpeedMps: Double = 0.7,
    val resumeSpeedMps: Double = 1.2,
    val stillMs: Long = 10_000L,
    val paceWindowMs: Long = 30_000L,
    val elevationNoiseM: Double = 3.0,
)

/** Calories from the ACSM running equation (VO2 = 0.2 * m/min + 3.5) with 5 kcal per litre of O2. */
fun estimateCalories(distanceM: Double, durationMs: Long, weightKg: Double): Double {
    if (distanceM <= 0.0 || durationMs <= 0L || weightKg <= 0.0) return 0.0
    val minutes = durationMs / 60_000.0
    return weightKg * (0.2 * distanceM + 3.5 * minutes) / 200.0
}
