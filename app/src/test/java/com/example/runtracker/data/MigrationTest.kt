package com.example.runtracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MigrationTest {

    @Test
    fun migration_1_to_2_isAdditiveOnly() {
        assertEquals(1, MIGRATION_1_2.startVersion)
        assertEquals(2, MIGRATION_1_2.endVersion)
        assertTrue(SAVED_ROUTES_SQL.startsWith("CREATE TABLE IF NOT EXISTS"))
        assertTrue(SAVED_ROUTES_SQL.contains("saved_routes"))
        // The upgrade must never drop or wipe existing runs, points or alarms.
        assertFalse(SAVED_ROUTES_SQL.uppercase().contains("DROP"))
        assertFalse(SAVED_ROUTES_SQL.uppercase().contains("DELETE"))
    }
}
