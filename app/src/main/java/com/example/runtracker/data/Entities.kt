package com.example.runtracker.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "runs")
data class RunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startWallMs: Long,
    val endWallMs: Long?,
    /** "ACTIVE" while recording or paused, "DONE" once stopped. */
    val status: String,
    val distanceM: Double,
    val durationMs: Long,
    val elevationGainM: Double,
    val calories: Double,
    val maxSpeedMps: Double,
    val weightKg: Double,
    val notes: String = "",
    /** 0 = not set, 1..5 mood score. */
    val mood: Int = 0,
)

@Entity(
    tableName = "route_points",
    foreignKeys = [
        ForeignKey(
            entity = RunEntity::class,
            parentColumns = ["id"],
            childColumns = ["runId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("runId")],
)
data class RoutePointEntity(
    @PrimaryKey(autoGenerate = true) val pk: Long = 0,
    val runId: Long,
    val lat: Double,
    val lon: Double,
    val altM: Double?,
    val wallMs: Long,
    val accuracyM: Float,
    val speedMps: Double,
    val durationMs: Long,
)

@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val hour: Int,
    val minute: Int,
    /** Bit mask: bit 0 = Monday ... bit 6 = Sunday. 0 means a one-time alarm. */
    val daysMask: Int,
    val label: String,
    val enabled: Boolean,
    val snoozeMin: Int = 10,
)
