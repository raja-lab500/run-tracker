package com.example.runtracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.runtracker.core.MapPoint
import com.example.runtracker.core.Place
import com.example.runtracker.core.YOUR_LOCATION
import com.example.runtracker.net.RoutePlanner
import com.example.runtracker.ui.theme.LocalAccent
import com.example.runtracker.ui.theme.RtColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Loop lengths the member can pick, in km. */
val LOOP_CHOICES_KM = listOf(2, 3, 5, 10)

private val START_DOT = Color(0xFF3B82F6)
private val DEST_PIN = Color(0xFFFF5A5F)

/**
 * The directions card under the status pills. The start row shows "Your location" or the chosen
 * start; the destination field searches and shows suggestions below it. Swap and the three-dot
 * menu (Clear route, Choose on map, Saved routes, Loop) sit on the right.
 */
@Composable
fun DirectionsCard(fix: MapPoint?, modifier: Modifier = Modifier) {
    val plan by RoutePlanner.state.collectAsState()
    val planned = plan.planned
    val scope = rememberCoroutineScope()
    val accent = LocalAccent.current
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var startMode by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var showLoop by remember { mutableStateOf(false) }
    var showSaved by remember { mutableStateOf(false) }

    // Waits 400 ms after the last key press. The planner keeps to one lookup per second.
    LaunchedEffect(query, editing) {
        if (editing && query.trim().length >= 3) {
            delay(400)
            RoutePlanner.search(query)
        } else {
            RoutePlanner.clearResults()
        }
    }

    fun cancelEdit() {
        query = ""
        editing = false
        startMode = false
    }

    fun pick(place: Place) {
        val asStart = startMode
        val adding = plan.addingStops
        val hasEnd = planned?.to != null
        cancelEdit()
        scope.launch {
            when {
                asStart -> RoutePlanner.setStart(fix, place)
                adding && hasEnd -> RoutePlanner.addStop(fix, place)
                else -> RoutePlanner.setDestination(fix, place)
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(RtColors.Card.copy(alpha = 0.96f))
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            // Start row. Tapping it searches for a new start (needs a destination first).
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = planned?.to != null) {
                        startMode = true
                        editing = true
                        query = ""
                    }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                    Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(START_DOT))
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = planned?.from?.name ?: YOUR_LOCATION,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (startMode) accent else RtColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            // Destination row with the red pin and the search field.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Place,
                        contentDescription = null,
                        tint = DEST_PIN,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(
                    value = if (editing) query else planned?.to?.name.orEmpty(),
                    onValueChange = {
                        query = it
                        editing = true
                    },
                    singleLine = true,
                    label = { Text(if (startMode) "Search a start point" else "Where to?") },
                    modifier = Modifier.weight(1f),
                    trailingIcon = if (editing) {
                        {
                            IconButton(onClick = { cancelEdit() }) {
                                Icon(Icons.Filled.Close, contentDescription = "Cancel search")
                            }
                        }
                    } else {
                        null
                    },
                )
            }

            // Suggestions from the search, shown while the field is being edited.
            if (editing && plan.results.isNotEmpty()) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    plan.results.take(5).forEach { place ->
                        Text(
                            text = place.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = RtColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { pick(place) }
                                .padding(horizontal = 32.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            if (plan.searching) {
                Text(
                    text = "Searching...",
                    style = MaterialTheme.typography.labelSmall,
                    color = RtColors.TextMuted,
                    modifier = Modifier.padding(start = 32.dp, top = 2.dp),
                )
            }
            if (plan.busy) {
                Text(
                    text = "Finding a route...",
                    style = MaterialTheme.typography.labelSmall,
                    color = RtColors.TextMuted,
                    modifier = Modifier.padding(start = 32.dp, top = 2.dp),
                )
            }
            if (plan.pickingOnMap) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Tap the map to set the destination.",
                        style = MaterialTheme.typography.bodySmall,
                        color = accent,
                        modifier = Modifier.padding(start = 32.dp).weight(1f),
                    )
                    TextButton(onClick = { RoutePlanner.setPickingOnMap(false) }) {
                        Text("Cancel", color = RtColors.TextPrimary)
                    }
                }
            }
            if (plan.addingStops) {
                Text(
                    text = "Tap the map to add a stop.",
                    style = MaterialTheme.typography.bodySmall,
                    color = accent,
                    modifier = Modifier.padding(start = 32.dp, top = 2.dp),
                )
            }
            plan.message?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = RtColors.Amber,
                    modifier = Modifier.padding(start = 32.dp, top = 4.dp),
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(
                onClick = { scope.launch { RoutePlanner.swap(fix) } },
                enabled = planned?.to != null,
            ) {
                Icon(Icons.Filled.SwapVert, contentDescription = "Swap start and destination")
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Route options")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Clear route") },
                        onClick = {
                            menuOpen = false
                            cancelEdit()
                            RoutePlanner.clear()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Choose on map") },
                        onClick = {
                            menuOpen = false
                            cancelEdit()
                            RoutePlanner.setPickingOnMap(true)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Saved routes") },
                        onClick = {
                            menuOpen = false
                            showSaved = true
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Loop") },
                        onClick = {
                            menuOpen = false
                            showLoop = true
                        },
                    )
                }
            }
        }
    }

    if (showLoop) {
        AlertDialog(
            onDismissRequest = { showLoop = false },
            title = { Text("Plan a loop") },
            text = {
                Column {
                    Text(
                        text = "A loop that starts and ends where you are now.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = RtColors.TextMuted,
                    )
                    LOOP_CHOICES_KM.forEach { km ->
                        TextButton(
                            onClick = {
                                showLoop = false
                                scope.launch { RoutePlanner.planLoop(fix, km.toDouble()) }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("About $km km", color = RtColors.TextPrimary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLoop = false }) { Text("Cancel") } },
        )
    }
    if (showSaved) {
        SavedRoutesDialog(fix = fix, onDismiss = { showSaved = false })
    }
}
