package com.example.runtracker.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * A saved walk or run route. [places] is the text written by encodePlaces: start, stops and end,
 * one per line.
 */
@Entity(tableName = "saved_routes")
data class SavedRouteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdMs: Long,
    val places: String,
)

@Dao
interface SavedRouteDao {
    @Query("SELECT * FROM saved_routes ORDER BY createdMs DESC")
    fun observeAll(): Flow<List<SavedRouteEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(route: SavedRouteEntity): Long

    @Query("DELETE FROM saved_routes WHERE id = :id")
    suspend fun deleteById(id: Long)
}
