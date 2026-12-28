package com.example.runtracker.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Creates the saved routes table. Adds only; existing runs, points and alarms are untouched. */
const val SAVED_ROUTES_SQL =
    "CREATE TABLE IF NOT EXISTS `saved_routes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`name` TEXT NOT NULL, `createdMs` INTEGER NOT NULL, `places` TEXT NOT NULL)"

val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(SAVED_ROUTES_SQL)
    }
}
