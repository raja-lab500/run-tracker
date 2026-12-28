package com.example.runtracker.ui.map

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.runtracker.core.ACCURACY_MAX_SHOWN_M
import com.example.runtracker.core.Pt2
import com.example.runtracker.core.pickRouteIndex
import com.example.runtracker.core.routeMidpoint
import com.example.runtracker.core.MAP_MAX_ZOOM
import com.example.runtracker.core.MAP_MIN_ZOOM
import com.example.runtracker.core.MapPoint
import com.example.runtracker.core.MapStyle
import com.example.runtracker.core.TILE_PX
import com.example.runtracker.core.clampLat
import com.example.runtracker.core.TileSourceSpec
import com.example.runtracker.core.TileSources
import com.example.runtracker.core.darkTileMatrix
import com.example.runtracker.core.latToWorldY
import com.example.runtracker.core.lonToWorldX
import com.example.runtracker.core.metersPerPixel
import com.example.runtracker.core.normaliseLon
import com.example.runtracker.core.worldXToLon
import com.example.runtracker.core.worldYToLat
import kotlinx.coroutines.flow.collect
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.round

/** Where the built-in map opens before there is a GPS fix (central London). */
const val MAP_DEFAULT_LAT = 51.5072
const val MAP_DEFAULT_LON = -0.1276
const val MAP_DEFAULT_ZOOM = 16.0

private val PLACEHOLDER = Color(0xFF13161A)

/** Colour of the planned route and destination pin. Not the neon green used for the run. */
private val PLANNED_CYAN = Color(0xFF38D5FF)
private val LN2 = ln(2.0)

/** The tile grid visible on screen: one zoom level, a range of columns (unwrapped) and rows (clamped). */
data class TileWindow(val zoom: Int, val tx0: Int, val tx1: Int, val ty0: Int, val ty1: Int)

/** A box on the map in degrees. */
data class MapBounds(val north: Double, val south: Double, val west: Double, val east: Double)

/**
 * Camera for the built-in map. The centre is a fraction of the world (0 to 1 both ways), so
 * the map never needs a native library. Zoom is a fractional Web Mercator zoom level.
 */
class TileMapState {
    var cx by mutableDoubleStateOf(lonToWorldX(MAP_DEFAULT_LON))
    var cy by mutableDoubleStateOf(latToWorldY(MAP_DEFAULT_LAT))
    var zoom by mutableDoubleStateOf(MAP_DEFAULT_ZOOM)
    var viewW by mutableIntStateOf(0)
    var viewH by mutableIntStateOf(0)

    /** True once the map has moved to the first GPS fix. */
    var centred = false

    /** Called when the person drags the map, so the screen can stop following the runner. */
    var onPan: () -> Unit = {}

    /** Width of the whole world in pixels at the current zoom. */
    fun worldPx(): Double = TILE_PX * Math.pow(2.0, zoom)

    fun setView(w: Int, h: Int) {
        viewW = w
        viewH = h
    }

    fun panBy(dx: Double, dy: Double) {
        val wp = worldPx()
        cx = wrap01(cx - dx / wp)
        cy = (cy - dy / wp).coerceIn(0.0, 1.0)
    }

    /** Zooms by [factor] keeping the point under the finger (or double tap) still. */
    fun zoomAt(ax: Double, ay: Double, factor: Double) {
        val newZoom = clampZoom(zoom + ln(factor) / LN2)
        if (newZoom == zoom) return
        val oldPx = worldPx()
        val anchorX = cx + (ax - viewW / 2.0) / oldPx
        val anchorY = cy + (ay - viewH / 2.0) / oldPx
        zoom = newZoom
        val newPx = worldPx()
        cx = wrap01(anchorX - (ax - viewW / 2.0) / newPx)
        cy = (anchorY - (ay - viewH / 2.0) / newPx).coerceIn(0.0, 1.0)
    }

    /** Moves the centre to a point, optionally changing the zoom. */
    fun centreOn(p: MapPoint, newZoom: Double? = null) {
        if (newZoom != null) zoom = clampZoom(newZoom)
        cx = wrap01(lonToWorldX(p.lon))
        cy = latToWorldY(p.lat)
    }

    /**
     * Zooms and centres so every point fits on screen with [pad] pixels around it. [top] and
     * [bottom] are the pixels covered by the directions card and the sheet, so the route sits in
     * the visible middle of the map.
     */
    fun fitPoints(points: List<MapPoint>, pad: Double, top: Double = pad, bottom: Double = pad) {
        if (points.isEmpty() || viewW <= 0 || viewH <= 0) return
        var minX = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        for (p in points) {
            val x = lonToWorldX(p.lon)
            val y = latToWorldY(p.lat)
            minX = min(minX, x)
            maxX = max(maxX, x)
            minY = min(minY, y)
            maxY = max(maxY, y)
        }
        centred = true
        if (maxX - minX < 1e-7 && maxY - minY < 1e-7) {
            centreOn(points.first(), 17.0)
            return
        }
        val spanX = max(maxX - minX, 1e-9)
        val spanY = max(maxY - minY, 1e-9)
        val fitX = max(viewW - 2 * pad, 1.0)
        val fitY = max(viewH - top - bottom, 1.0)
        val zx = ln(fitX / (TILE_PX * spanX)) / LN2
        val zy = ln(fitY / (TILE_PX * spanY)) / LN2
        zoom = clampZoom(min(zx, zy))
        cx = wrap01((minX + maxX) / 2)
        // The visible band is [top, height - bottom]; move the centre so its middle sits there.
        cy = (((minY + maxY) / 2) - (top - bottom) / (2 * worldPx())).coerceIn(0.0, 1.0)
    }

    /** The box currently on screen, or null before the view has a size. */
    fun visibleBounds(): MapBounds? {
        if (viewW <= 0 || viewH <= 0) return null
        val px = worldPx()
        val halfX = viewW / 2.0 / px
        val halfY = viewH / 2.0 / px
        val north = worldYToLat(max(0.0, cy - halfY))
        val south = worldYToLat(min(1.0, cy + halfY))
        if (2 * halfX >= 1.0) return MapBounds(north, south, -180.0, 180.0)
        return MapBounds(north, south, normaliseLon(worldXToLon(cx - halfX)), normaliseLon(worldXToLon(cx + halfX)))
    }

    /** The tile grid needed for the current view at the whole-number zoom level below the camera zoom. */
    fun window(): TileWindow {
        val zi = floor(zoom).toInt()
        val n = 1 shl zi
        val tile = worldPx() / n
        val halfX = viewW / 2.0 / tile
        val halfY = viewH / 2.0 / tile
        val cxT = cx * n
        val cyT = cy * n
        return TileWindow(
            zoom = zi,
            tx0 = floor(cxT - halfX).toInt(),
            tx1 = floor(cxT + halfX).toInt(),
            ty0 = floor(cyT - halfY).toInt().coerceIn(0, n - 1),
            ty1 = floor(cyT + halfY).toInt().coerceIn(0, n - 1),
        )
    }
}

private fun wrap01(v: Double): Double = ((v % 1.0) + 1.0) % 1.0

/** Shifts a world distance into the range -0.5 to 0.5, so the map wraps across the 180 degree line. */
private fun wrapHalf(d: Double): Double = d - round(d)

private fun clampZoom(z: Double): Double = z.coerceIn(MAP_MIN_ZOOM, MAP_MAX_ZOOM)

/** Screen mapping for one frame: world fractions to pixels, centred on the camera. */
private class TileCamera(val cx: Double, val cy: Double, val px: Double, val w: Float, val h: Float) {
    fun xRaw(wx: Double): Float = ((wx - cx) * px + w / 2.0).toFloat()

    fun yRaw(wy: Double): Float = ((wy - cy) * px + h / 2.0).toFloat()

    /** Screen x of a world fraction, using the copy nearest the centre. */
    fun x(wx: Double): Float = xRaw(cx + wrapHalf(wx - cx))

    fun point(p: MapPoint): Offset = Offset(x(lonToWorldX(p.lon)), yRaw(latToWorldY(p.lat)))

    /** Route points on one continuous line, so the line does not jump across the 180 degree line. */
    fun routeOffsets(route: List<MapPoint>): List<Offset> {
        val out = ArrayList<Offset>(route.size)
        var prev = 0.0
        for ((i, p) in route.withIndex()) {
            var wx = lonToWorldX(p.lon)
            if (i == 0) {
                wx = cx + wrapHalf(wx - cx)
            } else {
                while (wx - prev > 0.5) wx -= 1.0
                while (wx - prev < -0.5) wx += 1.0
            }
            prev = wx
            out.add(Offset(xRaw(wx), yRaw(latToWorldY(p.lat))))
        }
        return out
    }
}

/** Turns a bright tile dark, for sources whose own tiles are light (see [TileSourceSpec.darkFilter]). */
private val DARK_TILE_FILTER: ColorFilter = ColorFilter.colorMatrix(ColorMatrix(darkTileMatrix()))

private fun filterFor(hit: TileHit): ColorFilter? = if (hit.source.darkFilter) DARK_TILE_FILTER else null

/** Draws the cached tiles for the window. Falls back to a larger parent tile, then to a dark placeholder. */
private fun DrawScope.drawBasemap(
    cam: TileCamera,
    sources: List<TileSourceSpec>,
    win: TileWindow,
    @Suppress("UNUSED_PARAMETER") frame: Int,
) {
    val n = 1 shl win.zoom
    for (ty in win.ty0..win.ty1) {
        val top = cam.yRaw(ty.toDouble() / n).roundToInt()
        val bottom = cam.yRaw((ty + 1).toDouble() / n).roundToInt()
        val h = bottom - top
        if (h <= 0) continue
        for (tx in win.tx0..win.tx1) {
            val left = cam.xRaw(tx.toDouble() / n).roundToInt()
            val right = cam.xRaw((tx + 1).toDouble() / n).roundToInt()
            val w = right - left
            if (w <= 0) continue
            val xw = ((tx % n) + n) % n
            val dst = IntOffset(left, top)
            val dstSize = IntSize(w, h)
            val tile = TileStore.peek(sources, win.zoom, xw, ty)
            if (tile != null) {
                drawImage(tile.bitmap, dstOffset = dst, dstSize = dstSize, colorFilter = filterFor(tile))
            } else if (!drawParentTile(sources, win.zoom, xw, ty, dst, dstSize)) {
                drawRect(color = PLACEHOLDER, topLeft = Offset(left.toFloat(), top.toFloat()), size = Size(w.toFloat(), h.toFloat()))
            }
        }
    }
}

/** Stretches a cached tile from up to three zoom levels out, so a missing tile still shows some map. */
private fun DrawScope.drawParentTile(
    sources: List<TileSourceSpec>,
    zoom: Int,
    xw: Int,
    y: Int,
    dst: IntOffset,
    dstSize: IntSize,
): Boolean {
    for (p in 1..3) {
        if (zoom - p < 0) break
        val hit = TileStore.peek(sources, zoom - p, xw shr p, y shr p) ?: continue
        val parent = hit.bitmap
        val subW = parent.width shr p
        val subH = parent.height shr p
        if (subW <= 0 || subH <= 0) continue
        val mask = (1 shl p) - 1
        drawImage(
            parent,
            srcOffset = IntOffset((xw and mask) * subW, (y and mask) * subH),
            srcSize = IntSize(subW, subH),
            dstOffset = dst,
            dstSize = dstSize,
            colorFilter = filterFor(hit),
        )
        return true
    }
    return false
}

/** The run line with a neon glow, the start and finish dots, the accuracy circle and the live pulse dot. */
private fun DrawScope.drawRunOverlay(
    cam: TileCamera,
    route: List<MapPoint>,
    current: MapPoint?,
    accuracyM: Double?,
    zoom: Double,
    finished: Boolean,
    accent: Color,
    pulse: Float,
    routes: List<List<MapPoint>> = emptyList(),
    selectedRoute: Int = 0,
    routeLabels: List<String> = emptyList(),
    stops: List<MapPoint> = emptyList(),
    dashed: Boolean = false,
    destination: MapPoint? = null,
) {
    // Alternatives first: thin and muted. The selected route is drawn last, in glowing cyan.
    routes.forEachIndexed { i, r ->
        if (i != selectedRoute && r.size >= 2) {
            drawPath(routePath(cam, r), color = ALT_LINE, style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
    routes.getOrNull(selectedRoute)?.takeIf { it.size >= 2 }?.let { r ->
        val p = routePath(cam, r)
        if (dashed) {
            // A straight-line fallback is dashed, so it never looks like a checked route.
            drawPath(p, color = PLANNED_CYAN.copy(alpha = 0.3f), style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(
                p,
                color = PLANNED_CYAN,
                style = Stroke(
                    width = 4.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14.dp.toPx(), 9.dp.toPx())),
                ),
            )
        } else {
            drawPath(p, color = PLANNED_CYAN.copy(alpha = 0.2f), style = Stroke(width = 18.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(p, color = PLANNED_CYAN.copy(alpha = 0.45f), style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(p, color = lerp(PLANNED_CYAN, Color.White, 0.35f), style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
    stops.forEach { s ->
        val c = cam.point(s)
        drawCircle(color = Color.White, radius = 6.dp.toPx(), center = c)
        drawCircle(color = PLANNED_CYAN, radius = 6.dp.toPx(), center = c, style = Stroke(width = 2.dp.toPx()))
    }
    // Time bubble at the midpoint of each route. The selected one is dark blue, the others white.
    routes.forEachIndexed { i, r ->
        val label = routeLabels.getOrNull(i) ?: return@forEachIndexed
        val mid = routeMidpoint(r) ?: return@forEachIndexed
        drawTimeBubble(cam.point(mid), label, selected = i == selectedRoute)
    }
    destination?.let { d ->
        val c = cam.point(d)
        drawCircle(color = PLANNED_CYAN, radius = 11.dp.toPx(), center = Offset(c.x, c.y - 12.dp.toPx()))
        drawCircle(color = Color.White, radius = 11.dp.toPx(), center = Offset(c.x, c.y - 12.dp.toPx()), style = Stroke(width = 2.dp.toPx()))
        drawCircle(color = Color.White, radius = 4.dp.toPx(), center = Offset(c.x, c.y - 12.dp.toPx()))
        drawCircle(color = PLANNED_CYAN, radius = 4.dp.toPx(), center = c)
    }

    if (route.size >= 2) {
        val path = Path()
        cam.routeOffsets(route).forEachIndexed { i, o ->
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
        }
        drawPath(path, color = accent.copy(alpha = 0.18f), style = Stroke(width = 18.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, color = accent.copy(alpha = 0.4f), style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, color = lerp(accent, Color.White, 0.45f), style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    route.firstOrNull()?.let { drawCircle(color = Color.White, radius = 5.dp.toPx(), center = cam.point(it)) }
    if (finished) {
        route.lastOrNull()?.let { drawCircle(color = RtColorsPink, radius = 5.dp.toPx(), center = cam.point(it)) }
    }
    if (current == null) return
    val c = cam.point(current)
    if (accuracyM != null && accuracyM > 0.0 && accuracyM <= ACCURACY_MAX_SHOWN_M) {
        val r = (accuracyM / metersPerPixel(current.lat, zoom)).toFloat()
        drawCircle(color = accent, radius = r, center = c, alpha = 0.18f)
        drawCircle(color = accent, radius = r, center = c, alpha = 0.5f, style = Stroke(width = 1.dp.toPx()))
    }
    drawCircle(color = accent, radius = (6f + 18f * pulse).dp.toPx(), center = c, alpha = 0.5f * (1f - pulse), style = Stroke(width = 2.dp.toPx()))
    drawCircle(color = accent, radius = 7.dp.toPx(), center = c)
    drawCircle(color = Color.White, radius = 7.dp.toPx(), center = c, style = Stroke(width = 2.dp.toPx()))
}

private val RtColorsPink = com.example.runtracker.ui.theme.RtColors.Pink

/** Muted blue-grey for the alternative routes, so they read as second choices. */
private val ALT_LINE = Color(0xFF7A8CA6).copy(alpha = 0.85f)

/** Dark blue for the selected route's time bubble. */
private val BUBBLE_SELECTED = Color(0xFF1B3A7A)

private fun routePath(cam: TileCamera, route: List<MapPoint>): Path {
    val path = Path()
    cam.routeOffsets(route).forEachIndexed { i, o ->
        if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
    }
    return path
}

/**
 * A rounded time label centred on [c]. Selected: dark blue with white text and a small dot.
 * Other routes: white with dark text.
 */
private fun DrawScope.drawTimeBubble(c: Offset, label: String, selected: Boolean) {
    val paint = android.graphics.Paint().apply {
        isAntiAlias = true
        textSize = 13.sp.toPx()
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        textAlign = android.graphics.Paint.Align.CENTER
        color = if (selected) android.graphics.Color.WHITE else android.graphics.Color.rgb(0x1A, 0x1F, 0x24)
    }
    val textW = paint.measureText(label)
    val padH = 10.dp.toPx()
    val iconW = if (selected) 12.dp.toPx() else 0f
    val w = textW + iconW + 2 * padH
    val h = 24.dp.toPx()
    val left = c.x - w / 2f
    val top = c.y - h / 2f
    drawRoundRect(
        color = if (selected) BUBBLE_SELECTED else Color.White,
        topLeft = Offset(left, top),
        size = Size(w, h),
        cornerRadius = CornerRadius(h / 2f),
    )
    if (selected) {
        drawCircle(color = Color.White, radius = 3.dp.toPx(), center = Offset(left + padH + 3.dp.toPx(), c.y))
    }
    val fm = paint.fontMetrics
    val baseline = c.y - (fm.ascent + fm.descent) / 2f
    drawContext.canvas.nativeCanvas.drawText(label, left + padH + iconW + textW / 2f, baseline, paint)
}

/**
 * Which planned route a tap hit: a time bubble first, then the nearest line within a finger's
 * width. Null when the tap missed every route. Sizes are in pixels.
 */
private fun pickPlannedRoute(
    state: TileMapState,
    routes: List<List<MapPoint>>,
    o: Offset,
    halfW: Double,
    halfH: Double,
    slop: Double,
): Int? {
    if (routes.isEmpty() || state.viewW <= 0) return null
    val cam = TileCamera(state.cx, state.cy, state.worldPx(), state.viewW.toFloat(), state.viewH.toFloat())
    val lines = routes.map { r -> cam.routeOffsets(r).map { Pt2(it.x.toDouble(), it.y.toDouble()) } }
    val bubbles = routes.map { r ->
        routeMidpoint(r)?.let { m ->
            val c = cam.point(m)
            Pt2(c.x.toDouble(), c.y.toDouble())
        }
    }
    return pickRouteIndex(Pt2(o.x.toDouble(), o.y.toDouble()), lines, bubbles, halfW, halfH, slop)
}

/** A screen pixel to lat and lon, using the same camera as the drawing. */
private fun screenToMap(state: TileMapState, o: Offset): MapPoint {
    val px = state.worldPx()
    val wx = state.cx + (o.x - state.viewW / 2.0) / px
    val wy = state.cy + (o.y - state.viewH / 2.0) / px
    return MapPoint(clampLat(worldYToLat(wy)), normaliseLon(worldXToLon(wx)))
}

/**
 * The built-in map. Tiles come from Esri and OpenStreetMap (or the offline store), so it works
 * without the map engine. Drag to pan, pinch or double tap to zoom.
 */
@Composable
fun TileRunMap(
    route: List<MapPoint>,
    current: MapPoint?,
    accuracyM: Float?,
    finished: Boolean,
    follow: Boolean,
    style: MapStyle,
    accent: Color,
    fitRoute: Boolean,
    state: TileMapState,
    modifier: Modifier = Modifier,
    routes: List<List<MapPoint>> = emptyList(),
    selectedRoute: Int = 0,
    routeLabels: List<String> = emptyList(),
    stops: List<MapPoint> = emptyList(),
    dashed: Boolean = false,
    destination: MapPoint? = null,
    /** Space covered by overlays at the top (the directions card) and bottom (the sheet). */
    insetTop: Dp = 0.dp,
    insetBottom: Dp = 0.dp,
    onSelectRoute: (Int) -> Unit = {},
    onTapMap: (MapPoint) -> Unit = {},
    onLongPress: (MapPoint) -> Unit = {},
) {
    val context = LocalContext.current
    remember { MapStorage.init(context.applicationContext) }
    val sources = remember(style) { style.chain }
    val density = LocalDensity.current
    val longPress by rememberUpdatedState(onLongPress)
    val tapMap by rememberUpdatedState(onTapMap)
    val selectRoute by rememberUpdatedState(onSelectRoute)
    val currentRoutes by rememberUpdatedState(routes)
    val tileTick by TileStore.tick.collectAsState()
    val offline by TileStore.offline.collectAsState()
    val transition = rememberInfiniteTransition(label = "run-pulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(1600), repeatMode = RepeatMode.Restart),
        label = "run-pulse-phase",
    )

    LaunchedEffect(sources) {
        snapshotFlow { state.window() }.collect { TileStore.request(sources, it) }
    }
    LaunchedEffect(current, follow) {
        val p = current ?: return@LaunchedEffect
        if (!state.centred) {
            state.centreOn(p, 17.0)
            state.centred = true
        } else if (follow) {
            state.centreOn(p)
        }
    }
    LaunchedEffect(fitRoute, route.size, state.viewW, state.viewH) {
        if (fitRoute && route.isNotEmpty()) state.fitPoints(route, 48.0)
    }
    // Fit the camera to every planned route and the destination, leaving room for the card and sheet.
    val topPx = with(density) { insetTop.toPx() }.toDouble()
    val bottomPx = with(density) { insetBottom.toPx() }.toDouble()
    LaunchedEffect(routes, destination, insetTop, insetBottom, state.viewW, state.viewH) {
        if (routes.isEmpty() || state.viewW <= 0) return@LaunchedEffect
        val points = routes.flatten() + listOfNotNull(destination)
        state.fitPoints(points, 48.0, top = topPx + 24.0, bottom = bottomPx + 24.0)
    }

    Box(
        modifier = modifier
            .background(PLACEHOLDER)
            .onSizeChanged { state.setView(it.width, it.height) }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoomChange, _ ->
                    if (zoomChange != 1f) {
                        state.zoomAt(centroid.x.toDouble(), centroid.y.toDouble(), zoomChange.toDouble())
                    }
                    if (pan.getDistance() > 0.5f) {
                        state.panBy(pan.x.toDouble(), pan.y.toDouble())
                        state.onPan()
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { o -> state.zoomAt(o.x.toDouble(), o.y.toDouble(), 2.0) },
                    onTap = { o ->
                        // A tap on a route's line or time bubble selects that route. Otherwise the
                        // tap goes to the map (used by "Choose on map" and "Add stops").
                        val hit = pickPlannedRoute(
                            state,
                            currentRoutes,
                            o,
                            halfW = with(density) { 46.dp.toPx() }.toDouble(),
                            halfH = with(density) { 16.dp.toPx() }.toDouble(),
                            slop = with(density) { 22.dp.toPx() }.toDouble(),
                        )
                        if (hit != null) selectRoute(hit) else tapMap(screenToMap(state, o))
                    },
                    onLongPress = { o -> longPress(screenToMap(state, o)) },
                )
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cam = TileCamera(state.cx, state.cy, state.worldPx(), size.width, size.height)
            drawBasemap(cam, sources, state.window(), tileTick)
            drawRunOverlay(
                cam = cam,
                route = route,
                current = current,
                accuracyM = accuracyM?.toDouble(),
                zoom = state.zoom,
                finished = finished,
                accent = accent,
                pulse = pulse,
                routes = routes,
                selectedRoute = selectedRoute,
                routeLabels = routeLabels,
                stops = stops,
                dashed = dashed,
                destination = destination,
            )
        }
        if (offline) {
            Text(
                text = "No connection – showing saved tiles",
                style = MaterialTheme.typography.labelSmall,
                color = com.example.runtracker.ui.theme.RtColors.TextPrimary,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .background(com.example.runtracker.ui.theme.RtColors.Card.copy(alpha = 0.9f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        Text(
            text = style.attribution,
            style = MaterialTheme.typography.labelSmall,
            color = com.example.runtracker.ui.theme.RtColors.TextMuted,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp + insetBottom)
                .background(com.example.runtracker.ui.theme.RtColors.Background.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}
