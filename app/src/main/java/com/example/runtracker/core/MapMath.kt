package com.example.runtracker.core

import java.util.Locale
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.tan

/*
 * Map maths with no Android or map SDK types, so it can be unit tested on the JVM.
 * Tiles follow the usual Web Mercator "slippy map" grid used by vector and raster tile servers.
 */

/** A latitude and longitude pair in degrees. */
data class MapPoint(val lat: Double, val lon: Double)

/** Mercator tiles stop at about 85.05 degrees north and south. */
const val MERCATOR_MAX_LAT = 85.0511287798

/** Most map tiles one saved offline area may hold. Keeps downloads and storage bounded. */
const val MAX_OFFLINE_TILES = 1200L

/** Saved offline areas never go past this zoom level. */
const val OFFLINE_MAX_ZOOM = 15

/** An offline area also keeps this many zoom levels below the current view, down to a floor of zoom 0. */
const val OFFLINE_ZOOM_STEPS_BELOW = 2

/** Most saved offline areas kept at once. */
const val MAX_OFFLINE_AREAS = 8

/** Accuracy circles are drawn only up to this radius. Larger values mean a poor fix. */
const val ACCURACY_MAX_SHOWN_M = 2000.0

private const val EARTH_RADIUS_M = 6_371_000.0

/** A GeoJSON feature collection with nothing in it. */
const val EMPTY_FEATURES = """{"type":"FeatureCollection","features":[]}"""

fun clampLat(lat: Double): Double = lat.coerceIn(-MERCATOR_MAX_LAT, MERCATOR_MAX_LAT)

/** Wraps a longitude into the range -180 to 180. */
fun normaliseLon(lon: Double): Double = ((lon + 540.0) % 360.0) - 180.0

/** Tile column for a longitude at a zoom level, clamped to the world. */
fun tileX(lon: Double, zoom: Int): Int {
    val n = 1 shl zoom
    val x = floor((lon + 180.0) / 360.0 * n).toInt()
    return x.coerceIn(0, n - 1)
}

/** Tile row for a latitude at a zoom level, clamped to the world. */
fun tileY(lat: Double, zoom: Int): Int {
    val n = 1 shl zoom
    val rad = Math.toRadians(clampLat(lat))
    val y = floor((1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * n).toInt()
    return y.coerceIn(0, n - 1)
}

/** Pixel size of one map tile. */
const val TILE_PX = 256

/** Zoom limits for the built-in map. */
const val MAP_MIN_ZOOM = 2.0
const val MAP_MAX_ZOOM = 19.0

/**
 * Tiles covering a box at one zoom level: rows [yMin] to [yMax] and [columns] columns starting at [xStart].
 * Columns wrap past the 180 degree line, so read the real tile number with [tileColumn].
 */
data class TileRange(val zoom: Int, val yMin: Int, val yMax: Int, val xStart: Int, val columns: Int) {
    val count: Long get() = (yMax - yMin + 1).toLong() * columns

    fun tileColumn(i: Int): Int = (xStart + i) % (1 shl zoom)
}

/** The tiles covering a box at one zoom level. The box may cross the 180 degree line. */
fun tileRange(north: Double, south: Double, west: Double, east: Double, zoom: Int): TileRange {
    val n = 1 shl zoom
    val y1 = tileY(north, zoom)
    val y2 = tileY(south, zoom)
    val xw = tileX(west, zoom)
    val xe = tileX(east, zoom)
    val columns = if (xe >= xw) xe - xw + 1 else n - xw + xe + 1
    return TileRange(zoom, min(y1, y2), max(y1, y2), xw, columns)
}

/**
 * How many tiles cover a box at one zoom level. The box may cross the 180 degree line,
 * in which case [west] is larger than [east].
 */
fun tilesInBox(north: Double, south: Double, west: Double, east: Double, zoom: Int): Long =
    tileRange(north, south, west, east, zoom).count

/** Fraction of the world from west to east, 0 at lon -180 and 1 at lon 180. */
fun lonToWorldX(lon: Double): Double = (lon + 180.0) / 360.0

/** Fraction of the world from north to south, 0 at the top of the Mercator map. */
fun latToWorldY(lat: Double): Double {
    val rad = Math.toRadians(clampLat(lat))
    return (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0
}

fun worldXToLon(wx: Double): Double = wx * 360.0 - 180.0

fun worldYToLat(wy: Double): Double = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * wy))))

/** Longitude of the west edge of tile column [x]. */
fun tileToLon(x: Int, zoom: Int): Double = worldXToLon(x.toDouble() / (1 shl zoom))

/** Latitude of the north edge of tile row [y]. */
fun tileToLat(y: Int, zoom: Int): Double = worldYToLat(y.toDouble() / (1 shl zoom))

/** Ground metres covered by one screen pixel at a latitude and zoom level (256 pixel tiles). */
fun metersPerPixel(lat: Double, zoom: Double): Double =
    156543.03392 * cos(Math.toRadians(clampLat(lat))) / Math.pow(2.0, zoom)

/** Tiles covering a box across an inclusive range of zoom levels. */
fun tilesInRange(north: Double, south: Double, west: Double, east: Double, zoomMin: Int, zoomMax: Int): Long {
    var total = 0L
    for (z in zoomMin..zoomMax) total += tilesInBox(north, south, west, east, z)
    return total
}

/**
 * Zoom levels saved for an offline area around the current view: two levels below the view
 * (floored at 0), up to [OFFLINE_MAX_ZOOM]. A view already at or past the maximum saves only the top level.
 */
fun offlineZoomRange(currentZoom: Double): IntRange {
    val bottom = (floor(currentZoom).toInt() - OFFLINE_ZOOM_STEPS_BELOW).coerceIn(0, OFFLINE_MAX_ZOOM)
    return bottom..OFFLINE_MAX_ZOOM
}

/** Great-circle distance in metres, used by the tests to check the accuracy circle. */
fun distanceM(a: MapPoint, b: MapPoint): Double {
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val h = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * EARTH_RADIUS_M * asin(min(1.0, kotlin.math.sqrt(h)))
}

/**
 * A ring of points roughly [radiusM] metres from [center]. The first point is repeated at the end
 * so the ring closes. Used for the GPS accuracy circle.
 */
fun circlePolygon(center: MapPoint, radiusM: Double, steps: Int = 48): List<MapPoint> {
    val d = radiusM / EARTH_RADIUS_M
    val lat1 = Math.toRadians(center.lat)
    val lon1 = Math.toRadians(center.lon)
    return (0..steps).map { i ->
        val bearing = 2 * PI * i / steps
        val lat2 = asin(sin(lat1) * cos(d) + cos(lat1) * sin(d) * cos(bearing))
        val lon2 = lon1 + atan2(sin(bearing) * sin(d) * cos(lat1), cos(d) - sin(lat1) * sin(lat2))
        MapPoint(Math.toDegrees(lat2), normaliseLon(Math.toDegrees(lon2)))
    }
}

private fun isFinite(p: MapPoint): Boolean = p.lat.isFinite() && p.lon.isFinite()

private fun coord(p: MapPoint): String =
    "[${String.format(Locale.US, "%.7f", p.lon)},${String.format(Locale.US, "%.7f", p.lat)}]"

/** A single point as a GeoJSON feature collection. Empty when there is no point. */
fun pointJson(p: MapPoint?): String {
    if (p == null || !isFinite(p)) return EMPTY_FEATURES
    return """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":${coord(p)}}}]}"""
}

/** A route as a GeoJSON line. Needs at least two usable points, otherwise empty. */
fun lineJson(points: List<MapPoint>): String {
    val clean = points.filter(::isFinite)
    if (clean.size < 2) return EMPTY_FEATURES
    val coords = clean.joinToString(",", "[", "]") { coord(it) }
    return """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":$coords}}]}"""
}

/** A ring as a GeoJSON polygon. Closes the ring itself. Needs at least three usable points. */
fun polygonJson(ring: List<MapPoint>): String {
    val clean = ring.filter(::isFinite)
    if (clean.size < 3) return EMPTY_FEATURES
    val closed = if (clean.first() == clean.last()) clean else clean + clean.first()
    val coords = closed.joinToString(",", "[[", "]]") { coord(it) }
    return """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{},"geometry":{"type":"Polygon","coordinates":$coords}}]}"""
}
