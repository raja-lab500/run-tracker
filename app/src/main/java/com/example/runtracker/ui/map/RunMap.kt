package com.example.runtracker.ui.map

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.runtracker.core.MAX_OFFLINE_AREAS
import com.example.runtracker.core.MAX_OFFLINE_TILES
import com.example.runtracker.core.MapDiagnostics
import com.example.runtracker.core.MapPoint
import com.example.runtracker.core.MapStyle
import com.example.runtracker.core.OFFLINE_MAX_ZOOM
import com.example.runtracker.core.RoutePoint
import com.example.runtracker.core.TILE_ATTRIBUTION
import com.example.runtracker.core.TileSourceSpec
import com.example.runtracker.core.TileSources
import com.example.runtracker.core.offlineZoomRange
import com.example.runtracker.core.tilesInRange
import com.example.runtracker.ui.components.GhostButton
import com.example.runtracker.ui.components.PrimaryButton
import com.example.runtracker.ui.theme.RtColors
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Set to true to try the MapLibre vector map first. It stays off by default, so the built-in
 * tile map (no native libraries) is what people see. If MapLibre fails, the tile map is used anyway.
 */
const val PREFER_MAPLIBRE = false

/** Credit line shown on the built-in map. */
const val MAP_ATTRIBUTION = TILE_ATTRIBUTION

/** Sent with every tile request, as the tile servers ask. */
const val MAP_USER_AGENT = "RunTrackerApp/1.4.0 (Android; contact: arpit.runtracker@example.com)"

/** Turns saved route points into map points. */
fun List<RoutePoint>.toGeo(): List<MapPoint> = map { MapPoint(it.lat, it.lon) }

/** The area to save for offline use: the box on screen and the zoom levels to fetch. */
data class OfflinePlan(
    val north: Double,
    val south: Double,
    val west: Double,
    val east: Double,
    val zoomMin: Int,
    val zoomMax: Int,
    val tiles: Long,
)

/**
 * Shared by the Run screen and the Run detail screen. Holds the built-in map camera, the
 * optional MapLibre view, and the map style the offline save should use.
 */
class RunMapHandle {
    internal val tiles = TileMapState()
    internal val maplibre = MapLibreHandle()

    /** The tile source the map is currently drawing. Offline saves use the same one. */
    internal var source: TileSourceSpec = TileSources.ESRI_DARK

    /** The area on screen, or null before the map has a size. */
    fun planOfflineArea(): OfflinePlan? {
        val b = tiles.visibleBounds() ?: return null
        val range = offlineZoomRange(tiles.zoom)
        val count = tilesInRange(b.north, b.south, b.west, b.east, range.first, range.last)
        return OfflinePlan(b.north, b.south, b.west, b.east, range.first, range.last, count)
    }

    /** Starts saving the planned area in the background. Returns false when another save is running. */
    fun saveOffline(context: Context, plan: OfflinePlan, onStatus: (String) -> Unit): Boolean {
        MapStorage.init(context.applicationContext)
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH))
        val started = OfflineDownloads.start(plan, source, "${source.label} $stamp")
        onStatus(
            if (started) "Saving this area in the background. You can keep using the app."
            else "Another save is still running. Wait for it to finish first.",
        )
        return started
    }

    fun release() {
        maplibre.release()
    }
}

/**
 * The map on the Run screen and the Run detail screen. Uses the built-in tile map unless
 * [PREFER_MAPLIBRE] is set. If the vector map fails, the built-in map is shown with a note.
 */
@Composable
fun RunMap(
    route: List<MapPoint>,
    current: MapPoint?,
    accuracyM: Float?,
    finished: Boolean,
    follow: Boolean,
    style: MapStyle,
    accent: Color,
    fitRoute: Boolean,
    handle: RunMapHandle,
    modifier: Modifier = Modifier,
    onUserPan: () -> Unit = {},
    routes: List<List<MapPoint>> = emptyList(),
    selectedRoute: Int = 0,
    routeLabels: List<String> = emptyList(),
    stops: List<MapPoint> = emptyList(),
    dashed: Boolean = false,
    destination: MapPoint? = null,
    insetTop: Dp = 0.dp,
    insetBottom: Dp = 0.dp,
    onSelectRoute: (Int) -> Unit = {},
    onTapMap: (MapPoint) -> Unit = {},
    onLongPress: (MapPoint) -> Unit = {},
) {
    handle.tiles.onPan = onUserPan
    handle.maplibre.onPan = onUserPan
    handle.source = style.chain.first()

    val tileMap: @Composable (Modifier) -> Unit = { m ->
        TileRunMap(
            route = route,
            current = current,
            accuracyM = accuracyM,
            finished = finished,
            follow = follow,
            style = style,
            accent = accent,
            fitRoute = fitRoute,
            state = handle.tiles,
            modifier = m,
            routes = routes,
            selectedRoute = selectedRoute,
            routeLabels = routeLabels,
            stops = stops,
            dashed = dashed,
            destination = destination,
            insetTop = insetTop,
            insetBottom = insetBottom,
            onSelectRoute = onSelectRoute,
            onTapMap = onTapMap,
            onLongPress = onLongPress,
        )
    }

    if (!PREFER_MAPLIBRE) {
        tileMap(modifier)
        return
    }

    var failed by remember { mutableStateOf(false) }
    if (failed) {
        Box(modifier = modifier) {
            tileMap(Modifier.fillMaxSize())
            Text(
                text = "Map unavailable, showing the built-in map instead",
                style = MaterialTheme.typography.labelSmall,
                color = RtColors.TextPrimary,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(10.dp)
                    .background(RtColors.Card.copy(alpha = 0.9f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    } else {
        MapLibreRunMap(
            route = route,
            current = current,
            accuracyM = accuracyM,
            finished = finished,
            follow = follow,
            darkMap = style.dark,
            accent = accent,
            fitRoute = fitRoute,
            handle = handle.maplibre,
            modifier = modifier,
            onUserPan = onUserPan,
            onFailed = { failed = true },
        )
    }
}

/** The "Offline maps" button, which opens the save and saved-areas dialog. */
@Composable
fun OfflineSaveButton(handle: RunMapHandle, onStatus: (String) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    GhostButton(
        text = "Offline maps",
        onClick = { open = true },
        modifier = modifier,
        icon = Icons.Filled.Download,
    )
    if (open) {
        OfflineDialog(handle = handle, onStatus = onStatus, onDismiss = { open = false })
    }
}

private fun percent(done: Long, total: Long): Int = if (total <= 0L) 0 else (done * 100 / total).toInt().coerceIn(0, 100)

private fun areaBounds(a: OfflineArea): String =
    "Lat %.3f to %.3f, lon %.3f to %.3f".format(Locale.ENGLISH, a.south, a.north, a.west, a.east)

private fun areaStatus(a: OfflineArea, progress: DownloadProgress?): String = when {
    progress != null && progress.areaId == a.id -> "Saving ${percent(progress.done, progress.total)}%"
    a.complete -> "Saved, works offline"
    a.failed > 0 -> "${a.failed} tiles could not be saved. Delete it and save again."
    else -> "Stopped at ${percent(a.done, a.total)}%. Delete it, then save again to finish."
}

@Composable
private fun OfflineDialog(handle: RunMapHandle, onStatus: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    remember { MapStorage.init(context.applicationContext) }
    val areas by OfflineAreaStore.areas.collectAsState()
    val progress by OfflineDownloads.progress.collectAsState()
    val diagnostics by MapDiagnostics.text.collectAsState()
    val plan = remember { handle.planOfflineArea() }
    val busy = progress != null
    val tooBig = plan != null && plan.tiles > MAX_OFFLINE_TILES
    val full = areas.size >= MAX_OFFLINE_AREAS
    val canSave = plan != null && plan.tiles > 0 && !tooBig && !full && !busy

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text("Offline maps") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "Save the area you are looking at, so the map still shows with no signal. " +
                        "Saves go up to zoom $OFFLINE_MAX_ZOOM and up to $MAX_OFFLINE_TILES map tiles.",
                    style = MaterialTheme.typography.bodySmall,
                    color = RtColors.TextMuted,
                )
                when {
                    plan == null -> Text(
                        text = "The map is not ready yet. Wait a second and open this again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = RtColors.Amber,
                    )
                    tooBig -> Text(
                        text = "This area is too big to save (${plan.tiles} tiles). Zoom in a little and try again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = RtColors.Amber,
                    )
                    full -> Text(
                        text = "You already have $MAX_OFFLINE_AREAS saved areas. Delete one to save another.",
                        style = MaterialTheme.typography.bodySmall,
                        color = RtColors.Amber,
                    )
                    plan.tiles == 0L -> Text(
                        text = "Nothing to save here. Move the map to an area with map on screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = RtColors.Amber,
                    )
                    else -> Text(
                        text = "This area: ${plan.tiles} map tiles.",
                        style = MaterialTheme.typography.bodySmall,
                        color = RtColors.TextPrimary,
                    )
                }
                if (busy && progress != null) {
                    val p = progress!!
                    LinearProgressIndicator(
                        progress = { if (p.total > 0L) p.done.toFloat() / p.total.toFloat() else 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "Saving ${p.done} of ${p.total} map tiles",
                        style = MaterialTheme.typography.bodySmall,
                        color = RtColors.TextMuted,
                    )
                    TextButton(onClick = { scope.launch { OfflineDownloads.cancelAndWait() } }) {
                        Text("Cancel save")
                    }
                } else {
                    PrimaryButton(
                        text = "Download this area",
                        onClick = {
                            val p = plan ?: return@PrimaryButton
                            handle.saveOffline(context, p, onStatus)
                        },
                        enabled = canSave,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Text(
                    text = "Saved areas",
                    style = MaterialTheme.typography.titleSmall,
                    color = RtColors.TextPrimary,
                )
                if (areas.isEmpty()) {
                    Text(
                        text = "No saved areas yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = RtColors.TextMuted,
                    )
                }
                areas.forEach { a ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(RtColors.CardRaised, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                    ) {
                        Text(text = a.name, style = MaterialTheme.typography.bodyMedium, color = RtColors.TextPrimary)
                        Text(text = areaBounds(a), style = MaterialTheme.typography.labelSmall, color = RtColors.TextMuted)
                        Text(
                            text = "${a.total} tiles, ${areaStatus(a, progress)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = RtColors.TextMuted,
                        )
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = {
                                scope.launch {
                                    if (progress?.areaId == a.id) OfflineDownloads.cancelAndWait()
                                    withContext(Dispatchers.IO) { OfflineAreaStore.delete(a) }
                                    onStatus("Saved area deleted.")
                                }
                            }) {
                                Text("Delete")
                            }
                        }
                    }
                }

                diagnostics?.let { report ->
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Map check",
                        style = MaterialTheme.typography.titleSmall,
                        color = RtColors.TextPrimary,
                    )
                    Text(
                        text = report,
                        style = MaterialTheme.typography.labelSmall,
                        color = RtColors.TextMuted,
                    )
                }
            }
        },
    )
}
