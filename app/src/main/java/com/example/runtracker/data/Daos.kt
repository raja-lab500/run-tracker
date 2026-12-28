package com.example.runtracker.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RunDao {
    @Insert
    suspend fun insertRun(run: RunEntity): Long

    @Update
    suspend fun updateRun(run: RunEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoints(points: List<RoutePointEntity>)

    @Query("SELECT * FROM runs ORDER BY startWallMs DESC")
    fun observeRuns(): Flow<List<RunEntity>>

    @Query("SELECT * FROM runs ORDER BY startWallMs DESC")
    suspend fun allRuns(): List<RunEntity>

    @Query("SELECT * FROM runs WHERE id = :id")
    suspend fun runById(id: Long): RunEntity?

    @Query("SELECT * FROM runs WHERE id = :id")
    fun observeRun(id: Long): Flow<RunEntity?>

    @Query("SELECT * FROM runs WHERE status = 'ACTIVE' ORDER BY startWallMs DESC LIMIT 1")
    suspend fun activeRun(): RunEntity?

    @Query("SELECT * FROM route_points WHERE runId = :runId ORDER BY pk ASC")
    suspend fun pointsFor(runId: Long): List<RoutePointEntity>

    @Query("SELECT * FROM route_points ORDER BY runId, pk")
    suspend fun allPoints(): List<RoutePointEntity>

    @Query("DELETE FROM route_points WHERE runId = :id")
    suspend fun deleteRoutePoints(id: Long)

    @Query("DELETE FROM runs WHERE id = :id")
    suspend fun deleteRunRow(id: Long)

    @Query("DELETE FROM route_points")
    suspend fun deleteAllRoutePoints()

    @Query("DELETE FROM runs")
    suspend fun deleteAllRunRows()

}

@Dao
interface AlarmDao {
    @Query("SELECT * FROM alarms ORDER BY hour, minute")
    fun observeAlarms(): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms")
    suspend fun allAlarms(): List<AlarmEntity>

    @Query("SELECT * FROM alarms WHERE id = :id")
    suspend fun alarmById(id: Int): AlarmEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(alarm: AlarmEntity): Long

    @Update
    suspend fun update(alarm: AlarmEntity)

    @Delete
    suspend fun delete(alarm: AlarmEntity)

    @Query("DELETE FROM alarms")
    suspend fun deleteAll()
}
