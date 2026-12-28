package com.example.runtracker.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.runtracker.core.CurrentWeather
import com.example.runtracker.core.distanceValue
import com.example.runtracker.core.formatTemp
import com.example.runtracker.core.weatherLabel
import com.example.runtracker.data.WeatherClient
import com.example.runtracker.core.formatDuration
import com.example.runtracker.core.distanceUnit
import com.example.runtracker.ui.AppVm
import com.example.runtracker.ui.Fmt
import com.example.runtracker.ui.components.EmptyState
import com.example.runtracker.ui.components.GhostButton
import com.example.runtracker.ui.components.Pill
import com.example.runtracker.ui.components.PrimaryButton
import com.example.runtracker.ui.components.ProgressRing
import com.example.runtracker.ui.components.RtCard
import com.example.runtracker.ui.components.SectionLabel
import com.example.runtracker.ui.components.StatBlock
import com.example.runtracker.ui.theme.LocalAccent
import com.example.runtracker.ui.theme.RtColors
import java.time.LocalTime

@Composable
fun HomeScreen(
    vm: AppVm,
    onStartRun: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRun: (Long) -> Unit,
    onOpenHistory: () -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val dash by vm.dashboard.collectAsStateWithLifecycle()
    val accent = LocalAccent.current
    val context = LocalContext.current
    // Weather is optional: nothing is shown when there is no location or no network.
    val weather by produceState<CurrentWeather?>(initialValue = null) { value = WeatherClient.current(context) }
    val imperial = settings.imperial
    val goalLabel = Fmt.number(
        distanceValue(settings.weeklyGoalKm * 1000.0, imperial), 0,
    )
    val name = settings.name.ifBlank { "Runner" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = Fmt.greeting(LocalTime.now().hour),
                    style = MaterialTheme.typography.bodyMedium,
                    color = RtColors.TextMuted,
                )
                Text(
                    text = name,
                    style = MaterialTheme.typography.headlineMedium,
                    color = RtColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "Open settings", tint = RtColors.TextMuted)
            }
        }

        Spacer(Modifier.height(16.dp))

        RtCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressRing(progress = dash.weekProgress, size = 136.dp, stroke = 12.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = Fmt.number(distanceValue(dash.weekKm * 1000.0, imperial)),
                            style = MaterialTheme.typography.headlineMedium,
                            color = RtColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "of $goalLabel ${distanceUnit(imperial)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = RtColors.TextMuted,
                        )
                    }
                }
                Spacer(Modifier.width(18.dp))
                Column(modifier = Modifier.weight(1f)) {
                    SectionLabel("This week")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${dash.weekRuns} ${if (dash.weekRuns == 1) "run" else "runs"}",
                        style = MaterialTheme.typography.titleMedium,
                        color = RtColors.TextPrimary,
                    )
                    Text(
                        text = formatDuration(dash.weekDurationMs),
                        style = MaterialTheme.typography.bodyMedium,
                        color = RtColors.TextMuted,
                    )
                    Spacer(Modifier.height(12.dp))
                    if (dash.streak > 0) {
                        Pill(text = "${dash.streak} day streak", color = RtColors.Amber)
                    } else {
                        Pill(text = "Start a streak today", color = RtColors.TextMuted)
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            RtCard(modifier = Modifier.weight(1f), onClick = onOpenHistory) {
                StatBlock(
                    value = Fmt.number(distanceValue(dash.totalKm * 1000.0, imperial)),
                    unit = distanceUnit(imperial),
                    label = "All time",
                    valueSize = 22,
                )
            }
            RtCard(modifier = Modifier.weight(1f), onClick = onOpenHistory) {
                StatBlock(value = "${dash.totalRuns}", unit = "runs", label = "Total", valueSize = 22)
            }
        }

        weather?.let { w ->
            Spacer(Modifier.height(14.dp))
            RtCard {
                Text(
                    text = "${formatTemp(w.tempC, imperial)}  ${weatherLabel(w.code)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = RtColors.TextPrimary,
                )
                Text(
                    text = "Near your last known location",
                    style = MaterialTheme.typography.labelMedium,
                    color = RtColors.TextMuted,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        SectionLabel("Last run")
        Spacer(Modifier.height(8.dp))
        val last = dash.last
        if (last == null) {
            RtCard {
                EmptyState(
                    icon = Icons.Filled.DirectionsRun,
                    title = "No runs yet",
                    body = "Your first run is saved on this phone. Start one whenever you are ready.",
                )
            }
        } else {
            RtCard(onClick = { onOpenRun(last.id) }) {
                Text(
                    text = Fmt.runDate(last.startWallMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = RtColors.TextMuted,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    StatBlock(
                        value = Fmt.number(distanceValue(last.distanceM, imperial), 2),
                        unit = distanceUnit(imperial),
                        label = "Distance",
                        valueSize = 22,
                    )
                    StatBlock(value = formatDuration(last.durationMs), unit = "", label = "Time", valueSize = 22)
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        PrimaryButton(
            text = "Start run",
            onClick = onStartRun,
            icon = Icons.Filled.PlayArrow,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        )
        Spacer(Modifier.height(24.dp))
    }
}
