package com.example.runtracker.ui.screens

import android.content.Intent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.runtracker.core.DEFAULT_PACE_SEC_PER_KM
import com.example.runtracker.core.MAX_STOPS
import com.example.runtracker.core.MapPoint
import com.example.runtracker.core.WALK_PACE_SEC_PER_KM
import com.example.runtracker.core.decodePlaces
import com.example.runtracker.core.distanceUnit
import com.example.runtracker.core.distanceValue
import com.example.runtracker.core.encodePlaces
import com.example.runtracker.core.estimatedTimeSec
import com.example.runtracker.core.formatDuration
import com.example.runtracker.core.formatPace
import com.example.runtracker.core.paceUnit
import com.example.runtracker.core.planPaceSec
import com.example.runtracker.core.routeShareText
import com.example.runtracker.data.RunDatabase
import com.example.runtracker.data.SavedRouteEntity
import com.example.runtracker.net.RoutePlanner
import com.example.runtracker.ui.Fmt
import com.example.runtracker.ui.theme.LocalAccent
import com.example.runtracker.ui.theme.RtColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Height of the route sheet when collapsed and when expanded. The map keeps clear of it. */
val ROUTE_SHEET_COLLAPSED: Dp = 196.dp
val ROUTE_SHEET_EXPANDED: Dp = 340.dp

/** Start pill colour from the spec. */
private val NEON_GREEN = Color(0xFF39FF14)

/** Route cyan, the same as the selected line on the map. */
private val ROUTE_CYAN = Color(0xFF22D3EE)

/** Pace presets in seconds per km for the options row. */
private val PACE_PRESETS = listOf(300.0, 360.0, 420.0, 480.0, 600.0)

/**
 * The draggable bottom sheet for a planned route. Collapsed it shows the title, distance and time,
 * the Run and Walk modes and the action pills. Expanded it also shows the stops and pace options.
 */
@Composable
fun RouteSheet(
    fix: MapPoint?,
    historyPace: Double?,
    imperial: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    active: Boolean,
    leftToGo: String?,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val plan by RoutePlanner.state.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val accent = LocalAccent.current
    var showOptions by remember { mutableStateOf(false) }
    var showSave by remember { mutableStateOf(false) }
    var saveName by remember { mutableStateOf("") }
    val scroll = rememberScrollState()
    val height by animateDpAsState(
        targetValue = if (expanded) ROUTE_SHEET_EXPANDED else ROUTE_SHEET_COLLAPSED,
        label = "routeSheetHeight",
    )

    // All remember calls run above this line so the composable's hooks stay in the same order.
    val planned = plan.planned ?: return

    val destName = planned.to?.name
        ?: planned.loopKm?.let { "a loop of about ${it.toInt()} km" }
        ?: "your destination"
    val pace = planPaceSec(plan.walk, plan.paceOverrideSecPerKm, historyPace)
    val distLabel = "${Fmt.number(distanceValue(planned.distanceM, imperial), 2)} ${distanceUnit(imperial)}"
    val timeLabel = formatDuration((estimatedTimeSec(planned.distanceM, pace) * 1000).toLong())
    val paceNote = when {
        plan.walk ->
            "Time uses the walking pace of ${formatPace(WALK_PACE_SEC_PER_KM, imperial)}${paceUnit(imperial)}."
        plan.paceOverrideSecPerKm != null ->
            "Time uses your chosen pace of ${formatPace(plan.paceOverrideSecPerKm, imperial)}${paceUnit(imperial)}."
        historyPace != null ->
            "Time is based on your average pace of ${formatPace(historyPace, imperial)}${paceUnit(imperial)}."
        else ->
            "Time uses ${formatPace(DEFAULT_PACE_SEC_PER_KM, imperial)}${paceUnit(imperial)}, since there is no run history yet."
    }

    fun share() {
        val startPt = planned.from?.point ?: fix
        val endPt = planned.destination ?: planned.points.lastOrNull()
        val text = if (startPt != null && endPt != null) {
            routeShareText(destName, distLabel, timeLabel, startPt, endPt)
        } else {
            "Run to $destName: $distLabel, about $timeLabel."
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Share route"))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .background(RtColors.Card)
            .navigationBarsPadding(),
    ) {
        // Drag handle. Dragging up opens the sheet, dragging down closes it; a tap toggles it.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clickable { onExpandedChange(!expanded) }
                .pointerInput(Unit) {
                    var drag = 0f
                    detectVerticalDragGestures(
                        onDragStart = { drag = 0f },
                        onDragCancel = { drag = 0f },
                        onDragEnd = {
                            if (drag < -24f) onExpandedChange(true)
                            else if (drag > 24f) onExpandedChange(false)
                        },
                        onVerticalDrag = { change, amount ->
                            change.consume()
                            drag += amount
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 40.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(RtColors.TextMuted.copy(alpha = 0.6f)),
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (plan.walk) "Walk" else "Run",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = RtColors.TextPrimary,
                    )
                    Text(
                        text = "$distLabel · $timeLabel",
                        style = MaterialTheme.typography.bodyMedium,
                        color = RtColors.TextMuted,
                    )
                }
                IconButton(onClick = {
                    onExpandedChange(true)
                    showOptions = !showOptions
                }) {
                    Icon(
                        Icons.Filled.Tune,
                        contentDescription = "Pace options",
                        tint = if (showOptions) ROUTE_CYAN else RtColors.TextPrimary,
                    )
                }
                IconButton(onClick = { share() }) {
                    Icon(Icons.Filled.Share, contentDescription = "Share route", tint = RtColors.TextPrimary)
                }
                IconButton(onClick = { RoutePlanner.clear() }) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear route", tint = RtColors.TextPrimary)
                }
            }

            if (active && leftToGo != null) {
                Text(
                    text = "Left to go: $leftToGo",
                    style = MaterialTheme.typography.titleSmall,
                    color = accent,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OptionChip("Run", selected = !plan.walk) { RoutePlanner.setWalk(false) }
                OptionChip("Walk", selected = plan.walk) { RoutePlanner.setWalk(true) }
            }

            if (expanded && showOptions) {
                Text(
                    text = "Pace for the time estimate",
                    style = MaterialTheme.typography.labelSmall,
                    color = RtColors.TextMuted,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Row(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OptionChip("Auto", selected = plan.paceOverrideSecPerKm == null) {
                        RoutePlanner.setPaceOverride(null)
                    }
                    PACE_PRESETS.forEach { v ->
                        OptionChip(
                            label = "${formatPace(v, imperial)}${paceUnit(imperial)}",
                            selected = plan.paceOverrideSecPerKm == v,
                        ) { RoutePlanner.setPaceOverride(v) }
                    }
                }
            }

            if (expanded) {
                if (planned.stops.isNotEmpty()) {
                    Text(
                        text = "Stops",
                        style = MaterialTheme.typography.labelSmall,
                        color = RtColors.TextMuted,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                    planned.stops.forEachIndexed { i, stop ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${i + 1}. ${stop.name}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = RtColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { scope.launch { RoutePlanner.removeStop(fix, i) } }) {
                                Icon(Icons.Filled.Close, contentDescription = "Remove stop", tint = RtColors.TextMuted)
                            }
                        }
                    }
                }
                Text(
                    text = paceNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = RtColors.TextMuted,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            if (plan.addingStops) {
                Text(
                    text = "Tap the map to add a stop (up to $MAX_STOPS).",
                    style = MaterialTheme.typography.bodySmall,
                    color = accent,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!active) {
                    SheetPill(
                        label = "Start",
                        fill = NEON_GREEN,
                        textColor = Color.Black,
                        modifier = Modifier.weight(1f),
                        enabled = planned.points.size >= 2,
                    ) { onStart() }
                }
                SheetPill(
                    label = if (plan.addingStops) "Done" else "Add stops",
                    fill = RtColors.CardRaised,
                    textColor = RtColors.TextPrimary,
                    modifier = Modifier.weight(1f),
                    enabled = planned.to != null,
                ) { RoutePlanner.setAddingStops(!plan.addingStops) }
                SheetPill(
                    label = "Share",
                    fill = RtColors.CardRaised,
                    textColor = RtColors.TextPrimary,
                    modifier = Modifier.weight(1f),
                ) { share() }
                SheetPill(
                    label = "Save",
                    fill = RtColors.CardRaised,
                    textColor = RtColors.TextPrimary,
                    modifier = Modifier.weight(1f),
                    enabled = planned.to != null,
                ) {
                    saveName = destName
                    showSave = true
                }
            }
        }
    }

    if (showSave) {
        AlertDialog(
            onDismissRequest = { showSave = false },
            title = { Text("Save this route") },
            text = {
                OutlinedTextField(
                    value = saveName,
                    onValueChange = { saveName = it },
                    singleLine = true,
                    label = { Text("Name") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val places = RoutePlanner.savedPlaces(fix)
                    val name = saveName.trim().ifEmpty { destName }
                    if (places != null) {
                        scope.launch(Dispatchers.IO) {
                            RunDatabase.get(context).savedRouteDao().insert(
                                SavedRouteEntity(
                                    name = name,
                                    createdMs = System.currentTimeMillis(),
                                    places = encodePlaces(places),
                                ),
                            )
                        }
                    }
                    showSave = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSave = false }) { Text("Cancel") } },
        )
    }
}

/** Saved routes list from the three-dot menu. Tapping a row loads it; the X deletes it. */
@Composable
fun SavedRoutesDialog(fix: MapPoint?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember(context) { RunDatabase.get(context).savedRouteDao() }
    val flow = remember(dao) { dao.observeAll() }
    val routes by flow.collectAsState(initial = emptyList())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Saved routes") },
        text = {
            if (routes.isEmpty()) {
                Text(
                    text = "No saved routes yet. Plan a route, then tap Save.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = RtColors.TextMuted,
                )
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    routes.forEach { route ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = route.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = RtColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        scope.launch {
                                            RoutePlanner.planSaved(fix, decodePlaces(route.places))
                                            onDismiss()
                                        }
                                    }
                                    .padding(vertical = 12.dp),
                            )
                            IconButton(onClick = {
                                scope.launch(Dispatchers.IO) { dao.deleteById(route.id) }
                            }) {
                                Icon(Icons.Filled.Close, contentDescription = "Delete saved route", tint = RtColors.TextMuted)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun OptionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) ROUTE_CYAN.copy(alpha = 0.2f) else RtColors.CardRaised)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) ROUTE_CYAN else RtColors.TextPrimary,
        )
    }
}

@Composable
private fun SheetPill(
    label: String,
    fill: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(50))
            .background(if (enabled) fill else RtColors.CardRaised)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) textColor else RtColors.TextMuted,
            maxLines = 1,
        )
    }
}
