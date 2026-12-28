package com.example.runtracker.data

import com.example.runtracker.core.RoutePoint
import com.example.runtracker.core.RunState
import com.example.runtracker.core.LiveStats

fun RoutePointEntity.toRoutePoint() = RoutePoint(
    lat = lat, lon = lon, altM = altM, wallMs = wallMs,
    accuracyM = accuracyM, speedMps = speedMps, durationMs = durationMs,
)

fun RoutePoint.toEntity(runId: Long) = RoutePointEntity(
    runId = runId, lat = lat, lon = lon, altM = altM, wallMs = wallMs,
    accuracyM = accuracyM, speedMps = speedMps, durationMs = durationMs,
)

fun LiveStats.totalsFor(runId: Long, start: Long, weightKg: Double, status: String, notes: String = "", mood: Int = 0) =
    RunEntity(
        id = runId,
        startWallMs = start,
        endWallMs = null,
        status = status,
        distanceM = distanceM,
        durationMs = durationMs,
        elevationGainM = elevationGainM,
        calories = calories,
        maxSpeedMps = maxSpeedMps,
        weightKg = weightKg,
        notes = notes,
        mood = mood,
    )

fun RunState.isActiveStatus(): Boolean = this == RunState.RUNNING || this == RunState.PAUSED
