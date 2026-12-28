package com.example.runtracker.data

import android.content.Context
import com.example.runtracker.core.RoutePoint
import com.example.runtracker.core.LiveStats
import com.example.runtracker.core.RunState
import com.example.runtracker.core.buildGpx
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

/** Single entry point for Room and settings. All suspend functions run on IO. */
class Repository(context: Context) {
    private val db = RunDatabase.get(context)
    private val runs = db.runDao()
    private val alarms = db.alarmDao()
    val settings = SettingsStore(context)

    fun observeRuns(): Flow<List<RunEntity>> = runs.observeRuns()
    fun observeRun(id: Long): Flow<RunEntity?> = runs.observeRun(id)
    fun observeAlarms(): Flow<List<AlarmEntity>> = alarms.observeAlarms()

    suspend fun createRun(startWallMs: Long, weightKg: Double): Long = withContext(Dispatchers.IO) {
        runs.insertRun(
            RunEntity(
                startWallMs = startWallMs, endWallMs = null, status = "ACTIVE",
                distanceM = 0.0, durationMs = 0L, elevationGainM = 0.0, calories = 0.0,
                maxSpeedMps = 0.0, weightKg = weightKg,
            ),
        )
    }

    suspend fun activeRunId(): Long? = withContext(Dispatchers.IO) { runs.activeRun()?.id }

    suspend fun appendPoints(runId: Long, points: List<RoutePoint>) = withContext(Dispatchers.IO) {
        if (points.isNotEmpty()) runs.insertPoints(points.map { it.toEntity(runId) })
    }

    /** Writes running totals so a killed service loses at most a few seconds. */
    suspend fun saveProgress(runId: Long, stats: LiveStats) = withContext(Dispatchers.IO) {
        val current = runs.runById(runId) ?: return@withContext
        runs.updateRun(
            current.copy(
                distanceM = stats.distanceM, durationMs = stats.durationMs,
                elevationGainM = stats.elevationGainM, calories = stats.calories,
                maxSpeedMps = stats.maxSpeedMps,
            ),
        )
    }

    suspend fun finishRun(runId: Long, stats: LiveStats, endWallMs: Long) = withContext(Dispatchers.IO) {
        val current = runs.runById(runId) ?: return@withContext
        runs.updateRun(
            current.copy(
                endWallMs = endWallMs, status = "DONE",
                distanceM = stats.distanceM, durationMs = stats.durationMs,
                elevationGainM = stats.elevationGainM, calories = stats.calories,
                maxSpeedMps = stats.maxSpeedMps,
            ),
        )
    }

    suspend fun run(id: Long): RunEntity? = withContext(Dispatchers.IO) { runs.runById(id) }

    suspend fun route(runId: Long): List<RoutePoint> = withContext(Dispatchers.IO) {
        runs.pointsFor(runId).map { it.toRoutePoint() }
    }

    suspend fun updateNotes(runId: Long, notes: String, mood: Int) = withContext(Dispatchers.IO) {
        val current = runs.runById(runId) ?: return@withContext
        runs.updateRun(current.copy(notes = notes.take(500), mood = mood.coerceIn(0, 5)))
    }

    suspend fun deleteRun(runId: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            runs.deleteRoutePoints(runId)
            runs.deleteRunRow(runId)
        }
    }

    suspend fun gpx(runId: Long): String? = withContext(Dispatchers.IO) {
        val run = runs.runById(runId) ?: return@withContext null
        val name = "Run " + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
            .format(java.util.Date(run.startWallMs))
        buildGpx(name, runs.pointsFor(runId).map { it.toRoutePoint() })
    }

    // Alarms
    suspend fun saveAlarm(alarm: AlarmEntity): Int = withContext(Dispatchers.IO) {
        if (alarm.id == 0) alarms.insert(alarm).toInt() else { alarms.update(alarm); alarm.id }
    }

    suspend fun alarm(id: Int): AlarmEntity? = withContext(Dispatchers.IO) { alarms.alarmById(id) }
    suspend fun deleteAlarm(alarm: AlarmEntity) = withContext(Dispatchers.IO) { alarms.delete(alarm) }
    suspend fun allAlarms(): List<AlarmEntity> = withContext(Dispatchers.IO) { alarms.allAlarms() }

    // Backup
    suspend fun exportBackup(nowMs: Long): String = withContext(Dispatchers.IO) {
        val s = settings.state.value
        val runList = runs.allRuns()
        val pts = runs.allPoints().groupBy { it.runId }
        encodeBackup(
            BackupFile(
                exportedAtMs = nowMs,
                settings = BackupSettings(
                    s.name, s.weightKg, s.heightCm, s.imperial, s.weeklyGoalKm, s.voiceCoaching,
                    s.keepScreenOn, s.darkMap, s.autoPause, s.accent,
                ),
                runs = runList.map { r ->
                    BackupRun(
                        r.startWallMs, r.endWallMs, r.distanceM, r.durationMs, r.elevationGainM, r.calories,
                        r.maxSpeedMps, r.weightKg, r.notes, r.mood,
                        pts[r.id].orEmpty().map {
                            BackupPoint(it.lat, it.lon, it.altM, it.wallMs, it.accuracyM, it.speedMps, it.durationMs)
                        },
                    )
                },
                alarms = alarms.allAlarms().map {
                    BackupAlarm(it.hour, it.minute, it.daysMask, it.label, it.enabled, it.snoozeMin)
                },
            ),
        )
    }

    /** Replaces local data with the backup. Callers should confirm with the user first. */
    suspend fun importBackup(file: BackupFile) = withContext(Dispatchers.IO) {
        val s = file.settings
        settings.replace(
            com.example.runtracker.data.AppSettings(
                name = s.name, weightKg = s.weightKg, heightCm = s.heightCm, imperial = s.imperial,
                weeklyGoalKm = s.weeklyGoalKm, voiceCoaching = s.voiceCoaching, keepScreenOn = s.keepScreenOn,
                darkMap = s.darkMap, autoPause = s.autoPause, accent = s.accent,
                // Older backups only know the dark flag, so the look follows it.
                mapStyle = if (s.darkMap) "dark" else "street",
            ),
        )
        db.withTransaction {
            runs.deleteAllRoutePoints()
            runs.deleteAllRunRows()
            alarms.deleteAll()
            for (r in file.runs) {
                val id = runs.insertRun(
                    RunEntity(
                        startWallMs = r.startWallMs, endWallMs = r.endWallMs, status = "DONE",
                        distanceM = r.distanceM, durationMs = r.durationMs, elevationGainM = r.elevationGainM,
                        calories = r.calories, maxSpeedMps = r.maxSpeedMps, weightKg = r.weightKg,
                        notes = r.notes, mood = r.mood,
                    ),
                )
                runs.insertPoints(r.points.map {
                    RoutePointEntity(
                        runId = id, lat = it.lat, lon = it.lon, altM = it.altM, wallMs = it.wallMs,
                        accuracyM = it.accuracyM, speedMps = it.speedMps, durationMs = it.durationMs,
                    )
                })
            }
            for (a in file.alarms) {
                alarms.insert(AlarmEntity(hour = a.hour, minute = a.minute, daysMask = a.daysMask, label = a.label, enabled = a.enabled, snoozeMin = a.snoozeMin))
            }
        }
    }
}
