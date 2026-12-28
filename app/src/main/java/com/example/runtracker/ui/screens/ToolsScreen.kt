package com.example.runtracker.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.runtracker.core.PhaseKind
import com.example.runtracker.ui.AppVm
import com.example.runtracker.ui.ToolsVm
import com.example.runtracker.ui.components.GhostButton
import com.example.runtracker.ui.components.PrimaryButton
import com.example.runtracker.ui.components.ProgressRing
import com.example.runtracker.ui.components.RtCard
import com.example.runtracker.ui.components.SectionLabel
import com.example.runtracker.ui.theme.LocalAccent
import com.example.runtracker.ui.theme.RtColors
import java.util.Locale
import kotlinx.coroutines.delay

private val PRESET_MINUTES = listOf(1, 3, 5, 10, 15, 20, 30)

/** Stopwatch with laps, countdown with presets, and an interval timer with cues. */
@Composable
fun ToolsScreen(vm: AppVm, toolsVm: ToolsVm = viewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val spoken = settings.voiceCoaching
    var tab by rememberSaveable { mutableIntStateOf(0) }

    // Ticks every 100 ms so the clocks redraw. The clocks mutate in place, so state flows alone would not refresh.
    val now by produceState(initialValue = SystemClock.elapsedRealtime()) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            delay(100)
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Text(
            "Tools",
            color = RtColors.TextPrimary,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(top = 16.dp, bottom = 12.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Stopwatch") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Countdown") })
            FilterChip(selected = tab == 2, onClick = { tab = 2 }, label = { Text("Intervals") })
        }
        Spacer(Modifier.height(16.dp))
        when (tab) {
            0 -> Stopwatch(toolsVm, now)
            1 -> Countdown(toolsVm, now)
            else -> Intervals(toolsVm, now, spoken)
        }
    }
}

@Composable
private fun Stopwatch(vm: ToolsVm, now: Long) {
    val laps by vm.laps.collectAsStateWithLifecycle()
    val running = vm.swClock.isRunning
    val elapsed = vm.swClock.elapsed(now)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            clockText(elapsed, tenths = true),
            color = RtColors.TextPrimary,
            style = MaterialTheme.typography.displayMedium,
            modifier = Modifier.semantics { contentDescription = "Stopwatch ${clockText(elapsed, tenths = true)}" },
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton(
                text = if (running) "Pause" else if (elapsed > 0L) "Resume" else "Start",
                onClick = { vm.swToggle() },
                modifier = Modifier.width(150.dp),
            )
            GhostButton(text = "Lap", onClick = { vm.swLap() }, modifier = Modifier.width(120.dp))
            GhostButton(text = "Reset", onClick = { vm.swReset() }, modifier = Modifier.width(120.dp))
        }
        Spacer(Modifier.height(16.dp))
    }
    if (laps.isEmpty()) {
        Text("Laps you record appear here.", color = RtColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Newest lap first, each lap's own time is the gap to the lap before it.
            items(laps.indices.reversed().toList()) { i ->
                val split = laps[i] - (if (i > 0) laps[i - 1] else 0L)
                RtCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Lap ${i + 1}", color = RtColors.TextMuted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(clockText(split, tenths = true), color = RtColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.width(16.dp))
                        Text(clockText(laps[i], tenths = true), color = RtColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun Countdown(vm: ToolsVm, now: Long) {
    val accent = LocalAccent.current
    val c by vm.countdown.collectAsStateWithLifecycle()
    val minutes = (c.totalMs / 60_000L).toInt()
    val remaining = c.remaining(now)
    val finished = c.isFinished(now)
    val running = c.isRunning && !finished
    val progress = if (c.totalMs > 0L) remaining.toFloat() / c.totalMs.toFloat() else 0f

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        ProgressRing(progress = progress, size = 220.dp, stroke = 10.dp) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    clockText(remaining, tenths = false),
                    color = RtColors.TextPrimary,
                    style = MaterialTheme.typography.displaySmall,
                    modifier = Modifier.semantics { contentDescription = "Time left ${clockText(remaining, tenths = false)}" },
                )
                Text(
                    if (finished) "Time is up" else "$minutes min",
                    color = if (finished) RtColors.Amber else RtColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconButton(
                onClick = { vm.cdSetMinutes(minutes - 1) },
                enabled = !c.isRunning && minutes > 1,
            ) { Icon(Icons.Filled.Remove, contentDescription = "Less time", tint = accent) }
            Text(
                "$minutes min",
                color = RtColors.TextPrimary,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(top = 10.dp),
            )
            IconButton(
                onClick = { vm.cdSetMinutes(minutes + 1) },
                enabled = !c.isRunning && minutes < 180,
            ) { Icon(Icons.Filled.Add, contentDescription = "More time", tint = accent) }
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PRESET_MINUTES.take(4).forEach { m ->
                        FilterChip(
                            selected = minutes == m,
                            enabled = !c.isRunning,
                            onClick = { vm.cdSetMinutes(m) },
                            label = { Text("$m") },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PRESET_MINUTES.drop(4).forEach { m ->
                        FilterChip(
                            selected = minutes == m,
                            enabled = !c.isRunning,
                            onClick = { vm.cdSetMinutes(m) },
                            label = { Text("$m") },
                        )
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PrimaryButton(
                        text = when {
                            finished -> "Restart"
                            running -> "Pause"
                            c.remaining(now) < c.totalMs -> "Resume"
                            else -> "Start"
                        },
                        onClick = {
                            if (finished) vm.cdReset()
                            vm.cdToggle()
                        },
                        modifier = Modifier.width(160.dp),
                    )
                    GhostButton(text = "Reset", onClick = { vm.cdReset() }, modifier = Modifier.width(120.dp))
                }
            }
        }
    }
}

@Composable
private fun Intervals(vm: ToolsVm, now: Long, spoken: Boolean) {
    val accent = LocalAccent.current
    val plan by vm.plan.collectAsStateWithLifecycle()
    val running = vm.intervalClock.isRunning
    val elapsed = vm.intervalClock.elapsed(now)
    val total = plan.totalMs
    val done = elapsed >= total
    val idx = if (done) null else plan.phaseIndexAt(elapsed)
    val phase = idx?.let { plan.phases[it] }
    val inPhase = phase?.let { (it.startMs + it.durationMs - elapsed).coerceAtLeast(0L) } ?: 0L

    // Cue each new phase once. lastCued is reset by Reset below.
    var lastCued by remember { mutableIntStateOf(-1) }
    LaunchedEffect(idx, running) {
        if (running && idx != null && idx != lastCued) {
            lastCued = idx
            vm.cuePhase(plan.phases[idx].kind, spoken)
        }
    }
    LaunchedEffect(done, running) {
        if (running && done) {
            vm.cueDone(spoken)
            vm.ivToggle() // pauses the clock and cancels the pending alerts
        }
    }

    val label = when {
        done -> "Done"
        phase == null -> "Ready"
        phase.kind == PhaseKind.WORK -> "Work"
        else -> "Rest"
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                ProgressRing(
                    progress = if (phase != null && phase.durationMs > 0L) inPhase.toFloat() / phase.durationMs.toFloat() else 0f,
                    size = 200.dp,
                    stroke = 10.dp,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label, color = if (phase?.kind == PhaseKind.REST) RtColors.Lilac else accent, style = MaterialTheme.typography.titleMedium)
                        Text(
                            clockText(if (phase == null) 0L else inPhase, tenths = false),
                            color = RtColors.TextPrimary,
                            style = MaterialTheme.typography.displaySmall,
                        )
                        Text(
                            if (phase == null) "${plan.rounds} rounds" else "Round ${phase.round} of ${plan.rounds}",
                            color = RtColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        item {
            RtCard {
                StepperRow("Work", plan.workSec, "s", enabled = !running, min = 5, max = 600, step = 5) { vm.ivSet(work = it) }
                Spacer(Modifier.height(8.dp))
                StepperRow("Rest", plan.restSec, "s", enabled = !running, min = 0, max = 600, step = 5) { vm.ivSet(rest = it) }
                Spacer(Modifier.height(8.dp))
                StepperRow("Rounds", plan.rounds, "", enabled = !running, min = 1, max = 30, step = 1) { vm.ivSet(rounds = it) }
                Spacer(Modifier.height(8.dp))
                Text("Total ${clockText(total, tenths = false)}", color = RtColors.TextMuted, style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PrimaryButton(
                    text = if (running) "Pause" else if (elapsed > 0L) "Resume" else "Start",
                    onClick = { vm.ivToggle() },
                    enabled = !done,
                    modifier = Modifier.width(160.dp),
                )
                GhostButton(
                    text = "Reset",
                    onClick = {
                        vm.ivReset()
                        lastCued = -1
                    },
                    modifier = Modifier.width(120.dp),
                )
            }
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    value: Int,
    unit: String,
    enabled: Boolean,
    min: Int,
    max: Int,
    step: Int,
    onChange: (Int) -> Unit,
) {
    val accent = LocalAccent.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = RtColors.TextMuted, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = { onChange((value - step).coerceAtLeast(min)) }, enabled = enabled && value > min) {
            Icon(Icons.Filled.Remove, contentDescription = "Decrease $label", tint = accent)
        }
        Text(
            if (unit.isEmpty()) "$value" else "$value $unit",
            color = RtColors.TextPrimary,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.width(72.dp).semantics { contentDescription = "$label $value $unit" },
        )
        IconButton(onClick = { onChange((value + step).coerceAtMost(max)) }, enabled = enabled && value < max) {
            Icon(Icons.Filled.Add, contentDescription = "Increase $label", tint = accent)
        }
    }
}

/**
 * Formats a duration as m:ss (or h:mm:ss). Tenths mode floors for a stopwatch;
 * otherwise it rounds up so a countdown reads 0:01 until it really hits zero.
 */
internal fun clockText(ms: Long, tenths: Boolean): String {
    val safe = ms.coerceAtLeast(0L)
    if (tenths) {
        val totalSec = safe / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        val t = (safe % 1000) / 100
        val base = if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%02d:%02d", m, s)
        return "$base.$t"
    }
    val totalSec = (safe + 999L) / 1000L
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
}
