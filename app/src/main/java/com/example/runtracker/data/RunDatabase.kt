package com.example.runtracker.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [RunEntity::class, RoutePointEntity::class, AlarmEntity::class, SavedRouteEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class RunDatabase : RoomDatabase() {
    abstract fun runDao(): RunDao
    abstract fun alarmDao(): AlarmDao
    abstract fun savedRouteDao(): SavedRouteDao

    companion object {
        @Volatile private var instance: RunDatabase? = null

        fun get(context: Context): RunDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    RunDatabase::class.java,
                    "run_tracker.db",
                )
                    // Never destructive: every version step needs a migration listed here.
                    .addMigrations(MIGRATION_1_2)
                    .build().also { instance = it }
            }
    }
}
