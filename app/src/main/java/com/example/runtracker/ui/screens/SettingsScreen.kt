package com.example.runtracker.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.runtracker.alarm.AlarmScheduler
import com.example.runtracker.data.AppSettings
import com.example.runtracker.data.BackupFile
import com.example.runtracker.data.decodeBackup
import com.example.runtracker.ui.AppVm
import com.example.runtracker.ui.Fmt
import com.example.runtracker.ui.components.GhostButton
import com.example.runtracker.ui.components.PrimaryButton
import com.example.runtracker.ui.components.RtCard
import com.example.runtracker.ui.components.SectionLabel
import com.example.runtracker.ui.map.MapStylePicker
import com.example.runtracker.ui.theme.LocalAccent
import com.example.runtracker.ui.theme.RtColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MILES_PER_KM = 0.621371

/** Profile, units, run options, map style, accent colour and backup. All values are stored on this phone. */
@Composable
fun SettingsScreen(vm: AppVm, onBack: () -> Unit) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val accent = LocalAccent.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<BackupFile?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = runCatching {
                    val text = vm.repo.exportBackup(System.currentTimeMillis())
                    withContext(Dispatchers.IO) {
                        val out = context.contentResolver.openOutputStream(uri) ?: error("no output")
                        out.bufferedWriter().use { it.write(text) }
                    }
                }.isSuccess
                message = if (ok) "Backup saved." else "Could not save the backup. Try another place."
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val parsed = runCatching {
                    withContext(Dispatchers.IO) {
                        val input = context.contentResolver.openInputStream(uri) ?: error("no input")
                        decodeBackup(input.bufferedReader().use { it.readText() })
                    }
                }
                parsed.onSuccess { pendingImport = it }
                    .onFailure { message = "That file is not a Run Tracker backup." }
            }
        }
    }

    // Display distance goals in the unit the user picked; the stored value is always km.
    fun setGoalDisplay(display: Double) {
        vm.updateSettings { st ->
            val factor = if (st.imperial) MILES_PER_KM else 1.0
            st.copy(weeklyGoalKm = (display / factor).coerceIn(1.0, 1000.0))
        }
    }
    val goalFactor = if (s.imperial) MILES_PER_KM else 1.0
    val goalShown = s.weeklyGoalKm * goalFactor
    val goalUnit = if (s.imperial) "mi" else "km"

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 32.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = RtColors.TextPrimary)
            }
            Text(
                "Settings",
                color = RtColors.TextPrimary,
                style = MaterialTheme.typography.headlineMedium,
            )
        }

        SectionLabel("Profile", Modifier.padding(top = 8.dp, bottom = 8.dp))
        RtCard(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = s.name,
                onValueChange = { v -> vm.updateSettings { it.copy(name = v.take(24)) } },
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            StepperRow(
                title = "Weight",
                value = "${Fmt.number(s.weightKg, 0)} kg",
                onMinus = { vm.updateSettings { it.copy(weightKg = (it.weightKg - 1).coerceIn(30.0, 250.0)) } },
                onPlus = { vm.updateSettings { it.copy(weightKg = (it.weightKg + 1).coerceIn(30.0, 250.0)) } },
            )
            StepperRow(
                title = "Height",
                value = "${s.heightCm} cm",
                onMinus = { vm.updateSettings { it.copy(heightCm = (it.heightCm - 1).coerceIn(100, 230)) } },
                onPlus = { vm.updateSettings { it.copy(heightCm = (it.heightCm + 1).coerceIn(100, 230)) } },
            )
        }

        SectionLabel("Units and goals", Modifier.padding(top = 20.dp, bottom = 8.dp))
        RtCard(modifier = Modifier.fillMaxWidth()) {
            ToggleRow(
                title = "Miles and pounds",
                subtitle = "Shows distances in miles",
                checked = s.imperial,
                accent = accent,
                onChange = { v -> vm.updateSettings { it.copy(imperial = v) } },
            )
            StepperRow(
                title = "Weekly goal",
                value = "${Fmt.number(goalShown, 0)} $goalUnit",
                onMinus = { setGoalDisplay((goalShown - 5).coerceAtLeast(5.0)) },
                onPlus = { setGoalDisplay(goalShown + 5) },
            )
        }

        SectionLabel("Run", Modifier.padding(top = 20.dp, bottom = 8.dp))
        RtCard(modifier = Modifier.fillMaxWidth()) {
            ToggleRow(
                title = "Auto pause",
                subtitle = "Pauses when you stand still and resumes when you move",
                checked = s.autoPause,
                accent = accent,
                onChange = { v -> vm.updateSettings { it.copy(autoPause = v) } },
            )
            ToggleRow(
                title = "Voice coaching",
                subtitle = "Says each kilometre and the pace out loud",
                checked = s.voiceCoaching,
                accent = accent,
                onChange = { v -> vm.updateSettings { it.copy(voiceCoaching = v) } },
            )
            ToggleRow(
                title = "Keep screen on",
                subtitle = "Stops the screen sleeping during a run",
                checked = s.keepScreenOn,
                accent = accent,
                onChange = { v -> vm.updateSettings { it.copy(keepScreenOn = v) } },
            )
        }

        SectionLabel("Map", Modifier.padding(top = 20.dp, bottom = 8.dp))
        RtCard(modifier = Modifier.fillMaxWidth()) {
            MapStylePicker(
                current = s.style,
                onPick = { v -> vm.updateSettings { it.copy(mapStyle = v.id) } },
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = s.style.attribution,
                color = RtColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
            )
        }

        SectionLabel("Accent colour", Modifier.padding(top = 20.dp, bottom = 8.dp))
        RtCard(modifier = Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AppSettings.ACCENTS.forEachIndexed { index, argb ->
                    val selected = s.accent == index
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                width = if (selected) 3.dp else 0.dp,
                                color = RtColors.TextPrimary,
                                shape = CircleShape,
                            )
                            .clickable { vm.updateSettings { it.copy(accent = index) } },
                    )
                }
            }
        }

        SectionLabel("Backup", Modifier.padding(top = 20.dp, bottom = 8.dp))
        RtCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                "Runs, alarms and settings live only on this phone. Save a copy to keep it safe, or restore one.",
                color = RtColors.TextMuted,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = "Save a backup",
                onClick = { exportLauncher.launch("run-tracker-backup.json") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            GhostButton(
                text = "Restore from a file",
                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                modifier = Modifier.fillMaxWidth(),
            )
            message?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = accent, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    pendingImport?.let { file ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            containerColor = RtColors.Card,
            title = { Text("Replace data with this backup?", color = RtColors.TextPrimary) },
            text = {
                Text(
                    "This replaces the runs and alarms on this phone with the ones in the file. It cannot be undone.",
                    color = RtColors.TextMuted,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    scope.launch {
                        // Cancel the alarms we know about before the import replaces them.
                        vm.repo.allAlarms().forEach { AlarmScheduler.cancel(context, it.id) }
                        val result = runCatching { vm.repo.importBackup(file) }
                        if (result.isSuccess) {
                            vm.repo.allAlarms().filter { it.enabled }.forEach { AlarmScheduler.schedule(context, it) }
                            message = "Backup restored."
                        } else {
                            message = "The restore did not finish. Your data may be partly replaced, so try again."
                        }
                    }
                }) { Text("Replace", color = RtColors.Pink) }
            },
            dismissButton = {
                TextButton(onClick = { pendingImport = null }) { Text("Cancel", color = RtColors.TextMuted) }
            },
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    onChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = RtColors.TextPrimary, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, color = RtColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = RtColors.Background, checkedTrackColor = accent),
        )
    }
}

@Composable
private fun StepperRow(title: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Text(title, color = RtColors.TextPrimary, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        GhostButton(text = "-", onClick = onMinus, modifier = Modifier.width(56.dp))
        Text(
            value,
            color = RtColors.TextPrimary,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.width(96.dp).padding(horizontal = 8.dp),
        )
        GhostButton(text = "+", onClick = onPlus, modifier = Modifier.width(56.dp))
    }
}
