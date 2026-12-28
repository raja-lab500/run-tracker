package com.example.runtracker.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.runtracker.core.bestEffortMs
import com.example.runtracker.core.distanceUnit
import com.example.runtracker.core.distanceValue
import com.example.runtracker.core.formatDuration
import com.example.runtracker.core.formatPace
import com.example.runtracker.core.paceSecPerKm
import com.example.runtracker.core.paceUnit
import com.example.runtracker.data.RunEntity
import com.example.runtracker.ui.AppVm
import com.example.runtracker.ui.Fmt
import com.example.runtracker.ui.components.EmptyState
import com.example.runtracker.ui.components.Pill
import com.example.runtracker.ui.components.RtCard
import com.example.runtracker.ui.components.SectionLabel
import com.example.runtracker.ui.components.StatBlock
import com.example.runtracker.ui.theme.LocalAccent
import com.example.runtracker.ui.theme.RtColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Run list plus a stats tab with bars, personal records and badges. */
@Composable
fun HistoryScreen(vm: AppVm, onOpenRun: (Long) -> Unit) {
    val runs by vm.runs.collectAsStateWithLifecycle()
    val dash by vm.dashboard.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Text(
            "History",
            color = RtColors.TextPrimary,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(top = 16.dp, bottom = 12.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Runs") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Stats") })
        }
        Spacer(Modifier.height(14.dp))
        if (tab == 0) {
            if (runs.isEmpty()) {
                EmptyState(
                    icon = Icons.Filled.History,
                    title = "No runs yet",
                    body = "Finished runs show up here, newest first.",
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(runs, key = { it.id }) { run ->
                        RunRow(run, settings.imperial) { onOpenRun(run.id) }
                    }
                }
            }
        } else {
            StatsTab(vm, runs, dash)
        }
    }
}

@Composable
private fun RunRow(run: RunEntity, imperial: Boolean, onClick: () -> Unit) {
    RtCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Fmt.runDate(run.startWallMs), color = RtColors.TextMuted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        Fmt.number(distanceValue(run.distanceM, imperial), 2),
                        color = RtColors.TextPrimary,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(distanceUnit(imperial), color = RtColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(formatDuration(run.durationMs), color = RtColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
                Text(
                    formatPace(paceSecPerKm(run.durationMs, run.distanceM), imperial) + " " + paceUnit(imperial),
                    color = RtColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (run.endWallMs == null) {
                    Spacer(Modifier.height(4.dp))
                    Pill("Unfinished", RtColors.Amber)
                }
            }
        }
    }
}

private data class Records(val fastest1k: Long? = null, val fastest5k: Long? = null)

@Composable
private fun StatsTab(vm: AppVm, runs: List<RunEntity>, dash: com.example.runtracker.ui.Dashboard) {
    val accent = LocalAccent.current
    val imperial = vm.settings.collectAsStateWithLifecycle().value.imperial
    val records by produceState(initialValue = Records(), runs) {
        value = withContext(Dispatchers.IO) {
            var f1: Long? = null
            var f5: Long? = null
            // Only the latest 100 runs are scanned to keep this screen quick.
            for (r in runs.filter { it.distanceM >= 1000.0 }.take(100)) {
                val pts = vm.repo.route(r.id)
                val b1 = bestEffortMs(pts, 1000.0)
                if (b1 != null && (f1 == null || b1 < f1)) f1 = b1
                if (r.distanceM >= 5000.0) {
                    val b5 = bestEffortMs(pts, 5000.0)
                    if (b5 != null && (f5 == null || b5 < f5)) f5 = b5
                }
            }
            Records(f1, f5)
        }
    }

    val labels = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val badges = listOf(
        Triple("First run", dash.totalRuns >= 1, accent),
        Triple("10 km run", dash.longestM >= 10_000.0, RtColors.Amber),
        Triple("100 km total", dash.totalKm >= 100.0, RtColors.Lilac),
        Triple("7-day streak", dash.streak >= 7, RtColors.Pink),
        Triple("Week goal hit", dash.weekProgress >= 1f, accent),
    )

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            RtCard {
                SectionLabel("This week, km per day")
                Spacer(Modifier.height(12.dp))
                BarChart(dash.weekDailyKm, labels)
            }
        }
        item {
            RtCard {
                SectionLabel("Last four weeks, km")
                Spacer(Modifier.height(12.dp))
                BarChart(dash.monthWeeksKm, listOf("W-3", "W-2", "W-1", "This"))
            }
        }
        item {
            RtCard {
                SectionLabel("Personal records")
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    StatBlock(
                        value = records.fastest1k?.let { formatDuration(it) } ?: "-",
                        unit = "1 km",
                        label = "Fastest",
                        modifier = Modifier.weight(1f),
                    )
                    StatBlock(
                        value = records.fastest5k?.let { formatDuration(it) } ?: "-",
                        unit = "5 km",
                        label = "Fastest",
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    StatBlock(
                        value = Fmt.number(distanceValue(dash.longestM, imperial), 2),
                        unit = distanceUnit(imperial),
                        label = "Longest run",
                        modifier = Modifier.weight(1f),
                    )
                    StatBlock(
                        value = dash.bestAvgPace?.let { formatPace(it, imperial) } ?: "-",
                        unit = paceUnit(imperial),
                        label = "Best avg pace",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        item {
            RtCard {
                SectionLabel("Badges")
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    badges.take(3).forEach { (title, earned, color) ->
                        BadgePill(title, earned, color)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    badges.drop(3).forEach { (title, earned, color) ->
                        BadgePill(title, earned, color)
                    }
                }
            }
        }
    }
}

@Composable
private fun BadgePill(title: String, earned: Boolean, color: Color) {
    val text = if (earned) "$title  earned" else "$title  locked"
    Pill(text, if (earned) color else RtColors.TextMuted)
}

@Composable
private fun BarChart(values: List<Double>, labels: List<String>) {
    val accent = LocalAccent.current
    val max = (values.maxOrNull() ?: 0.0).coerceAtLeast(0.001)
    val summary = values.zip(labels).joinToString(", ") { (v, l) -> "$l ${Fmt.number(v, 1)} km" }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
            .semantics(mergeDescendants = true) { contentDescription = summary },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        values.forEachIndexed { i, v ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    val frac = (v / max).toFloat().coerceIn(0.02f, 1f)
                    Box(
                        Modifier
                            .fillMaxWidth(0.6f)
                            .fillMaxHeight(if (v <= 0.0) 0.02f else frac)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (i == values.lastIndex) accent else RtColors.CardRaised),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(labels.getOrElse(i) { "" }, color = RtColors.TextMuted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
