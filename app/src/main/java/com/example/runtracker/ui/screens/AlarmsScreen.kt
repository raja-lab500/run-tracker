package com.example.runtracker.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.runtracker.core.decodeDays
import com.example.runtracker.core.encodeDays
import com.example.runtracker.core.repeatLabel
import com.example.runtracker.data.AlarmEntity
import com.example.runtracker.ui.AlarmsVm
import com.example.runtracker.ui.Perms
import com.example.runtracker.ui.components.EmptyState
import com.example.runtracker.ui.components.GhostButton
import com.example.runtracker.ui.components.Pill
import com.example.runtracker.ui.components.PrimaryButton
import com.example.runtracker.ui.components.RtCard
import com.example.runtracker.ui.theme.LocalAccent
import com.example.runtracker.ui.theme.RtColors
import java.time.DayOfWeek

/** Alarm list with add, edit, enable and delete. Exact timing is optional; the screen says so when it is off. */
@Composable
fun AlarmsScreen(vm: AlarmsVm = viewModel()) {
    val context = LocalContext.current
    val alarms by vm.alarms.collectAsStateWithLifecycle()
    val accent = LocalAccent.current
    var editing by remember { mutableStateOf<AlarmEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    var exactOk by remember { mutableStateOf(vm.canScheduleExact()) }

    // Re-check the exact alarm permission when the user comes back from system settings.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) exactOk = vm.canScheduleExact()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp),
        ) {
            Text(
                "Alarms",
                color = RtColors.TextPrimary,
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            PrimaryButton(
                text = "Add",
                onClick = { creating = true },
                icon = Icons.Filled.Add,
                modifier = Modifier.width(120.dp),
            )
        }

        if (!exactOk) {
            RtCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Exact timing is off, so alarms may ring a few minutes late. You can allow it in system settings.",
                    color = RtColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                GhostButton(
                    text = "Open settings",
                    onClick = {
                        runCatching { context.startActivity(Perms.exactAlarmSettings(context)) }
                    },
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        if (alarms.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.Alarm,
                title = "No alarms yet",
                body = "Add one for a morning run. Pick the days, a snooze length and a label.",
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
            ) {
                items(alarms, key = { it.id }) { alarm ->
                    AlarmRow(
                        alarm = alarm,
                        accent = accent,
                        onToggle = { vm.setEnabled(alarm, it) },
                        onClick = { editing = alarm },
                    )
                }
            }
        }
    }

    if (creating) {
        AlarmEditor(
            initial = AlarmEntity(hour = 7, minute = 0, daysMask = encodeDays(weekdays()), label = "", enabled = true),
            isNew = true,
            onDismiss = { creating = false },
            onSave = { vm.save(it) {}; creating = false },
            onDelete = {},
        )
    }
    editing?.let { current ->
        AlarmEditor(
            initial = current,
            isNew = false,
            onDismiss = { editing = null },
            onSave = { vm.save(it) {}; editing = null },
            onDelete = { vm.delete(current); editing = null },
        )
    }
}

private fun weekdays(): Set<DayOfWeek> = setOf(
    DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY,
)

@Composable
private fun AlarmRow(alarm: AlarmEntity, accent: androidx.compose.ui.graphics.Color, onToggle: (Boolean) -> Unit, onClick: () -> Unit) {
    val time = String.format("%02d:%02d", alarm.hour, alarm.minute)
    val repeat = repeatLabel(decodeDays(alarm.daysMask))
    val name = alarm.label.ifBlank { "Alarm" }
    RtCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    time,
                    color = if (alarm.enabled) RtColors.TextPrimary else RtColors.TextMuted,
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    "$name · $repeat",
                    color = RtColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(4.dp))
                Pill(text = "Snooze ${alarm.snoozeMin} min", color = RtColors.TextMuted)
            }
            Switch(
                checked = alarm.enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = RtColors.Background,
                    checkedTrackColor = accent,
                ),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmEditor(
    initial: AlarmEntity,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (AlarmEntity) -> Unit,
    onDelete: () -> Unit,
) {
    val accent = LocalAccent.current
    val timeState = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    var days by remember { mutableStateOf(decodeDays(initial.daysMask)) }
    var label by remember { mutableStateOf(initial.label) }
    var snooze by remember { mutableStateOf(initial.snoozeMin) }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RtColors.Card,
        title = { Text(if (isNew) "New alarm" else "Edit alarm", color = RtColors.TextPrimary) },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TimePicker(state = timeState)
                Text("Repeat", color = RtColors.TextMuted, style = MaterialTheme.typography.labelSmall)
                Text(
                    if (days.isEmpty()) "Rings once, at the next time it matches." else repeatLabel(days),
                    color = RtColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    DayOfWeek.values().forEach { day ->
                        val on = day in days
                        FilterChip(
                            selected = on,
                            onClick = { days = if (on) days - day else days + day },
                            label = { Text(day.name.take(1)) },
                        )
                    }
                }
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(40) },
                    label = { Text("Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Snooze", color = RtColors.TextMuted, style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 15).forEach { minutes ->
                        FilterChip(
                            selected = snooze == minutes,
                            onClick = { snooze = minutes },
                            label = { Text("$minutes min") },
                        )
                    }
                }
                if (!isNew) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text("Delete alarm", color = RtColors.Pink)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    initial.copy(
                        hour = timeState.hour,
                        minute = timeState.minute,
                        daysMask = encodeDays(days),
                        label = label.trim(),
                        snoozeMin = snooze,
                    ),
                )
            }) {
                Text("Save", color = accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = RtColors.TextMuted) }
        },
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = RtColors.Card,
            title = { Text("Delete this alarm?", color = RtColors.TextPrimary) },
            text = { Text("It will stop ringing. This cannot be undone.", color = RtColors.TextMuted) },
            confirmButton = {
                TextButton(onClick = onDelete) { Text("Delete", color = RtColors.Pink) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Keep", color = RtColors.TextMuted) }
            },
        )
    }
}
