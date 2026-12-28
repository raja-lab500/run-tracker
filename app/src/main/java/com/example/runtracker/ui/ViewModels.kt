package com.example.runtracker.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.runtracker.alarm.AlarmScheduler
import com.example.runtracker.core.RoutePoint
import com.example.runtracker.core.bestEffortMs
import com.example.runtracker.core.currentStreak
import com.example.runtracker.core.goalProgress
import com.example.runtracker.core.weekStart
import com.example.runtracker.data.AlarmEntity
import com.example.runtracker.data.AppSettings
import com.example.runtracker.data.Repository
import com.example.runtracker.data.RunEntity
import com.example.runtracker.tracking.HubState
import com.example.runtracker.tracking.RunHub
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Summary numbers for the home screen, the goals screen and the history header. */
data class Dashboard(
    val weekKm: Double = 0.0,
    val weekRuns: Int = 0,
    val weekDurationMs: Long = 0L,
    val weekProgress: Float = 0f,
    val weekDailyKm: List<Double> = List(7) { 0.0 },
    val monthKm: Double = 0.0,
    val monthRuns: Int = 0,
    val monthGoalKm: Double = 0.0,
    val monthWeeksKm: List<Double> = List(4) { 0.0 },
    val totalKm: Double = 0.0,
    val totalRuns: Int = 0,
    val streak: Int = 0,
    val last: RunEntity? = null,
    val longestM: Double = 0.0,
    val bestAvgPace: Double? = null,
)

fun RunEntity.localDate(zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    Instant.ofEpochMilli(startWallMs).atZone(zone).toLocalDate()

fun buildDashboard(runs: List<RunEntity>, goalKm: Double, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Dashboard {
    val done = runs.filter { it.status == "DONE" || it.distanceM > 0.0 }
    val weekStartDay = weekStart(today)
    val monthStart = today.withDayOfMonth(1)
    val weekRuns = done.filter { !it.localDate(zone).isBefore(weekStartDay) }
    val monthRuns = done.filter { !it.localDate(zone).isBefore(monthStart) }
    val daily = List(7) { i ->
        done.filter { it.localDate(zone) == weekStartDay.plusDays(i.toLong()) }.sumOf { it.distanceM } / 1000.0
    }
    val weekKm = weekRuns.sumOf { it.distanceM } / 1000.0
    val monthWeeks = List(4) { i ->
        val from = weekStartDay.minusWeeks((3 - i).toLong())
        val to = from.plusWeeks(1)
        done.filter { val d = it.localDate(zone); !d.isBefore(from) && d.isBefore(to) }.sumOf { it.distanceM } / 1000.0
    }
    val withDistance = done.filter { it.distanceM >= 1000.0 && it.durationMs > 0L }
    val bestPace = withDistance.minOfOrNull { it.durationMs / 1000.0 / (it.distanceM / 1000.0) }
    return Dashboard(
        weekKm = weekKm,
        weekRuns = weekRuns.size,
        weekDurationMs = weekRuns.sumOf { it.durationMs },
        weekProgress = goalProgress(weekKm, goalKm),
        weekDailyKm = daily,
        monthKm = monthRuns.sumOf { it.distanceM } / 1000.0,
        monthRuns = monthRuns.size,
        monthGoalKm = goalKm * 4.33,
        monthWeeksKm = monthWeeks,
        totalKm = done.sumOf { it.distanceM } / 1000.0,
        totalRuns = done.size,
        streak = currentStreak(done.map { it.localDate(zone) }.toSet(), today),
        last = done.firstOrNull(),
        longestM = done.maxOfOrNull { it.distanceM } ?: 0.0,
        bestAvgPace = bestPace,
    )
}

/** Shared state: settings, run history, the live run hub and dashboard numbers. */
class AppVm(app: Application) : AndroidViewModel(app) {
    val repo = Repository(app)
    val settings: StateFlow<AppSettings> = repo.settings.state
    val runs: StateFlow<List<RunEntity>> = repo.observeRuns()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val hub: StateFlow<HubState> = RunHub.state
    val dashboard: StateFlow<Dashboard> = combine(runs, settings) { list, s ->
        buildDashboard(list, s.weeklyGoalKm, LocalDate.now())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Dashboard())

    /** True when the database holds a run that was never finished (for example after a crash). */
    val unfinished = MutableStateFlow(false)

    init {
        viewModelScope.launch { unfinished.value = withContext(Dispatchers.IO) { repo.activeRunId() != null } }
    }

    fun refreshUnfinished() {
        viewModelScope.launch { unfinished.value = repo.activeRunId() != null }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) = repo.settings.update(transform)

    fun deleteRun(id: Long, onDone: () -> Unit = {}) = viewModelScope.launch {
        repo.deleteRun(id)
        onDone()
    }
}

/** Alarm list and editing. Scheduling stays in AlarmScheduler; this class only keeps the two in step. */
class AlarmsVm(app: Application) : AndroidViewModel(app) {
    private val repo = Repository(app)
    private val appContext = app
    val alarms: StateFlow<List<AlarmEntity>> = repo.observeAlarms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun canScheduleExact(): Boolean = AlarmScheduler.canScheduleExact(appContext)

    fun save(alarm: AlarmEntity, onSaved: (Long?) -> Unit) = viewModelScope.launch {
        val id = repo.saveAlarm(alarm)
        val saved = alarm.copy(id = id)
        val next = if (saved.enabled) {
            AlarmScheduler.schedule(appContext, saved)
        } else {
            AlarmScheduler.cancel(appContext, id)
            null
        }
        onSaved(next)
    }

    fun setEnabled(alarm: AlarmEntity, enabled: Boolean) = viewModelScope.launch {
        val updated = alarm.copy(enabled = enabled)
        repo.saveAlarm(updated)
        if (enabled) AlarmScheduler.schedule(appContext, updated) else AlarmScheduler.cancel(appContext, alarm.id)
    }

    fun delete(alarm: AlarmEntity) = viewModelScope.launch {
        AlarmScheduler.cancel(appContext, alarm.id)
        repo.deleteAlarm(alarm)
    }
}
