package com.example.runtracker.core

import java.util.Locale

const val METERS_PER_MILE = 1609.344
const val FEET_PER_METER = 3.28084

/** Formats milliseconds as m:ss, or h:mm:ss from one hour on. */
fun formatDuration(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) + 500) / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

/** Pace in seconds per km, shown per km or per mile. Null or non-finite gives a dash. */
fun formatPace(secPerKm: Double?, imperial: Boolean): String {
    if (secPerKm == null || !secPerKm.isFinite() || secPerKm <= 0.0) return "--:--"
    val sec = if (imperial) secPerKm * METERS_PER_MILE / 1000.0 else secPerKm
    val total = Math.round(sec).toLong()
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}

fun paceUnit(imperial: Boolean): String = if (imperial) "/mi" else "/km"

fun distanceValue(meters: Double, imperial: Boolean): Double =
    if (imperial) meters / METERS_PER_MILE else meters / 1000.0

fun distanceUnit(imperial: Boolean): String = if (imperial) "mi" else "km"

fun formatDistance(meters: Double, imperial: Boolean): String {
    val v = distanceValue(meters.coerceAtLeast(0.0), imperial)
    return String.format(Locale.US, "%.2f", v)
}

fun formatSpeed(mps: Double, imperial: Boolean): String {
    val v = if (imperial) mps * 3600.0 / METERS_PER_MILE else mps * 3.6
    return String.format(Locale.US, "%.1f", v.coerceAtLeast(0.0))
}

fun speedUnit(imperial: Boolean): String = if (imperial) "mph" else "km/h"

fun formatElevation(meters: Double, imperial: Boolean): String {
    val v = if (imperial) meters * FEET_PER_METER else meters
    return String.format(Locale.US, "%d", Math.round(v.coerceAtLeast(0.0)))
}

fun elevationUnit(imperial: Boolean): String = if (imperial) "ft" else "m"

/** Pace in seconds per km from a duration and a distance in metres. Null when distance is too small to be meaningful. */
fun paceSecPerKm(durationMs: Long, distanceM: Double): Double? {
    if (distanceM < 10.0 || durationMs <= 0L) return null
    return (durationMs / 1000.0) / (distanceM / 1000.0)
}
