package com.example.runtracker.ui.screens

import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.runtracker.core.GpsLevel
import com.example.runtracker.core.RunState
import com.example.runtracker.core.distanceUnit
import com.example.runtracker.core.distanceValue
import com.example.runtracker.core.elevationUnit
import com.example.runtracker.core.formatDuration
import com.example.runtracker.core.formatElevation
import com.example.runtracker.core.formatPace
import com.example.runtracker.core.formatSpeed
import com.example.runtracker.core.gpsLabel
import com.example.runtracker.core.gpsLevel
import com.example.runtracker.core.isTinyRun
import com.example.runtracker.core.paceUnit
import com.example.runtracker.core.speedUnit
import com.example.runtracker.tracking.GpsHub
import com.example.runtracker.tracking.LocationFeed
import com.example.runtracker.tracking.RunHub
import com.example.runtracker.tracking.RunService
import com.example.runtracker.ui.AppVm
import com.example.runtracker.ui.Fmt
import com.example.runtracker.ui.Perms
import com.example.runtracker.ui.Precision
import com.example.runtracker.ui.components.EmptyState
import com.example.runtracker.ui.components.GhostButton
import com.example.runtracker.ui.components.Pill
import com.example.runtracker.ui.components.PrimaryButton
import com.example.runtracker.ui.components.RtCard
import com.example.runtracker.ui.components.StatBlock
import com.example.runtracker.ui.map.OfflineSaveButton
import com.example.runtracker.ui.map.RunMap
import com.example.runtracker.ui.map.RunMapHandle
import com.example.runtracker.ui.map.toGeo
import com.example.runtracker.ui.theme.LocalAccent
import com.example.runtracker.ui.theme.RtColors
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.example.runtracker.core.MapPoint
import com.example.runtracker.core.bubbleMinutes
import com.example.runtracker.core.estimatedTimeSec
import com.example.runtracker.core.historyPaceSecPerKm
import com.example.runtracker.core.planPaceSec
import com.example.runtracker.core.remainingAlongRouteM
import com.example.runtracker.net.RoutePlanner
import com.example.runtracker.ui.map.MapStyleButton

/** How far the bottom sheet sits above the map's bottom edge, clear of the stats card. */
private val SHEET_LIFT = 40.dp

@Composable
fun RunScreen(vm: AppVm, onOpenRun: (Long) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val settings by vm.settings.collectAsStateWithLifecycle()
    val hub by vm.hub.collectAsStateWithLifecycle()
    val unfinished by vm.unfinished.collectAsStateWithLifecycle()
    val runs by vm.runs.collectAsStateWithLifecycle()
    val routePlan by RoutePlanner.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val doneRuns = runs.filter { it.status == "DONE" }
    // Average pace from past runs drives the time estimate; null means there is no usable history yet.
    val historyPace = historyPaceSecPerKm(doneRuns.map { it.distanceM }, doneRuns.map { it.durationMs })
    val fix by GpsHub.fix.collectAsStateWithLifecycle()
    val accent = LocalAccent.current
    val imperial = settings.imperial
    val handle = remember { RunMapHandle() }

    var locPerm by remember { mutableStateOf(Perms.precision(context)) }
    var locOn by remember { mutableStateOf(Perms.locationEnabled(context)) }
    var nowMs by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
    var resumed by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var wantStart by remember { mutableStateOf(false) }
    var follow by remember { mutableStateOf(true) }
    var mapStatus by remember { mutableStateOf<String?>(null) }
    var showDiscard by remember { mutableStateOf(false) }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE -> resumed = false
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // Keeps the clock for the GPS "last fix" age, and re-reads permission and the location switch every second.
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = SystemClock.elapsedRealtime()
            locPerm = Perms.precision(context)
            locOn = Perms.locationEnabled(context)
            delay(1_000)
        }
    }

    val state = hub.state
    val stats = hub.stats
    val active = state == RunState.RUNNING || state == RunState.PAUSED
    val route = hub.route

    // Before a run, the Run screen still shows where you are: a GPS feed runs while the screen is open.
    val previewOn = resumed && locPerm == Precision.PRECISE && !active
    LaunchedEffect(previewOn) {
        if (previewOn) {
            val feed = LocationFeed(context) { GpsHub.onRaw(it) }
            try {
                if (feed.start()) awaitCancellation()
            } finally {
                feed.stop()
            }
        }
    }

    // Asks for location. Precise is what the run needs; approximate is followed by a precise request.
    val preciseLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        locPerm = Perms.precision(context)
        locOn = Perms.locationEnabled(context)
        if (wantStart) {
            wantStart = false
            if (locPerm == Precision.PRECISE) RunService.send(context, RunService.ACTION_START)
        }
    }
    val runLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        locPerm = Perms.precision(context)
        locOn = Perms.locationEnabled(context)
        if (wantStart && locPerm == Precision.APPROXIMATE) {
            preciseLauncher.launch(Perms.preciseRequest())
        } else {
            if (wantStart && locPerm == Precision.PRECISE) RunService.send(context, RunService.ACTION_START)
            wantStart = false
        }
    }

    fun startRun() {
        if (locPerm == Precision.PRECISE) {
            RunService.send(context, RunService.ACTION_START)
        } else {
            wantStart = true
            if (locPerm == Precision.APPROXIMATE) {
                preciseLauncher.launch(Perms.preciseRequest())
            } else {
                runLauncher.launch(Perms.runRequest())
            }
        }
    }

    // A very short run asks Save or Discard. The run is paused while the question is open.
    fun requestStop() {
        val s = stats
        if (isTinyRun(s?.distanceM ?: 0.0, s?.durationMs ?: 0L, route.size)) {
            if (state == RunState.RUNNING) RunService.send(context, RunService.ACTION_PAUSE)
            showDiscard = true
        } else {
            RunService.send(context, RunService.ACTION_STOP)
        }
    }

    DisposableEffect(active, settings.keepScreenOn) {
        view.keepScreenOn = active && settings.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(hub.message) {
        if (hub.message != null) {
            delay(4_000)
            RunHub.clearMessage()
        }
    }

    val statusText = when {
        state == RunState.RUNNING && stats?.autoPaused == true -> "Auto-paused"
        state == RunState.RUNNING -> "Recording"
        state == RunState.PAUSED -> "Paused"
        hub.lastFinishedId != null && state == RunState.FINISHED -> "Run saved"
        else -> "Ready"
    }

    // GPS chip: what the phone is doing about location, with one button when the member can fix it.
    val fixAge = fix?.let { nowMs - it.atMs }
    val level = gpsLevel(fix?.accuracyM, fixAge)
    val gpsText = when {
        locPerm == Precision.NONE -> "Permission needed"
        locPerm == Precision.APPROXIMATE -> "Permission needed"
        !locOn -> "Location off — turn on location"
        else -> gpsLabel(level, fix?.accuracyM)
    }
    val gpsColor: Color = when {
        locPerm != Precision.PRECISE || !locOn -> RtColors.Pink
        level == GpsLevel.READY -> accent
        level == GpsLevel.WEAK -> RtColors.Amber
        else -> RtColors.TextMuted
    }
    val gpsButton: String? = when {
        locPerm == Precision.NONE -> "Grant"
        locPerm == Precision.APPROXIMATE -> "Allow precise"
        !locOn -> "Open settings"
        else -> null
    }

    val fixPt = fix?.let { MapPoint(it.lat, it.lon) }
    val planned = routePlan.planned
    val pace = planPaceSec(routePlan.walk, routePlan.paceOverrideSecPerKm, historyPace)
    var sheetExpanded by remember { mutableStateOf(false) }
    val sheetHeight = if (sheetExpanded) ROUTE_SHEET_EXPANDED else ROUTE_SHEET_COLLAPSED
    val leftToGo: String? = if (active && planned != null && fixPt != null && planned.points.size >= 2) {
        "${Fmt.number(distanceValue(remainingAlongRouteM(planned.points, fixPt), imperial), 2)} ${distanceUnit(imperial)}"
    } else {
        null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RtColors.Background)
            .verticalScroll(rememberScrollState()),
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(if (planned != null) 640.dp else 440.dp)) {
            RunMap(
                route = route.toGeo(),
                current = fixPt ?: stats?.livePosition?.let { MapPoint(it.first, it.second) },
                accuracyM = fix?.accuracyM,
                finished = state == RunState.FINISHED,
                follow = follow,
                style = settings.style,
                accent = accent,
                fitRoute = false,
                handle = handle,
                modifier = Modifier.fillMaxSize(),
                onUserPan = { follow = false },
                routes = planned?.routes?.map { it.points } ?: emptyList(),
                selectedRoute = planned?.selected ?: 0,
                routeLabels = planned?.routes?.map { bubbleMinutes(estimatedTimeSec(it.distanceM, pace)) } ?: emptyList(),
                stops = planned?.stops?.map { it.point } ?: emptyList(),
                dashed = planned?.routed == false,
                destination = planned?.destination,
                insetTop = if (planned != null) 230.dp else 200.dp,
                insetBottom = if (planned != null) sheetHeight + SHEET_LIFT else 0.dp,
                onSelectRoute = { RoutePlanner.selectRoute(it) },
                onTapMap = { p -> scope.launch { RoutePlanner.mapPress(fixPt, p, tap = true) } },
                onLongPress = { p -> scope.launch { RoutePlanner.mapPress(fixPt, p, tap = false) } },
            )
            Column(
                modifier = Modifier
                    .padding(start = 16.dp, top = 12.dp, end = 16.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Pill(text = statusText, color = accent)
                    FilterChip(
                        selected = follow,
                        onClick = { follow = !follow },
                        label = { Text("Follow") },
                        leadingIcon = { Icon(Icons.Filled.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(text = gpsText, color = gpsColor)
                    gpsButton?.let { label ->
                        TextButton(onClick = {
                            when {
                                locPerm == Precision.NONE -> runLauncher.launch(Perms.runRequest())
                                locPerm == Precision.APPROXIMATE -> preciseLauncher.launch(Perms.preciseRequest())
                                else -> context.startActivity(Perms.locationSettings())
                            }
                        }) { Text(label, color = RtColors.TextPrimary) }
                    }
                }
                DirectionsCard(fix = fixPt)
            }
            val buttonsLift = if (planned != null) sheetHeight + SHEET_LIFT + 8.dp else 52.dp
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = buttonsLift),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SmallFloatingActionButton(
                    onClick = { handle.zoomIn() },
                    shape = CircleShape,
                    containerColor = RtColors.Card.copy(alpha = 0.92f),
                    contentColor = RtColors.TextPrimary,
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Zoom in")
                }
                SmallFloatingActionButton(
                    onClick = { handle.zoomOut() },
                    shape = CircleShape,
                    containerColor = RtColors.Card.copy(alpha = 0.92f),
                    contentColor = RtColors.TextPrimary,
                ) {
                    Icon(Icons.Filled.Remove, contentDescription = "Zoom out")
                }
                OfflineSaveButton(handle = handle, onStatus = { mapStatus = it })
            }
            MapStyleButton(
                current = settings.style,
                onPick = { v -> vm.updateSettings { it.copy(mapStyle = v.id) } },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, bottom = buttonsLift),
            )
            if (planned != null) {
                RouteSheet(
                    fix = fixPt,
                    historyPace = historyPace,
                    imperial = imperial,
                    expanded = sheetExpanded,
                    onExpandedChange = { sheetExpanded = it },
                    active = active,
                    leftToGo = leftToGo,
                    onStart = { startRun() },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = SHEET_LIFT),
                )
            }
        }

        // Stats card overlaps the bottom of the map, like the floating card in the reference.
        RtCard(
            raised = true,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .offset(y = (-40).dp),
        ) {
            Text(
                text = formatDuration(stats?.durationMs ?: 0L),
                style = MaterialTheme.typography.displaySmall,
                color = RtColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            if (active && route.isEmpty()) {
                Text(
                    text = "Acquiring GPS…",
                    color = RtColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StatBlock(
                    value = Fmt.number(distanceValue(stats?.distanceM ?: 0.0, imperial), 2),
                    unit = distanceUnit(imperial),
                    label = "Distance",
                    valueSize = 22,
                )
                StatBlock(
                    value = formatPace(stats?.avgPaceSecPerKm, imperial),
                    unit = paceUnit(imperial),
                    label = "Avg pace",
                    valueSize = 22,
                )
                StatBlock(
                    value = formatPace(stats?.currentPaceSecPerKm, imperial),
                    unit = paceUnit(imperial),
                    label = "Pace now",
                    valueSize = 22,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StatBlock(
                    value = formatSpeed(stats?.currentSpeedMps ?: 0.0, imperial),
                    unit = speedUnit(imperial),
                    label = "Speed",
                    valueSize = 18,
                )
                StatBlock(
                    value = formatElevation(stats?.elevationGainM ?: 0.0, imperial),
                    unit = elevationUnit(imperial),
                    label = "Climb",
                    valueSize = 18,
                )
                StatBlock(
                    value = "${(stats?.calories ?: 0.0).toInt()}",
                    unit = "kcal",
                    label = "Energy",
                    valueSize = 18,
                )
            }
        }

        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val message = hub.message
            if (message != null) {
                Pill(text = message, color = RtColors.Amber, modifier = Modifier.fillMaxWidth())
            }
            mapStatus?.let {
                Pill(text = it, color = RtColors.TextMuted, modifier = Modifier.fillMaxWidth())
            }

            if (locPerm != Precision.PRECISE && !active) {
                RtCard {
                    EmptyState(
                        icon = Icons.Filled.LocationOff,
                        title = "Precise location is needed",
                        body = "Allow location \"While using the app\" and \"Precise\" so the run can measure distance. If Android stopped asking, open the app settings.",
                        action = {
                            GhostButton(
                                text = "Open app settings",
                                onClick = { context.startActivity(Perms.appSettings(context)) },
                            )
                        },
                    )
                }
            }

            when {
                state == RunState.RUNNING -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PrimaryButton(
                        text = "Pause",
                        onClick = { RunService.send(context, RunService.ACTION_PAUSE) },
                        icon = Icons.Filled.Pause,
                        modifier = Modifier.weight(1f).height(56.dp),
                    )
                    GhostButton(
                        text = "Stop",
                        onClick = { requestStop() },
                        icon = Icons.Filled.Stop,
                        modifier = Modifier.weight(1f).height(56.dp),
                    )
                }
                state == RunState.PAUSED -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PrimaryButton(
                        text = "Resume",
                        onClick = { RunService.send(context, RunService.ACTION_RESUME) },
                        icon = Icons.Filled.PlayArrow,
                        modifier = Modifier.weight(1f).height(56.dp),
                    )
                    GhostButton(
                        text = "Finish",
                        onClick = { requestStop() },
                        icon = Icons.Filled.Stop,
                        modifier = Modifier.weight(1f).height(56.dp),
                    )
                }
                else -> {
                    val finishedId = hub.lastFinishedId
                    if (state == RunState.FINISHED && finishedId != null) {
                        RtCard {
                            Text(
                                text = "Run saved. ${Fmt.number(distanceValue(stats?.distanceM ?: 0.0, imperial), 2)} ${distanceUnit(imperial)} in ${formatDuration(stats?.durationMs ?: 0L)}",
                                style = MaterialTheme.typography.bodyLarge,
                                color = RtColors.TextPrimary,
                            )
                            Spacer(Modifier.height(10.dp))
                            GhostButton(text = "View run", onClick = { onOpenRun(finishedId) })
                        }
                    }
                    if (unfinished && state == RunState.IDLE) {
                        RtCard {
                            Text(
                                text = "A run did not finish last time. Recover it to keep the distance so far.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = RtColors.TextMuted,
                            )
                            Spacer(Modifier.height(10.dp))
                            GhostButton(
                                text = "Recover run",
                                onClick = {
                                    RunService.send(context, RunService.ACTION_RECOVER)
                                    vm.refreshUnfinished()
                                },
                                icon = Icons.Filled.Restore,
                            )
                        }
                    }
                    PrimaryButton(
                        text = "Start run",
                        onClick = { startRun() },
                        icon = Icons.Filled.PlayArrow,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text("Discard or save?") },
            text = { Text("This run is very short, so it may not be worth keeping. Save it, or discard it.") },
            confirmButton = {
                TextButton(onClick = {
                    showDiscard = false
                    RunService.send(context, RunService.ACTION_STOP)
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDiscard = false
                    RunService.send(context, RunService.ACTION_DISCARD)
                }) { Text("Discard", color = RtColors.Pink) }
            },
        )
    }
}
