package com.example.runtracker.ui.screens

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.runtracker.core.SplitInfo
import com.example.runtracker.core.RoutePoint
import com.example.runtracker.core.distanceUnit
import com.example.runtracker.core.distanceValue
import com.example.runtracker.core.elevationUnit
import com.example.runtracker.core.formatDuration
import com.example.runtracker.core.formatElevation
import com.example.runtracker.core.formatPace
import com.example.runtracker.core.formatSpeed
import com.example.runtracker.core.paceSecPerKm
import com.example.runtracker.core.paceUnit
import com.example.runtracker.core.speedUnit
import com.example.runtracker.core.splitsFromRoute
import com.example.runtracker.data.RunEntity
import com.example.runtracker.ui.AppVm
import com.example.runtracker.ui.Fmt
import com.example.runtracker.ui.components.EmptyState
import com.example.runtracker.ui.components.GhostButton
import com.example.runtracker.ui.components.LoadingState
import com.example.runtracker.ui.components.Pill
import com.example.runtracker.ui.components.RtCard
import com.example.runtracker.ui.components.SectionLabel
import com.example.runtracker.ui.components.StatBlock
import com.example.runtracker.ui.map.MapStyleButton
import com.example.runtracker.ui.map.OfflineSaveButton
import com.example.runtracker.ui.map.RunMap
import com.example.runtracker.ui.map.RunMapHandle
import com.example.runtracker.ui.map.toGeo
import com.example.runtracker.ui.theme.LocalAccent
import com.example.runtracker.ui.theme.RtColors
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One saved run: map, stats, splits, pace chart, delete, share and GPX export. */
@Composable
fun RunDetailScreen(runId: Long, vm: AppVm, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val imperial = settings.imperial
    val accent = LocalAccent.current
    val handle = remember { RunMapHandle() }
    var confirmDelete by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    // (loaded, run). loaded turns true after the first database answer, so "not found" is not shown while loading.
    val loadedRun by produceState(initialValue = false to (null as RunEntity?), runId) {
        vm.repo.observeRun(runId).collect { value = true to it }
    }
    val route by produceState<List<RoutePoint>?>(initialValue = null, runId) {
        value = withContext(Dispatchers.IO) { vm.repo.route(runId) }
    }

    val run = loadedRun.second
    val points = route.orEmpty()
    val splits = remember(runId, points.size) { splitsFromRoute(points) }
    if (!loadedRun.first || route == null) {
        Column(Modifier.fillMaxSize()) {
            Header(onBack = onBack, onDelete = null)
            LoadingState()
        }
        return
    }
    if (run == null) {
        Column(Modifier.fillMaxSize()) {
            Header(onBack = onBack, onDelete = null)
            EmptyState(icon = Icons.Filled.Map, title = "Run not found", body = "It may have been deleted.")
        }
        return
    }

    val pace = paceSecPerKm(run.durationMs, run.distanceM)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(onBack = onBack, onDelete = { confirmDelete = true })
        Text(Fmt.runDate(run.startWallMs), color = RtColors.TextMuted, style = MaterialTheme.typography.labelLarge)

        Box(
            Modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(RtColors.Card),
        ) {
            if (points.size >= 2) {
                RunMap(
                    route = points.toGeo(),
                    current = null,
                    accuracyM = null,
                    finished = true,
                    follow = false,
                    style = settings.style,
                    accent = accent,
                    fitRoute = true,
                    handle = handle,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                EmptyState(
                    icon = Icons.Filled.Map,
                    title = "No route saved",
                    body = "This run has too few GPS points to draw a map.",
                )
            }
            MapStyleButton(
                current = settings.style,
                onPick = { v -> vm.updateSettings { it.copy(mapStyle = v.id) } },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, bottom = 12.dp),
            )
        }

        OfflineSaveButton(handle = handle, onStatus = { status = it })
        status?.let { Pill(it, RtColors.TextMuted) }

        RtCard {
            SectionLabel("Stats")
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                StatBlock(Fmt.number(distanceValue(run.distanceM, imperial), 2), distanceUnit(imperial), "Distance", Modifier.weight(1f))
                StatBlock(formatDuration(run.durationMs), "", "Duration", Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                StatBlock(formatPace(pace, imperial), paceUnit(imperial), "Avg pace", Modifier.weight(1f))
                StatBlock(formatSpeed(run.maxSpeedMps, imperial), speedUnit(imperial), "Top speed", Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                StatBlock(formatElevation(run.elevationGainM, imperial), elevationUnit(imperial), "Climb", Modifier.weight(1f))
                StatBlock(Fmt.number(run.calories, 0), "kcal", "Energy", Modifier.weight(1f))
            }
        }

        RtCard {
            SectionLabel("Splits")
            Spacer(Modifier.height(8.dp))
            if (splits.isEmpty()) {
                Text("No full kilometre yet.", color = RtColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
            } else {
                splits.forEach { s -> SplitRow(s, imperial) }
                Spacer(Modifier.height(12.dp))
                SectionLabel("Pace per km")
                Spacer(Modifier.height(8.dp))
                PaceChart(splits, accent)
            }
        }

        RtCard {
            SectionLabel("Share and export")
            Spacer(Modifier.height(10.dp))
            GhostButton(
                text = "Share summary",
                icon = Icons.Filled.Share,
                onClick = {
                    val text = "Run Tracker: ${Fmt.number(distanceValue(run.distanceM, imperial), 2)} " +
                        "${distanceUnit(imperial)} in ${formatDuration(run.durationMs)}, " +
                        "avg ${formatPace(pace, imperial)} ${paceUnit(imperial)}"
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share run"))
                },
            )
            Spacer(Modifier.height(8.dp))
            GhostButton(
                text = "Export GPX file",
                icon = Icons.Filled.Download,
                onClick = {
                    scope.launch {
                        val gpx = vm.repo.gpx(runId)
                        if (gpx == null) {
                            status = "Nothing to export"
                            return@launch
                        }
                        val uri = withContext(Dispatchers.IO) {
                            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                            val file = File(dir, "run-$runId.gpx")
                            file.writeText(gpx)
                            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                        }
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/gpx+xml"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            clipData = ClipData.newRawUri("", uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "Export GPX"))
                    }
                },
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this run?") },
            text = { Text("The route and stats are removed from this phone. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteRun(runId, onBack)
                }) { Text("Delete", color = RtColors.Pink) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun Header(onBack: () -> Unit, onDelete: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = RtColors.TextPrimary)
        }
        Text(
            "Run detail",
            color = RtColors.TextPrimary,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete run", tint = RtColors.Pink)
            }
        }
    }
}

@Composable
private fun SplitRow(s: SplitInfo, imperial: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "Kilometre ${s.km}, ${formatDuration(s.durationMs)}, " +
                    "${formatPace(s.paceSecPerKm, imperial)} ${paceUnit(imperial)}"
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Km ${s.km}", color = RtColors.TextMuted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(formatDuration(s.durationMs), color = RtColors.TextPrimary, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.width(16.dp))
        Text(
            formatPace(s.paceSecPerKm, imperial) + " " + paceUnit(imperial),
            color = RtColors.TextPrimary,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

/** Line chart of pace per kilometre. Faster kilometres sit higher on the chart. */
@Composable
private fun PaceChart(splits: List<SplitInfo>, accent: Color) {
    val values = splits.map { it.paceSecPerKm }
    val lo = values.minOrNull() ?: 0.0
    val hi = values.maxOrNull() ?: 0.0
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(140.dp)
            .semantics { contentDescription = "Pace chart for ${values.size} kilometres" },
    ) {
        val pad = 10.dp.toPx()
        val w = size.width - 2 * pad
        val h = size.height - 2 * pad
        val span = (hi - lo).coerceAtLeast(10.0)
        val pts = values.mapIndexed { i, v ->
            val x = if (values.size == 1) pad + w / 2 else pad + w * i / (values.size - 1)
            val y = pad + h * ((v - lo) / span).toFloat()
            Offset(x.toFloat(), y)
        }
        if (pts.size >= 2) {
            val path = Path()
            pts.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
            drawPath(path, accent, style = Stroke(width = 3.dp.toPx()))
        }
        pts.forEach { p -> drawCircle(accent, radius = 4.dp.toPx(), center = p) }
    }
}
