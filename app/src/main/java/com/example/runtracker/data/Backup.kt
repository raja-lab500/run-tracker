package com.example.runtracker.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val BACKUP_FORMAT = "run-tracker-backup"
const val BACKUP_VERSION = 1

@Serializable
data class BackupFile(
    val format: String = BACKUP_FORMAT,
    val version: Int = BACKUP_VERSION,
    val exportedAtMs: Long,
    val settings: BackupSettings,
    val runs: List<BackupRun> = emptyList(),
    val alarms: List<BackupAlarm> = emptyList(),
)

@Serializable
data class BackupSettings(
    val name: String,
    val weightKg: Double,
    val heightCm: Int,
    val imperial: Boolean,
    val weeklyGoalKm: Double,
    val voiceCoaching: Boolean,
    val keepScreenOn: Boolean,
    val darkMap: Boolean,
    val autoPause: Boolean,
    val accent: Int,
)

@Serializable
data class BackupRun(
    val startWallMs: Long,
    val endWallMs: Long?,
    val distanceM: Double,
    val durationMs: Long,
    val elevationGainM: Double,
    val calories: Double,
    val maxSpeedMps: Double,
    val weightKg: Double,
    val notes: String = "",
    val mood: Int = 0,
    val points: List<BackupPoint> = emptyList(),
)

@Serializable
data class BackupPoint(
    val lat: Double,
    val lon: Double,
    val altM: Double? = null,
    val wallMs: Long,
    val accuracyM: Float,
    val speedMps: Double,
    val durationMs: Long,
)

@Serializable
data class BackupAlarm(
    val hour: Int,
    val minute: Int,
    val daysMask: Int,
    val label: String,
    val enabled: Boolean,
    val snoozeMin: Int = 10,
)

private val json = Json {
    prettyPrint = true
    ignoreUnknownKeys = true
}

fun encodeBackup(file: BackupFile): String = json.encodeToString(BackupFile.serializer(), file)

/** Parses and validates a backup. Throws IllegalArgumentException for anything that is not ours. */
fun decodeBackup(text: String): BackupFile {
    val parsed = try {
        json.decodeFromString(BackupFile.serializer(), text)
    } catch (e: Exception) {
        throw IllegalArgumentException("Not a Run Tracker backup", e)
    }
    require(parsed.format == BACKUP_FORMAT) { "Not a Run Tracker backup" }
    require(parsed.version in 1..BACKUP_VERSION) { "Backup made by a newer version" }
    require(parsed.runs.all { r -> r.points.all { it.lat in -90.0..90.0 && it.lon in -180.0..180.0 } }) {
        "Backup has invalid coordinates"
    }
    return parsed
}
