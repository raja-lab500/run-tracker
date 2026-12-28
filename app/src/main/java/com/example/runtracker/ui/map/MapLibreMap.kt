package com.example.runtracker.ui.map

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.runtracker.core.ACCURACY_MAX_SHOWN_M
import com.example.runtracker.core.EMPTY_FEATURES
import com.example.runtracker.core.MAX_OFFLINE_AREAS
import com.example.runtracker.core.MAX_OFFLINE_TILES
import com.example.runtracker.core.MapDiagnostics
import com.example.runtracker.core.MapPoint
import com.example.runtracker.core.OFFLINE_MAX_ZOOM
import com.example.runtracker.core.clampLat
import com.example.runtracker.core.circlePolygon
import com.example.runtracker.core.lineJson
import com.example.runtracker.core.normaliseLon
import com.example.runtracker.core.offlineZoomRange
import com.example.runtracker.core.pointJson
import com.example.runtracker.core.polygonJson
import com.example.runtracker.core.tilesInRange
import com.example.runtracker.core.RoutePoint
import com.example.runtracker.ui.components.GhostButton
import com.example.runtracker.ui.theme.RtColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.OnMapReadyCallback
import org.maplibre.android.maps.Style
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.fillOutlineColor
import org.maplibre.android.style.layers.PropertyFactory.lineBlur
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.absoluteValue

/** Dark basemap from OpenFreeMap. No API key needed. */
const val STYLE_DARK = "https://tiles.openfreemap.org/styles/dark"

/** Light basemap from OpenFreeMap, used when the dark map setting is off. */
const val STYLE_LIGHT = "https://tiles.openfreemap.org/styles/positron"

/** Credit shown on the MapLibre map. Replaces the MapLibre logo and attribution button. */
const val MAPLIBRE_ATTRIBUTION = "© OpenFreeMap © OpenMapTiles © OpenStreetMap contributors"

private const val SRC_ROUTE = "run-route"
private const val SRC_ACCURACY = "run-accuracy"
private const val SRC_PIN = "run-pin"
private const val SRC_START = "run-start"
private const val SRC_FINISH = "run-finish"
private const val LAYER_ACCURACY = "run-accuracy-fill"
private const val LAYER_GLOW = "run-route-glow"
private const val LAYER_CORE = "run-route-core"
private const val LAYER_START = "run-start-dot"
private const val LAYER_FINISH = "run-finish-dot"
private const val LAYER_PULSE = "run-pin-pulse"
private const val LAYER_DOT = "run-pin-dot"


/** What the map should show. Kept so it can be drawn again after the style is reloaded. */
private class MapData(
    val route: List<MapPoint>,
    val current: MapPoint?,
    val accuracyM: Float?,
    val finished: Boolean,
    val accent: Int,
)

/**
 * Holds the MapLibre view and everything drawn on it. Created once per screen with remember,
 * then passed to [RunMap] and [OfflineSaveButton].
 */
class MapLibreHandle {
    var mapView: MapView? = null
    private var map: MapLibreMap? = null
    private var style: Style? = null
    private var data: MapData? = null
    private var wantedStyle: String = STYLE_DARK
    private var loadedStyle: String? = null
    private var started = false
    private var resumed = false

    /** True once the first position has been centred. */
    var centred = false

    /** Called when the member drags the map, so the screen can stop following. */
    var onPan: () -> Unit = {}

    /** Goes up each time a style finishes loading, so camera effects can run again. */
    var styleVersion by mutableIntStateOf(0)

    /** The basemap currently on screen. Offline areas are saved for this style. */
    val currentStyleUrl: String get() = loadedStyle ?: wantedStyle

    // Lifecycle: the MapView must receive start, resume, pause, stop and destroy in order.

    fun start() {
        val mv = mapView ?: return
        if (!started) { mv.onStart(); started = true }
    }

    fun resume() {
        val mv = mapView ?: return
        if (!resumed) { mv.onResume(); resumed = true }
    }

    fun pause() {
        val mv = mapView ?: return
        if (resumed) { mv.onPause(); resumed = false }
    }

    fun stop() {
        val mv = mapView ?: return
        if (started) { mv.onStop(); started = false }
    }

    fun release() {
        mapView?.let { mv ->
            if (resumed) mv.onPause()
            if (started) mv.onStop()
            mv.onDestroy()
        }
        resumed = false
        started = false
        mapView = null
        map = null
        style = null
        loadedStyle = null
    }

    // Map setup.

    internal fun onMapReady(m: MapLibreMap) {
        map = m
        m.uiSettings.setLogoEnabled(false)
        m.uiSettings.setAttributionEnabled(false)
        m.addOnCameraMoveStartedListener { reason ->
            if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) onPan()
        }
        if (!centred) {
            // London until the first fix arrives.
            m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(51.5072, -0.1276), 16.0))
        }
        loadStyle(wantedStyle)
    }

    /** Switches basemap. Does nothing when that style is already on screen. */
    fun useStyle(url: String) {
        wantedStyle = url
        loadStyle(url)
    }

    private fun loadStyle(url: String) {
        val m = map ?: return
        if (url == loadedStyle) return
        loadedStyle = url
        style = null
        m.setStyle(url) { s ->
            style = s
            addLayers(s)
            styleVersion++
            data?.let { applyData(it) }
        }
    }

    private fun addLayers(s: Style) {
        listOf(SRC_ROUTE, SRC_ACCURACY, SRC_PIN, SRC_START, SRC_FINISH).forEach { id ->
            s.addSource(GeoJsonSource(id, EMPTY_FEATURES))
        }
        // Drawn bottom to top: accuracy circle, route glow, route core, endpoints, pin.
        s.addLayer(FillLayer(LAYER_ACCURACY, SRC_ACCURACY).withProperties(fillOpacity(0.18f)))
        s.addLayer(
            LineLayer(LAYER_GLOW, SRC_ROUTE).withProperties(
                lineWidth(12f), lineBlur(6f), lineOpacity(0.55f),
                lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        s.addLayer(
            LineLayer(LAYER_CORE, SRC_ROUTE).withProperties(
                lineWidth(3.5f), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        s.addLayer(
            CircleLayer(LAYER_START, SRC_START).withProperties(
                circleRadius(6f), circleColor(Color.White.toArgb()), circleStrokeWidth(2f),
            ),
        )
        s.addLayer(
            CircleLayer(LAYER_FINISH, SRC_FINISH).withProperties(
                circleRadius(6f), circleColor(RtColors.Pink.toArgb()), circleStrokeWidth(2f),
                circleStrokeColor(Color.White.toArgb()),
            ),
        )
        s.addLayer(CircleLayer(LAYER_PULSE, SRC_PIN).withProperties(circleRadius(6f), circleOpacity(0f)))
        s.addLayer(
            CircleLayer(LAYER_DOT, SRC_PIN).withProperties(
                circleRadius(7f), circleStrokeWidth(2.5f), circleStrokeColor(Color.White.toArgb()),
            ),
        )
    }

    // Drawing.

    /** Stores what to show and draws it now, or when the style is ready. */
    fun publish(route: List<MapPoint>, current: MapPoint?, accuracyM: Float?, finished: Boolean, accent: Int) {
        val d = MapData(route, current, accuracyM, finished, accent)
        data = d
        applyData(d)
    }

    private fun applyData(d: MapData) {
        val s = style ?: return
        val glow = d.accent
        val core = lerp(Color(d.accent), Color.White, 0.45f).toArgb()

        s.getSourceAs<GeoJsonSource>(SRC_ROUTE)?.setGeoJson(lineJson(d.route))
        s.getSourceAs<GeoJsonSource>(SRC_ACCURACY)?.setGeoJson(accuracyJson(d))
        s.getSourceAs<GeoJsonSource>(SRC_PIN)?.setGeoJson(if (d.finished) EMPTY_FEATURES else pointJson(d.current))
        s.getSourceAs<GeoJsonSource>(SRC_START)?.setGeoJson(pointJson(d.route.firstOrNull()))
        s.getSourceAs<GeoJsonSource>(SRC_FINISH)?.setGeoJson(
            if (d.finished) pointJson(d.route.lastOrNull()) else EMPTY_FEATURES,
        )

        s.getLayerAs<LineLayer>(LAYER_GLOW)?.setProperties(lineColor(glow))
        s.getLayerAs<LineLayer>(LAYER_CORE)?.setProperties(lineColor(core))
        s.getLayerAs<FillLayer>(LAYER_ACCURACY)?.setProperties(fillColor(glow), fillOutlineColor(glow))
        s.getLayerAs<CircleLayer>(LAYER_PULSE)?.setProperties(circleColor(glow))
        s.getLayerAs<CircleLayer>(LAYER_DOT)?.setProperties(circleColor(glow))
        s.getLayerAs<CircleLayer>(LAYER_START)?.setProperties(circleStrokeColor(glow))
    }

    private fun accuracyJson(d: MapData): String {
        val c = d.current ?: return EMPTY_FEATURES
        val r = d.accuracyM ?: return EMPTY_FEATURES
        if (d.finished || !r.isFinite() || r <= 0f || r > ACCURACY_MAX_SHOWN_M) return EMPTY_FEATURES
        return polygonJson(circlePolygon(c, r.toDouble()))
    }

    /** Pulse ring for the live position. Called every frame from the screen. */
    fun pulse(p: Float) {
        val s = style ?: return
        s.getLayerAs<CircleLayer>(LAYER_PULSE)
            ?.setProperties(circleRadius(6f + 18f * p), circleOpacity(0.5f * (1f - p)))
    }

    // Camera.

    /** Centres on the first fix at street level, then follows while [follow] is on. */
    fun moveToFix(p: MapPoint, follow: Boolean) {
        val m = map ?: return
        val ll = LatLng(p.lat, p.lon)
        if (!centred) {
            centred = true
            m.moveCamera(CameraUpdateFactory.newLatLngZoom(ll, 17.0))
        } else if (follow) {
            m.animateCamera(CameraUpdateFactory.newLatLng(ll))
        }
    }

    /** Fits the whole route in view once the map has a size. */
    fun fitRoute(route: List<MapPoint>) {
        val m = map ?: return
        val mv = mapView ?: return
        if (route.size < 2) return
        val bounds = LatLngBounds.Builder().includes(route.map { LatLng(it.lat, it.lon) }).build()
        mv.post { m.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, 96)) }
    }
}

/**
 * Live or recorded route map on the OpenFreeMap basemap. Centres on the first GPS fix at zoom 17,
 * then follows the position while [follow] is on. A finger drag calls [onUserPan] so the
 * screen can turn follow off. [fitRoute] fits the whole route into view.
 */
@Composable
fun MapLibreRunMap(
    route: List<MapPoint>,
    current: MapPoint?,
    accuracyM: Float?,
    finished: Boolean,
    follow: Boolean,
    darkMap: Boolean,
    accent: Color,
    fitRoute: Boolean,
    handle: MapLibreHandle,
    modifier: Modifier = Modifier,
    onUserPan: () -> Unit = {},
    onFailed: (Throwable) -> Unit = {},
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val transition = rememberInfiniteTransition(label = "marker")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse",
    )
    val accentArgb = accent.toArgb()
    handle.onPan = onUserPan
    var failure by remember { mutableStateOf<Throwable?>(null) }
    val mapFailed = failure != null
    LaunchedEffect(failure) { failure?.let(onFailed) }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> handle.start()
                Lifecycle.Event.ON_RESUME -> handle.resume()
                Lifecycle.Event.ON_PAUSE -> handle.pause()
                Lifecycle.Event.ON_STOP -> handle.stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            handle.release()
        }
    }

    Box(modifier = modifier) {
        if (mapFailed) {
            Box(
                modifier = Modifier.fillMaxSize().background(RtColors.Background),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(16.dp),
                ) {
                    Text(
                        text = "Map unavailable",
                        style = MaterialTheme.typography.bodyMedium,
                        color = RtColors.TextMuted,
                    )
                    MapDiagnostics.current()?.let { reason ->
                        Text(
                            text = reason.take(600),
                            style = MaterialTheme.typography.labelSmall,
                            color = RtColors.TextMuted,
                        )
                    }
                }
            }
        } else {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    try {
                        MapView(ctx).also { mv ->
                            mv.onCreate(null)
                            handle.mapView = mv
                            // The view may be created after the lifecycle has already started or resumed.
                            val state = lifecycle.currentState
                            if (state.isAtLeast(Lifecycle.State.STARTED)) handle.start()
                            if (state.isAtLeast(Lifecycle.State.RESUMED)) handle.resume()
                            handle.useStyle(if (darkMap) STYLE_DARK else STYLE_LIGHT)
                            mv.getMapAsync(OnMapReadyCallback { map -> handle.onMapReady(map) })
                        }
                    } catch (error: Throwable) {
                        // The map is optional: record the real reason and show a placeholder so the rest of the screen keeps working.
                        MapDiagnostics.record("maplibre-view", error)
                        handle.mapView = null
                        failure = error
                        android.view.View(ctx)
                    }
                },
                update = { handle.pulse(pulse) },
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 8.dp, bottom = 8.dp)
                .background(RtColors.Background.copy(alpha = 0.7f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Text(
                text = MAPLIBRE_ATTRIBUTION,
                style = MaterialTheme.typography.labelSmall,
                color = RtColors.TextMuted,
            )
        }
    }

    LaunchedEffect(darkMap) {
        handle.useStyle(if (darkMap) STYLE_DARK else STYLE_LIGHT)
    }
    LaunchedEffect(route, current, accuracyM, finished, accentArgb) {
        handle.publish(route, current, accuracyM, finished, accentArgb)
    }
    LaunchedEffect(current, follow, handle.styleVersion) {
        current?.let { handle.moveToFix(it, follow) }
    }
    LaunchedEffect(fitRoute, route.size, handle.styleVersion) {
        if (fitRoute) handle.fitRoute(route)
    }
}

